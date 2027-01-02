# 相对上游 RTGP 的改动清单

上游基线：`Zeno410/Realistic-Terrain-Generation-Plus` @ `main` `ce51d0573a`（2026-09-14）

**这份清单是「上游更新了怎么合」的唯一依据。每改一处必须记在这里。**

本文档随代码版本维护，最后同步：**0.6.8**（2027-01-02）。

---

## 为什么需要这份清单

上游 **公开发布版**（Modrinth 9.0.4）比 **GitHub 源码** 多 43 个类 —— 作者没推送。
详见 [`docs/upstream.md`](docs/upstream.md)。

结论：我们 fork 的是 **9.0 的公开源码**，不是 9.0.4。地形数学一致（已逐常量比对），
但类组织方式不同（9.0.4 把 terrain/surface 内部类提取成了顶层类）。

---

## 一、构建系统

| 文件 | 改动 |
|---|---|
| `build.gradle` + `build-common.gradle` | **删除**，换成 `build.gradle.kts` |
| `settings.gradle` | **删除**，换成 `settings.gradle.kts`（不用 foojay） |
| `gradle/at.gradle` | **新增**。AT 接线放在 Groovy 里，避免 Kotlin 脚本对 RFG 内部类型的编译期依赖 |
| `gradle/wrapper/gradle-wrapper.properties` | Gradle 7.2 → **9.9.4** |
| `gradle.properties` | 精简，加上 Forge 14.23.5.2860 |
| `.github/workflows/build.yml` | **新增**。JDK 25 跑 Gradle + JDK 8 编译 toolchain |
| `mcmod.info` | `@version@` / `@mcversion@` 改成硬编码 |
| `rtg/api/RTGAPI.java` | `"@API_VERSION@"` → `"1.0.0"` |

**为什么要换构建系统**

原 `build.gradle` 用 ForgeGradle 5.1 + Gradle 7.2，依赖 CurseMaven 拉 JEID，
在 JDK 17+ 和现代 Gradle 下不可靠。换成 RetroFuturaGradle 2.0.6。

⚠️ **RFG 2.0.6 是 Java 25 字节码**（major 69）。Gradle 必须跑在 JDK 25 上，
不然配置阶段就挂在 `Unsupported class file major version 69`。
但编译产物必须是 Java 8 —— 所以 CI 里同时装两个 JDK。

---

## 二、移除 JEID 编译依赖

| 文件 | 改动 |
|---|---|
| `rtg/world/gen/ChunkGeneratorRTG.java` | 删 `import org.dimdev.jeid.INewChunk`；`(INewChunk) chunk` 强转改成反射调用 `setIntBiomeArray`，失败回退 `setBiomeArray` |

**理由**：JEID 在 CurseForge，REID（整合包里装的）包名相同但不能当编译依赖。
改反射后编译不依赖任何 ID 扩展 mod，运行时 JEID / REID 都能识别（两者 modid 都是 `jeid`）。

---

## 三、高度扩展核心

### 3.1 新增 `rtg/world/gen/SkyRailwaySupport.java`

**唯一的新文件。** 所有扩展逻辑集中在这里，上游代码只做单点接入。

| 方法 | 作用 |
|---|---|
| `isActive(World)` | 该世界是否启用扩展高度 |
| `scaledCopy(float[])` | 造放大副本，**不修改传入数组**（`ChunkLandscape` 会被缓存） |
| `fillExtended(...)` | 区块建好后补 256..h 这一段，含雪层 |
| `growSections(Chunk, ...)` | 反射把 `storageArrays` 扩到 CaveBiomesAPI 要求的段数 |
| `decoMaxY()` | 门槛型装饰的 Y 上限 |
| `decoSampleRange(int)` | 采样型装饰的随机范围 |
| `decoLoops(int, int)` / `decoLoops(int, int, int)` | 采样范围扩大后按比例补回循环次数（三参数版的新范围从**未缩放**的 `minY` 算起，与采样区间配套） |
| `unscaleY(float)` | `scaleY` 的逆变换，用于把扩展坐标换回 256 世界尺度 |
| `scaledHeight(float)` | 单个高度值的放大版本，公式与 `scaledCopy` 一致（含 clamp），给需要浮点精度的调用方用 |
| `buildHeight()` | 生成器可用的最高 Y（替代写死的 255） |
| `SkyRailwayCaves.carve(...)` | **新增类**。扩展段的三维噪声洞穴雕刻，见第五节 |

参数走系统属性：`-Drtg.highworld.anchor=63`、`-Drtg.highworld.scale=2.85`、
`-Drtg.highworld.softCap=380`、`-Drtg.highworld.softFactor=0.35`、`-Drtg.highworld.biomeZoom=2`。

0.5.7 起放大公式带有**软上限**：`anchor + (h−anchor)×scale` 超过 `softCap` 之后，增量乘 `softFactor`
再向 `maxY−1` 收。实现集中在 `scaleValue(float)`，`scaledCopy` / `scaledHeight` / `scaleY` 共用，
`unscaleY` 分段反推。见第六节 6.6。

### 3.2 `rtg/world/gen/ChunkGeneratorRTG.java` —— 3 处接入

| 位置 | 改动 |
|---|---|
| `generateChunk` 开头 | 用 `scaledCopy(landscape.noise)` 生成放大副本 |
| `replaceBiomeBlocks(...)` | 第 6 个参数 `landscape.noise` → `highNoise` |
| `chunk.generateSkylightMap()` **之前** | 插入 `fillExtended(...)`（传入 `this.rtgWorld.seed()`）；天光改为在填充+挖洞之后统一算一次 |

### 3.3 `rtg/world/WorldTypeRTG.java`

加 `implements IExtendedHeightWorldType`（CaveBiomesAPI 的标记接口）。
没它 `WorldHeightAPI.usesExtendedHeight()` 恒为 false，区块仍按 0..256 处理。

### 3.4 群系放大（0.5.7）

`rtg/event/EventHandlerCommon.java` 新增 `@SubscribeEvent onBiomeSize(WorldTypeEvent.BiomeSize)`：
RTG 世界类型（`instanceof WorldTypeRTG`）时，把 `GenLayer.getModdedBiomeSize` 的返回值
+ `SkyRailwaySupport.BIOME_EXTRA_ZOOMS`（默认 2）。每 +1 层 = 群系线性 ×2、面积 ×4
（默认 2 → 线性 ×4、面积 ×16，等同「大型生物群系」倍率）。整条 GenLayer 链所有群系共用，
BoP 等 mod 的群系一起变大。属性：`-Drtg.highworld.biomeZoom=2`（0 = 关闭）。
事件在 `MinecraftForge.TERRAIN_GEN_BUS` 上（EventHandlerCommon 已注册该 bus）。

---

## 四、装饰（deco）

### 4.1 门槛型 —— 只放开上限（7 个）

这些装饰的 `y` 来自 `world.getHeight(pos).getY()`（该列真实地表高度），
`maxY` 只是门槛 —— **抬高它不影响密度**，只放行高处的生成。

```java
this.maxY = maxY;
// ↓
this.maxY = Math.max(maxY, SkyRailwaySupport.decoMaxY());
```

`DecoTree` / `DecoCactus` / `DecoCrop` / `DecoFallenTree` / `DecoShrub` /
`DecoVariableFallenTree` / `DecoWorldGen`

### 4.2 采样型 —— 范围 + 循环一起放大（9 个）

这些用 `rand.nextInt(maxY)` 或 `getRangedRandom(minY, maxY)` 取随机 Y。
**只抬范围会稀释密度**（1/255 → 1/448），所以范围扩大后要按比例补回循环次数：

```java
final int sampleRange = SkyRailwaySupport.decoSampleRange(this.maxY);

// 从 0 开始取样
final int loopCount = SkyRailwaySupport.decoLoops(原循环数, this.maxY);
rand.nextInt(sampleRange)

// 从 minY 开始取样
final int loopCount = SkyRailwaySupport.decoLoops(原循环数, this.minY, this.maxY);
getRangedRandom(rand, this.minY, sampleRange)
```

命中概率 ∝ `loops / range`，两者同比例放大 → 密度不变。
循环基数用 `(int) Math.ceil(strengthFactor)`，与原版的浮点 `for (i < strengthFactor)` 等价。

| 类 | 取样方式 | 用的重载 |
|---|---|---|
| `DecoGrass` / `DecoDoubleGrass` / `DecoMushrooms` / `DecoPumpkin` / `DecoReed` / `DecoDeadBush` / `DecoJungleCacti` | `rand.nextInt(maxY)` | `decoLoops(loops, maxY)` |
| `DecoFlowersRTG` / `DecoCobwebs` | `getRangedRandom(minY, maxY)` | `decoLoops(loops, minY, maxY)` |

> **`DecoBoulder` 是特殊情况。** 默认 `heightType = GET_HEIGHT_VALUE`，`y` 来自地形高度，
> 密度本来就不受影响；只有 `NEXT_INT` 分支才需要补循环。代码里按分支判断后才补。

> **`DecoSponge` 不能套这套逻辑。** 它的 `minY=20` / `maxY=45` / `heightType=NEXT_INT`，
> `maxY` 表示「水底往下多少格」，不是世界高度。**保持原始逻辑不动**，详见 6.2。

### 4.3 生成器内部的 Y 上限

**光改装饰采样没用**，生成器自己还有一道闸门：

| 文件 | 原来 | 改成 |
|---|---|---|
| `WorldGenFlowersRTG` | `pos.getY() < 255` | `SkyRailwaySupport.buildHeight()` |
| `WorldGenDoublePlantRTG` | 继承 vanilla 的 `(!isNether() \|\| y < 254)` | **重写 `generate`**：保留 `isNether()`（下界仍限 254），另加 `y < buildHeight()` |

`DecoGrass` 原本用 vanilla `WorldGenDoublePlant`，改成用重写过的 `WorldGenDoublePlantRTG`。

### 4.4 树木相关

| 文件 | 原来 | 改成 |
|---|---|---|
| `SkylightTracker` | `if (y >= 254) continue;` | `buildHeight() - 2` |
| `TreeRTGPinusMonticola` | `y < 256 - l - 1` | `buildHeight() - l - 1` |

### 4.5 高海拔雪层

原版 `TerrainBase.calcSnowHeight` 只写 `ChunkPrimer`，够不到 256 以上。
改成在 `fillExtended` 里按调用方传入的 `snowTemp` 参数补雪层（`ChunkGeneratorRTG` 传 `settings.getClampedSnowLayerTemp()`）。

---

## 五、扩展段洞穴（256 以上）

### 5.1 为什么不能复用 RTG 的洞穴

`MapGenCavesRTG` 继承自 `MapGenCaves`，真正干活的 `addTunnel` / `addRoom` 全部把方块写进
`ChunkPrimer`。primer 是固定的 `char[65536]`（16×16×256），**256 以上物理上写不进去**。

两个方法都是 `protected`，签名里带着 `ChunkPrimer`，也没法用子类把写入目标换成 `Chunk`。
所以扩展段只能另起一套。

### 5.2 新增 `rtg/world/gen/SkyRailwayCaves.java`

用「两条互相独立的噪声场同时接近各自零值面」这个经典做法：

```
|noiseA(x,y,z)| < T  且  |noiseB(x,y,z)| < T   →   挖空
```

单场的一个等值面是一张起伏的曲面，两张独立曲面相交得到的就是一条蜿蜒的管状通道。
形状和原版洞穴相近，但**不是同一套算法**，洞的走向和分支方式会有差异。

| 参数（系统属性） | 默认 | 含义 |
|---|---|---|
| `rtg.highworld.caveWidth` | 0.07 | 洞的半径阈值，设 0 关闭扩展段洞穴 |
| `rtg.highworld.caveScaleXZ` | 0.05 | 水平频率 |
| `rtg.highworld.caveScaleY` | 0.10 | 垂直频率 |

`caveWidth` 的取值按 OpenSimplex 的分布推算：单场落在 `|n| < T` 的概率约 0.16，
两个独立场同时满足约 **2.6%**，接近原版洞穴的挖空比例。
取 0.15 会到 11%，山体会被挖成蜂窝。

**这个数值没有实机校准过**，只写了推算依据。

### 5.3 三个实现要点

| 问题 | 处理 |
|---|---|
| 逐方块算噪声太慢 | 先在 **2 格间隔的粗网格**上算一遍（每区块约 5000 点 × 2 个场），再对每个方块做三线性插值，比逐方块算省 60 倍以上 |
| 会把山面挖穿、留下悬空 | 每列顶部保留 **5 层完整地表**（`SURFACE_GUARD`），洞只在地表以下 |
| 天光和高度图会算错 | 雕刻放在 `fillExtended` 里；调用方在 `fillExtended` 之后统一调用一次 `generateSkylightMap()` |

### 5.4 接入点

| 文件 | 改动 |
|---|---|
| `SkyRailwaySupport.fillExtended` | 签名加 `long seed, String logger, float snowTemp`；在 `generateSkylightMap()` 之前调用 `SkyRailwayCaves.carve(...)` |
| `ChunkGeneratorRTG` | 调用 `fillExtended` 时传入 `this.rtgWorld.seed()` |

---

## 六、同步上游时的检查点

上游一旦推送新代码：

1. `git fetch upstream && git diff upstream/main -- src/`
2. 重点盯这几个文件（我们改过）：
   - `rtg/world/gen/ChunkGeneratorRTG.java` — `generateChunk` / `generateTerrain`
   - `rtg/world/WorldTypeRTG.java`
   - `rtg/api/world/deco/*`（18 个类）
   - `rtg/api/world/gen/feature/WorldGenFlowersRTG.java`
   - `rtg/api/world/gen/feature/WorldGenDoublePlantRTG.java`
   - `rtg/api/world/gen/feature/tree/rtg/SkylightTracker.java`
   - `rtg/api/world/gen/feature/tree/rtg/TreeRTGPinusMonticola.java`
   - `rtg/world/gen/SkyRailwayCaves.java`（新增文件，一般不会冲突）
   - `SkyRailwaySupport.fillExtended` 的签名（加过 `long seed, String logger, float snowTemp`）
3. **最坏情况**：上游改了 `generateTerrain(ChunkPrimer, float[])` 的签名 → 我们的接入要重写。
4. 如果上游把 terrain/surface 内部类拆成顶层类（9.0.4 就是这么干的），行号会全变但结构不变。

`SkyRailwaySupport.java` 是新增文件，一般不会冲突。

---

## 七、修正记录

下面五条是初版实装后自查发现并修掉的。**保留记录，避免以后重新踩同样的坑。**

### 6.1 `scale` 默认值与 `max_world_y` 不匹配，会削平山头

初版默认 `scale = 2.8`，配合 README 推荐的 `max_world_y = 448`，违反放大公式的上界：

```
夹取阈值 = 63 + (448 − 63) / 2.8 = 200.5
```

而 `TerrainBase.mountainCap` 只是**压缩**不是封顶：

```
257 → 160 + 97×0.75 = 232.75 → 180 + 52.75×0.75 = 219.6
```

219.6 > 200.5，于是 `fillExtended` 里的 `if (h >= maxY) h = maxY - 1` 把它夹到 447，
**山顶塌成一片同高平台**。

**改法**：默认 `scale` 改为 **2.0**。阈值变成 `63 + 385/2 = 255.5`，`mountainCap` 极限 220 永远够不到。
README / 测试手册里的示例数值同步改为 297（180 峰）与 377（220 极限）。

### 6.2 `DecoSponge` 的高度语义被误用

初版把 `DecoSponge` 归入「采样型」，套了 `decoSampleRange` 与 `decoMaxY`。
但它的默认是 `minY=20`、`maxY=45`、`heightType=NEXT_INT` —— `maxY` 表示「水底往下多少格」，
**与世界高度无关**。

后果三重：

| | 原 | 误改后 |
|---|---|---|
| 采样范围 | 20..45（25 个值） | 20..448（429 个值） |
| 密度 | 2/25 | 2/429（降到 1/17，循环未补） |
| 出现高度 | 只能在水下 | 最长到 447 的高山 |

**改法**：两行全部还原成 `this.minY` / `this.maxY`，并移除该文件对 `SkyRailwaySupport` 的引用。

### 6.3 `decoLoops` 的比例没扣掉 `minY`

初版按 `max / originalMaxY` 算比例，但 `getRangedRandom(minY, maxY)` 的实际范围是
`maxY − minY`。对 `DecoBoulder`（`minY=60`）误差约 0.5%。

**改法**：新增 `decoLoops(loops, minY, maxY)` 重载，按
`(max − minY) / (originalMaxY − minY)` 计算；`DecoFlowersRTG` / `DecoCobwebs` / `DecoBoulder` 改用它。

### 6.4 `WorldGenDoublePlantRTG` 删掉了 `isNether()` 判断

原版条件是：

```java
(!worldIn.provider.isNether() || blockpos.getY() < 254)
```

**只有下界限 254，主世界不加限制**（因为主世界高度本来就只有 256）。
初版改成无条件的 `y < buildHeight()`，下界从 254 放宽到 256，且注释里把原版条件写错了。

**改法**：恢复 `isNether()` 判断；另外补一道 `y < buildHeight()` 硬上限 ——
原版没有这道检查是因为它的生成输入永远不会超过 255，扩展之后需要它防止写到世界外。

### 6.5 循环基数用 `(int)` 截断

初版用 `(int) this.strengthFactor`。原版是 `for (i = 0; i < strengthFactor; i++)` 的浮点比较：
`strengthFactor = 0.5f` 时原版跑 1 次，截断后变 0 次。

当前所有群系的 `setStrengthFactor` 取值都是整数（1/2/3/4/6/8/12/15），实际不会触发；
但为了语义完全等价，统一改为 `(int) Math.ceil(this.strengthFactor)`。

### 6.6 0.5.7：scale 2.0 → 2.85 + 软上限

0.5.6 实测最高山 285（原始 174）后，主人要求把山抬到 ~380。`scale` 默认改 **2.85**，
不加处理的话原始 198 以上的山会撞 447 夹成平台（6.1 的老问题放大）。
于是加**软上限**：超过 `softCap`（默认 380）的放大值按 `softFactor`（默认 0.35）压缩再夹 447。
174 → 380；220 → 63+157×2.85=510 → 380+130×0.35≈425（仍是渐变尖峰）。
`unscaleY` 同步改为分段反推。

### 6.7 0.5.8：0.5.7 复审修复

- `rtg.highworld.*` 属性安全解析（`floatProperty` / `softFactorProperty` / `zoomProperty`）：非法值警告 + 默认值；`softFactor` ∈ (0,1]、`biomeZoom` ∈ 0..8。
- 首次 active 的配置自检（`configWarnings`）：`max_world_y ≤ 320`、`softCap > maxY−1`、`biomeZoom>0` 各警告一次。
- `WorldGenPond` 的 257 硬编码改用 `SkyRailwaySupport.buildHeight()`。
- README：447 硬顶限定条件 + 旧存档（0.5.6→0.5.7 群系断层）提示 + 状态统一。

### 6.8 0.5.9：地形横向拉伸

`SkyRailwaySupport.TERRAIN_STRETCH`（`-Drtg.highworld.stretch`，默认 2.0，1..16）→ `RTGWorld` 构造器给
simplex（`StretchedSimplexNoise` 包装）与 cellular（lambda）的输入坐标 / stretch。
所有噪声波长（含山体、湖泊、河流、地表细节）整体 ×stretch；高度振幅不变。

### 6.9 0.5.10：0.5.9 实测反馈三项

- `SCALE` 默认 2.85 → 4.0；`SOFT_FACTOR` 默认 0.35 → 0.2（避免 raw 220 触碰 447）。
- `BIOME_EXTRA_ZOOMS` 默认 2 → 4（线性 ×16、面积 ×256）。
- 新文件 `rtg/world/gen/SkyRailwayOres.java`：扩展段 [256, maxY) 补矿（煤/铁/金/红石/钻石/青金石，按每单位高度同密度）；
  `ChunkGeneratorRTG.populate` 的 `rDecorate` 之后调用（`SkyRailwaySupport.isActive` 为真时）。

### 6.10 0.5.12：高海拔补矿缩到煤/铁 ×2

`SkyRailwayOres` 只保留煤、铁；`MOUNTAIN_ORE_MULTIPLIER = 2.0f`（煤 60、铁 120 脉/区块）。金/红石/钻石/青金石移除。

### 6.11 0.5.13：补矿带 [64, maxY)，密度 ×1

原版矿到 127 止，0.5.12 的带从 256 起 → 128..256 空档。主人定：煤、铁补到 64..448、按原版密度。
`SkyRailwayOres.lo = 64`（band=384）、`MOUNTAIN_ORE_MULTIPLIER = 1.0f`；
加一次性日志 `[RTGP] ores: band 64..447 ...`。

### 6.12 0.5.16：biomeZoom 真正接上（Outlands 不发 BiomeSize 事件）+ mountainLink 插入修复

**biomeZoom**：Outlands 0.13.2 的 `GenLayer.initializeAllBiomeGenerators` 没有调用 Forge 的
`getModdedBiomeSize(worldType, i)`（Outlands 的 GenLayer patch 只定义了方法、全库无调用点），
`WorldTypeEvent.BiomeSize` 永远不发 → 0.5.10~0.5.15 的 biomeZoom 从未生效。
修法：`BiomeProviderRTG` 在 `genBiomes`（RiverMix）外面包 `BIOME_EXTRA_ZOOMS` 层 `GenLayerZoom`，
`biomeIndexLayer`（VoronoiZoom）的 parent 指向新链，`initWorldGenSeed(seed)`；删掉 `EventHandlerCommon.onBiomeSize`。

**mountainLink**：`GenLayerMountainLink.tryInsert(this.genBiomes, ...)` 从 RiverMix 沿 `.parent` 走 —
vanilla `GenLayerRiverMix` 不设 parent（子链在 `biomePatternGeneratorChain` / `riverPatternGeneratorChain` 字段），
一步就 break → 永远 false。修法：先沿 parent 找 RiverMix，再从 `biomePatternGeneratorChain` 往下走。

### 6.13 0.5.17：biomeZoom 默认 5 → 3（×32 → ×8）

`SkyRailwaySupport.BIOME_EXTRA_ZOOMS` 的默认值（`rtg.highworld.biomeZoom`）5 → 3：
3 层 `GenLayerZoom` → 群系线性 ×8、面积 ×64（0.5.15~0.5.16 曾默认 5 → ×32 / ×1024，实测后太大）。

### 6.14 0.6.0：山地绵延重做（zoom 之后 / 8 邻 / 多步 / percent 50）

- `GenLayerMountainLink.tryInsert` 改为找生物群系主链上的 `GenLayerSmooth`（biomePatternGeneratorChain 的链头，
  正好在 vanilla zoom 循环之后），把本层插在它和它的 parent 之间。1 格 512 → **32 格方块**。
- `getInts`：8 邻（原来 4 邻）+ `steps` 步迭代（默认 3）；每步按 percent 概率把邻山格变成
  「8 邻里出现最多的那个山地群系」；随机种子混进 step。
- 新属性 `rtg.highworld.mountainLinkSteps`（1..8，默认 3）；`mountainLink` 默认 20 → 50。
- 日志：`[RTGP] mountain link: percent={} steps={} inserted={}`。

### 6.15 0.6.1：biomeZoom 3 → 1（×2）；山地绵延改成「只搭桥」

- `BIOME_EXTRA_ZOOMS` 默认 3 → **1**（线性 ×8 → ×2、面积 ×64 → ×4）。
- `GenLayerMountainLink.getInts` 重写：去掉 0.6.0 的「8 邻有山 → 概率变山、迭代外爬」。
  新规则：4 条轴（N-S / E-W / NE-SW / NW-SE）某条轴两侧 `reach` 格内都有山 → 候选桥；
  按 percent 概率变成较近一侧的山地群系；`steps` 步迭代重掷骰。
  新属性 `mountainLinkReach`（1..32，默认 8；1 格 = 4×2^biomeZoom 方块）；`mountainLinkSteps` 默认 3 → 2。
  padding = (steps+1)×reach+1（保证窗口边缘的迭代结果与无限网格一致）。
- `tryInsert(...)` 多收 reach 参数；日志加 reach。

### 6.16 0.6.2-beach-plains-boost-0.1（分支）：单独放大沙滩 + 平原（面积 ×3）

`GenLayerBiomeBoost`：重采样式放大，只影响 BiomeDictionary `BEACH` / `PLAINS`。
对每个输出格 (x,z) 同时取 `parent.getInts` 的 normals（`base(x,z)`）与按 1/s 缩放坐标的粗样本
（`floor(x/s)`, s=√boostArea）；粗样本是目标群系 → 用粗样本值（面积 ×3），否则用 base。
插在 `GenLayerSmooth` 下面 —— 在 MountainLink 之后插入 → 链顺序 Smooth → Boost → MountainLink → zoom 链。
`boostArea` 默认 3.0（≤1 关闭，>64 夹到 64）。

### 6.17 0.6.2-beach-plains-boost-0.2：沙滩面积 ×24、平原 ×6（拆两个 boost 值）

- `BOOST_AREA` → `BOOST_BEACH_AREA`（默认 24）与 `BOOST_PLAINS_AREA`（默认 6）；值 = 最终面积倍数（含 biomeZoom 的 2^N）。
  实际线性 scale = √面积 / 2^biomeZoom（`BiomeProviderRTG` 算好后传给 `GenLayerBiomeBoost.tryInsert(root, seed, beachScale, plainsScale)`）。
- `GenLayerBiomeBoost` 两套独立粗采样（beach / plains 各一套网格），`typeOf()` 返回位标志（1=BEACH, 2=PLAINS）。
- `boostAreaProperty` 上限 64 → 1024。

### 6.18 0.6.2-beach-plains-boost-0.3：平原面积 6 → 5 倍

`BOOST_PLAINS_AREA` 默认 6.0 → 5.0（总线性 √5 ≈ 2.24；s = √5/2 ≈ 1.118）；其它不变。

### 6.19 0.6.3：仙人掌修复（红土高原 / 沙滩）

- `WorldGenCacti.generate`：条件 `b == soilBlock || (!sand && (GRASS||DIRT))` → 只留 `b == soilBlock`（删掉草→土替换）。
- `DecoCactus.generate`：`BiomeDictionary.hasType(world.getBiome(pos), Type.BEACH)` → skip。
- `RealisticBiomeVanillaMesa/MesaBryce/MesaPlateau/MesaPlateauF/MesaPlateauFM/MesaPlateauM/SavannaPlateau/SavannaPlateauM`：
  `initConfig()` 里 `ALLOW_CACTUS` 默认 true → false。
- 版本 9.1.0-0.6.3；合并 feature/beach-plains-boost。

### 6.20 0.6.4：撤掉 GenLayerBiomeBoost（沙滩/平原单独放大）—— 群系只由全局 biomeZoom 控制

- 删除 `GenLayerBiomeBoost.java`；`BiomeProviderRTG` 去掉 boost 插入块；
  `SkyRailwaySupport` 去掉 `BOOST_BEACH_AREA` / `BOOST_PLAINS_AREA` / `boostAreaProperty`；README 去掉 boost 参数行与段落。
- 群系大小回到全由 `biomeZoom`（默认 1 → 线性 ×2、面积 ×4）控制。

### 6.21 0.6.6：REID 兼容（>255 群系 id 铺路）

- `RTGAPI.highestBiomeID()`：`Math.max(result, ID)` → `Math.max(result, ID + 1)`（`BIOME_IDS` 数组长度 = 最大 id + 1）。
- `ChunkGeneratorRTG.mesaPlateauBiome`：`new boolean[256]` → `new boolean[RTGAPI.getMaxBiomeIDs()]`（REID 下 65536）。
- 没装 REID 时两处都退化回原值（256 / 256），行为不变。
- 版本号去掉上游 `9.1.0-` 前缀（`9.1.0-0.6.4` → `0.6.6`）。

### 6.22 0.6.7：0.6.6 审查修复（M1–M3 + Nit1–7）+ 图标进 jar

- **M1** `isMesaPlateau` 守卫改用 `mesaPlateauBiome.length`（REID 下 id>255 才真正生效）。
- **M2** `SkyRailwayOres`：煤从原版上限 128 起、铁从 64 起，避免 64..127 煤密度 ×2。
- **M3** `SkyRailwayOres`：加 `Chunk.getHeightValue` 四角门限（top < 64 直接跳过）。
- **Nit1** `catch (Throwable)` → `catch (Exception | LinkageError)`；**Nit2** `ConcurrentHashMap`；
  **Nit3** 删 2 个未用 import；**Nit4** 删 `WorldGenCacti.sand` 死字段；**Nit5** 本文档头部同步 0.6.7；
  **Nit6** `oreBand` 去掉 `Math.max(1, …)`；**Nit7** `scale` / `softCap` 加 `> 0` 校验。
- Nit8 / Nit9 未处理（构建链遗留 / REID 下 SparseList 线性扩张，待观察）。
- **图标**：`src/main/resources/rtgp-skyrailway-icon.png` + `mcmod.info` `logoFile` 指向它。
- 版本 0.6.6 → 0.6.7；未实机。

### 6.23 0.6.8：LatePopulatingChunk 重入保护（修复 StructureStart CME 崩溃）

- 2027-01-02 崩溃（Genesis 预生成）：`StructureStart.generateStructure` → `ConcurrentModificationException`；
  根因是 `LatePopulatingChunk.populate` 在 `provideChunk` 调用栈内同步重入填充 5×5 邻域。
- `LatePopulatingChunk.populate(IChunkProvider, IChunkGenerator)`：`ThreadLocal` 重入标记 `POPULATING` + 延迟队列 `PENDING`；
  重入时把 `ChunkPresence.populateAllNeeded()` 入队并返回；最外层结束后同线程 drain（drain 期间仍算「在 populate 中」）。
- imports：`java.util.ArrayDeque` / `net.minecraftforge.fml.common.FMLLog`；只改这一个文件。
- 版本 0.6.7 → 0.6.8。

---

## 八、这些修正的验证状态

| 项 | 状态 |
|---|---|
| 编译 | 通过 GitHub Actions 构建（见 Actions 记录） |
| 字节码 | Java 8（major 52） |
| 静态核对 | 六个改动文件括号平衡、无残留引用 |
| **实机行为** | **仍未验证** |

---

## 九、0.1.2 发布后复核发现的问题（0.1.3 修正）

0.1.2 发布后对全部改动做了一次逐文件复核，又找出四处：

### 9.1 洞穴可能挖穿山顶（严重）

`SkyRailwayCaves.carve` 用的是 **未经钳制** 的列高度：

```java
final int columnTop = (int) noise[x * 16 + z];          // 可能是 600
final int columnMax = Math.min(columnTop - 5, maxY - 1); // → 447
```

而 `fillExtended` 把 h 钳到了 `maxY - 1`，并把表层方块放在 447。于是洞穴的雕刻上界正好落在表层，
**山顶被挖出破洞**。

默认 `scale = 2.0` 时列高度最大 447 < 448，不会触发；但文档明确鼓励调参，调到 2.8 就会踩到
（`63 + (255-63) × 2.8 ≈ 600`）。

**修法**：逐列与 `tallest` 都先钳到 `maxY - 1`，与 `fillExtended` 用同一个高度。

### 9.2 天光图被重复计算（性能）

`generateChunk` 里调用一次 `chunk.generateSkylightMap()`，`fillExtended` 结尾又调用一次。
扩展高度下每次要算 28 段，等于每区块多跑一整遍。

**修法**：`fillExtended` 内部不再调用；调用方改为「先 `fillExtended`，再 `generateSkylightMap()`」。
顺序也顺带修正为「填充 + 挖洞 → 算天光」，语义更直白。

### 9.3 枯木长不到高处

`DecoDeadBush` 的采样范围已扩到 448，但外层判断还是：

```java
if (y <= this.maxY && rand.nextInt(this.chance) == 0) {
```

`this.maxY` 仍是原值 255，于是 256 以上的采样结果全被丢掉 —— 既浪费循环，又让高坡没有枯木。

**修法**：改为 `SkyRailwaySupport.decoMaxY()`。

### 9.4 花丛多生成 76%

`DecoFlowersRTG` 的循环补偿被无差别应用：

```java
final int loopCount = SkyRailwaySupport.decoLoops(baseLoops, this.minY, this.maxY);
```

但这个装饰的 `heightType` 有三个分支，其中 `GET_HEIGHT_VALUE` 的 y 取自地形高度，**不受采样范围影响**。
而 `RealisticBiomeBOPFlowerField` 与 `RealisticBiomeVanillaFlowerForest` 正是把它设成了这个值。
循环被放大 448/255 ≈ 1.757 倍，这两个群系的花多出约 76%。

**修法**：按 `heightType` 分支，`GET_HEIGHT_VALUE` 时不补偿（与 `DecoBoulder` 同一套处理）。

### 9.5 复核过但确认没问题的

| 检查项 | 结论 |
|---|---|
| `growSections` 的段偏移与拷贝长度 | `minY=0` 时 offset=0、copy=16；`minY=-64` 时 offset=4、copy=16，均正确 |
| 段数组里的 null 段 | CaveBiomesAPI 的 `getOrCreateSection` 用 `== Chunk.NULL_BLOCK_STORAGE` 判断，1.12.2 里该常量就是 `null`，与原生语义一致 |
| `DecoVariable*` 四个类的 maxY | 都继承 `DecoTree.setMaxY`，已随该类一起修正 |
| `DecoCactus` / `DecoCrop` / `DecoTree` / `DecoWorldGen` 的 `y <= this.maxY` | 这四个是门槛型，`this.maxY` 已被 `setMaxY` 抬到 447，正确 |
| `DecoSponge` | 已完全还原，取样与门槛都用原始 `this.maxY`，正确 |
| `isActive` / `scaledCopy` | 边界与分支正确 |
| `trySetIntBiomeArray` 反射 | `getMethod` 能查到 REID 混入到 `Chunk` 上的接口方法，失败回退 byte 数组 |
