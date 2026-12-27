<p align="center">
  <img src="docs/supported-versions.svg" alt="支持的版本 / Supported versions" width="620">
</p>

**支持的版本 / Supported versions**

- ✅ Outlands 2026-11-11 及以后
- ✅ Cleanroom 0.3.0 - 0.6.13
- ❌ Cleanroom 0.7.0 及以后


---


# RTGP-SkyRailway · RTGP-天路

简称 **RTGP-SR**。寓意：**我们终将突破层层困难，取得成功。**

> RTGP-SR = RTGP-SkyRailway, "天路" (the sky road). It means: *we will break through every layer of difficulty and succeed.*

> [!WARNING]
> **0.5.6 已在 Outlands 0.13.2 实机测试（2026-12-26，FCL 手机）：启动、进世界、`height probe` 正常（active=true）、最高山 285、448 边界正常。0.5.9 实测最高山 310、山偏秃、群系不够大 → 0.5.10 调 scale 4.0 / biomeZoom 4 / 高海拔补矿；0.5.12 高海拔改为只补煤/铁×2；0.5.13 矿带改为 64..448、×1 原版密度（未实机）。**
> 洞穴阈值与装饰密度也没有做过统计校准。
> **0.5.6 旧存档 → 0.5.7**：群系 zoom 4→6，新生成区块的群系分布会变、与旧区块会断层；要保留旧布局请加 `-Drtg.highworld.biomeZoom=0`。建议换新世界。
> 请不要装进你正在玩的存档，除非你接受它可能完全不起作用、甚至带来新问题的风险。
> 它还会**替换掉你现在的 RTG**（modid 都是 `rtg`），地形生成会变。
>
> **0.5.6 passed in-game on Outlands 0.13.2 (2026-12-26, FCL phone): height probe OK (active=true), highest mountain 285, 448 boundary works. 0.5.9 tested: highest 310, bald, biomes too small -> 0.5.10 sets scale 4.0 / biomeZoom 4 / high-altitude ores; 0.5.12 limits high-altitude ores to coal/iron at 2x; 0.5.13 lowers the band to 64 at vanilla 1x density (untested).**
> Cave thresholds and decoration density have not been measured statistically.
> **Old 0.5.6 saves -> 0.5.7**: the biome zoom changes 4 -> 6, so newly generated chunks get a different biome layout and a seam against old chunks; add `-Drtg.highworld.biomeZoom=0` to keep the old layout. Use a new world.
> Do not install it into a save you care about unless you accept that it may do nothing at all, or make things worse.
> It also **replaces your current RTG** (same modid `rtg`).

把 **RTG Plus**（真实地形生成 Plus）的地形推到 Minecraft 1.12.2 原版 **256 格建筑高度上限** 之上。

[中文](#chinese) · [English](#english)

---

> ### 当前状态 / Status
>
> | | |
> |---|---|
> | 下载 | **[RTGP-SkyRailway-1.12.2-9.1.0-0.6.1.jar](https://github.com/bugedeyanzi/RTGP-SkyRailway/releases/download/0.6.1/RTGP-SkyRailway-1.12.2-9.1.0-0.6.1.jar)** · 2,382,007 字节 · 点一下直接下，无需登录 · 0.6.1 未实机（0.5.16 / 0.5.17 已实机测试，Outlands 0.13.2） |
> | 编译 | ✅ 通过（GitHub Actions，BUILD SUCCESSFUL） |
> | 实机测试 | ✅ **0.5.6 已通过（Outlands 0.13.2 · FCL 手机，2026-12-26）：height probe 正常，最高山 285，448 边界可用；0.5.9 实测最高 310、偏秃、群系偏小 → 0.5.10 调 scale 4.0 / biomeZoom 4 / 高海拔补矿（未实机）** |
> | 代码审查 | ✅ 有：0.5.7 复审 6 条（0.5.8 已修） |
> | 适用版本 | Minecraft 1.12.2 + 见顶部「支持的版本 / Supported versions」 |
> | 道路网络 | ❌ **不内置**。古道系统只保留在 `feature/roads` 分支，主线 0.5.3 起已移除全部道路代码——跨海桥段观感不够，不适合直接内置 |
>
> **本 mod 由 AI 辅助开发。** 详见下方 [声明](#ai-assistance)。
>
> **This mod was developed with AI assistance.** See the [disclosure section](#ai-assistance-english) below.

---

<a id="chinese"></a>

# 中文

## 一、这个 mod 解决什么问题

RTG Plus 的山已经比原版高，但**天花板还是 256**。RTG 自己的地形函数根本不受这个限制，是 Minecraft 的存储结构卡住的。

装了这个之后：

- 山峰可以到 **300~380**（可配置，硬上限 447）
- 原来 0..255 这一段的山会整体拉高，落差从约 1 倍变成约 2.4 倍
- 树、草、花、蘑菇、南瓜这些装饰会跟着长到高处
- 寒冷群系的山顶会有雪

## 二、为什么 256 是硬的

限制不在 RTG，在原版存储：

| 位置 | 结构 | 后果 |
|---|---|---|
| `Chunk` | `ExtendedBlockStorage[] storageArrays`，构造时 `new ExtendedBlockStorage[16]` | 16 段 × 16 格 = 256 |
| `ChunkPrimer` | `char[] data = new char[65536]` | 16×16×256，索引 `y << 8 \| z << 4 \| x` |
| `World` | `isOutsideBuildHeight(y)` → `y < 0 \|\| y >= 256` | 建造/破坏高度判断 |
| `AnvilChunkLoader` | NBT 里的 Sections 数组 | 存档格式 |
| `SPacketChunkData` | section bitmask | 网络同步 |
| `WorldLightManager` | 按段分配光照数组 | 光照 |

RTG 的 `generateTerrain` 长这样：

```java
for (int y = 0; y < 256; y++) {
    if (y > height) { /* 水或空气 */ }
    else            { /* 石头 */ }
}
```

这个 `256` 是被 `ChunkPrimer` 的长度逼出来的，不是选择。

**所以「用 Mixin 把 noise 乘个系数」这种方案走不通** —— 数组本身装不下，只能让 0..255 内部的落差变大，峰顶依然停在 227 附近。

## 三、这个 mod 怎么做

后端是 **CaveBiomesAPI** —— 1.12.2 上唯一能改世界高度的现成方案。它把 `Chunk` 的段数、网络包、光照、存档一起扩到可配置范围：

```
MAX_SECTIONS = 32          → 总跨度 512 格
min_world_y ∈ [-256, 0]
max_world_y ∈ [256, 512]
```

**但它不碰 `ChunkPrimer`。** 所以生成器还是只能往 0..255 里写，256 以上必须由生成器自己通过 `ExtendedChunkAPI.setBlockState()` 直接写段。

本项目是直接改 RTG 源码，不是运行时补丁。全部扩展逻辑集中在**一个新的文件**里：

`rtg/world/gen/SkyRailwaySupport.java`

三段式：

```
① scaledCopy(noise)        造一个放大后的高度副本（不动被缓存的原数组）
② RTG 自己填 0..255        用放大的副本，山立刻变高
③ fillExtended(chunk)      区块建好后，把 256..h 这一段补出来
```

**为什么必须分两步**：`ChunkPrimer` 是固定的 `char[65536]`，RTG 往里写的时候物理上到不了 256。256 以上只能等 `Chunk` 建好之后，通过 CaveBiomesAPI 直接写段。

四个关键处理：

| 问题 | 处理 |
|---|---|
| `ChunkLandscape` 被缓存，就地缩放会随缓存命中重复放大 | 用副本，原数组不动 |
| 噪声放大后 255 那格被 RTG 当成山顶画了草 | 补段时把 255 换回石头 |
| `storageArrays` 只有 16 段，写不进去 | 反射扩容（按类型找字段，不依赖混淆名） |
| `heightMap` 停在 255，树会全去 255 找地面 | 补段后重算 `generateSkylightMap()` |

扩展段（256 以上）的**洞穴**走的是另一套：

原版 `MapGenCaves` 的 `addTunnel` / `addRoom` 全部把方块写进 `ChunkPrimer`，够不到 256 以上，
没法直接复用。所以 256 以上用一个独立的三维噪声雕刻器（`SkyRailwayCaves`）：
两条互相独立的噪声场同时接近各自的零值面时挖空，得到的就是蜿蜒的管状通道。

| 参数 | 默认 | 含义 |
|---|---|---|
| `rtg.highworld.caveWidth` | 0.07 | 洞的粗细，设 0 关闭扩展段洞穴 |
| `rtg.highworld.caveScaleXZ` | 0.05 | 水平方向弯曲程度，越小越平缓 |
| `rtg.highworld.caveScaleY` | 0.10 | 垂直方向弯曲程度 |

⚠️ `caveWidth` 是按噪声分布推算的（0.07 约挖空 2.6%，接近原版洞穴占比），**没有实机校准**。
太密就调小、太稀就调大，0.02 的差别就能看出来。

雕刻在填石之后、重算天光之前进行，并且每列顶部保留 5 层完整地表，避免把山面挖穿。

装饰分两类处理：

| 类型 | 判断方式 | 处理 |
|---|---|---|
| **门槛型**（树 / 仙人掌 / 农作物 / 倒木 / 灌木） | `y` 来自 `world.getHeight()`，`maxY` 只是门槛 | 直接把上限抬到 447，**不影响密度** |
| **采样型**（草 / 花 / 蘑菇 / 南瓜 / 芦苇 / 蛛网 / 巨石 / 海绵） | `rand.nextInt(maxY)` 取随机 Y | 采样范围扩到 448，**循环次数按比例补回**，密度不变 |

还有一道容易被忽略的坎：生成器内部自己也写死了上限。

- `WorldGenDoublePlant`（vanilla）：`blockpos.getY() < 254`
- `WorldGenFlowersRTG`（RTG 自己的）：`pos.getY() < 255`

两处都改掉了，否则采样范围改得再对，也长不出东西。

## 四、前置

| 必需 | 版本 | 说明 |
|---|---|---|
| **CaveBiomesAPI**（洞穴群系 API） | 1.1.6 | 提供世界高度扩展与段数组扩容，不装会 `NoClassDefFoundError` |
| **MixinBooter**（Mixin 引导器） | 12.6+ | CaveBiomesAPI 的 mixin 靠它加载 |

| 可选 | 版本 |
|---|---|
| Biomes O' Plenty（超多生物群系） | 7.0.1.2445 |

## 五、安装

### 1. 删掉 Alfheim

**这是硬性要求，不是建议。**

Alfheim 的 `ChunkMixin` 用 `@Overwrite` 接管了 `Chunk.getLightFor` / `setLightFor` / `getLightSubtracted` / `generateSkylightMap`，内部全部按「Y 恒在 0..255」写死。CaveBiomesAPI 里有一处硬检查，命中就抛 `LoaderException` 拒绝启动：

```java
public static boolean conflicts(int minY, int maxY, boolean alfheimInstalled) {
    return alfheimInstalled && (minY < 0 || maxY > 256);
}
```

**装 Alfheim 就必须把高度留在 0..256，两者只能二选一。**

### 2. 删掉原来的 RTG

modid 都是 `rtg`，不能共存。

### 3. 放 jar

`RTGP-SkyRailway-1.12.2-9.1.0-0.6.1.jar` 放进 `mods`。


**不要**用带 `-dev` / `-sources` / `-javadoc` 后缀的 —— `-dev` 是没 reobf 的开发包，游戏里加载不了。

### 4. 配世界高度

`config/cavebiomesapi.cfg`：

```ini
world {
    I:min_world_y=0
    I:max_world_y=448
}
```

> **CaveBiomesAPI 的默认值是 `-64 ~ 320`，不是上面写的 `0 ~ 448`。**
> 不改这一步，超过 **319** 的山头会被 `fillExtended` 夹到 `maxY-1`，整片山顶塌成同一高度的平台；
> 而且 y<0 那 64 格是纯空气，白占 4 个段。

- `min_world_y` 建议保持 **0**。RTG 只填 0..255，写成 -64 会在基岩下面留一层纯空气，白占段数。
- `0 ~ 448` = 28 段，上限 32 段，还有余量。

### 5. JVM 参数

```
-Drtg.highworld.anchor=63 -Drtg.highworld.scale=4.0
```

| 参数 | 默认 | 含义 |
|---|---|---|
| `rtg.highworld.anchor` | 63 | 从哪个高度开始放大（低于它的地形不动） |
| `rtg.highworld.scale` | 4.0 | 放大倍数（默认 150 的原始山顶 → 411，经软上限 ≈ 390） |
| `rtg.highworld.softCap` | 380 | 软上限：超过它之后把增量按 `softFactor` 压缩 |
| `rtg.highworld.softFactor` | 0.2 | 软上限之上的压缩系数（1 = 不压缩） |
| `rtg.highworld.biomeZoom` | 1 | 群系 GenLayer 额外 zoom 层数（每层线性 ×2，面积 ×4；0 = 关闭） |
| `rtg.highworld.stretch` | 2.0 | 地形横向拉伸：噪声波长 × stretch（山体/河流/湖泊更宽、坡更缓；1 = 关闭） |
| `rtg.highworld.mountainLink` | 50 | 山地群系绵延（只搭桥）：一条轴两侧 `reach` 格内都有山的格子，按这个百分比并进山地（0 = 关闭，100 = 总是） |
| `rtg.highworld.mountainLinkSteps` | 2 | 搭桥迭代步数（每步重掷骰；1..8） |
| `rtg.highworld.mountainLinkReach` | 8 | 桥接扫描距离（格；每格 = 4×2^biomeZoom 方块，biomeZoom=1 时 8 格方块；1..32） |
| `rtg.highworld.boostBeachArea` | 24.0 | 单独放大（0.6.2 分支）：沙滩（BiomeDictionary BEACH）的**最终面积倍数**（相对原版，含 biomeZoom；默认 24 → 总线性 ×4.90；≤1 = 关闭） |
| `rtg.highworld.boostPlainsArea` | 6.0 | 单独放大（0.6.2 分支）：平原（PLAINS）的最终面积倍数（相对原版，含 biomeZoom；默认 6 → 总线性 ×2.45；≤1 = 关闭） |

按默认值（0.5.10 起），RTG 原本 150 的山顶 → `63 + 87 × 4 = 411` → 经软上限 `380 + 31 × 0.2 ≈ 386`；
174 → 507 → ≈ 405；`mountainCap` 极限（约 220）→ 691 → `380 + 311 × 0.2 ≈ 442`
（渐变尖峰；raw 226 以上才会碰到 447 硬顶）。

**`scale` 和 `max_world_y` 仍然要配套。** 放大公式 `anchor + (h − anchor) × scale` 超过 `softCap` 的
部分再乘 `softFactor`，最后夹到 `maxY − 1`。把 `softFactor` 调成 1（不压缩）就会重新出现 447 的台地。

**群系放大**：`biomeZoom` 默认 1（0.6.1 起；0.5.17~0.6.0 曾默认 3 = ×8；0.5.15~0.5.16 曾默认 5 = ×32），在 `genBiomes` 外面再包 1 层 `GenLayerZoom` → 群系**线性 ×2、面积 ×4**。
整条 GenLayer 链所有群系共用，BoP 等 mod 的群系一起变大。
（0.5.16 修复：Outlands 的 `GenLayer` 不调用 `getModdedBiomeSize`，`WorldTypeEvent.BiomeSize` 永远不发，
0.5.10~0.5.15 的 biomeZoom 实际没生效；现在由 `BiomeProviderRTG` 直接包 zoom 层。）

**山地群系绵延（0.5.15 引入；0.5.16 修好插入；0.6.0 挪到 zoom 之后；0.6.1 改成「只搭桥」）**：`GenLayerMountainLink` 插在
vanilla 群系链的 zoom 循环**之后**（`GenLayerSmooth` 下面）、`GenLayerRiverMix` 之前 —— 1 格 = 4×2^biomeZoom 格方块（biomeZoom=1 时 8 格方块）。
**只在两座山之间搭桥**：一个非山地格，只有在 4 条轴（N-S / E-W / 两条对角）里某条轴的**两侧 `reach` 格内都有山地**（BiomeDictionary `MOUNTAIN`）时，
才按 `mountainLink`%（默认 50）的概率变成（较近那一侧的）山地群系；重复 `mountainLinkSteps` 步（默认 2）重掷骰。
→ 窄窄的桥把近处的山连成绵延的山脉；挨着山但对面没有山的格子**不会**变山（不再吃旁边其他群系、山体不会整体变宽）。
（0.6.0 的「8 邻有山就 50%×3 步往外爬」已撤掉；0.5.15~0.5.17 是 zoom 循环之前的 512 格方块层。）

**单独放大沙滩 + 平原（0.6.2 分支 feature/beach-plains-boost，0.2）**：新增 `GenLayerBiomeBoost`（同样插在 `GenLayerSmooth` 下面）——
只对 BiomeDictionary `BEACH`（沙滩）和 `PLAINS`（平原）做「重采样放大」：每个输出格先取正常样本 `base(x,z)`，
再按 1/s 的坐标取粗样本 `coarse(⌊x/s⌋, ⌊z/s⌋)`；粗样本是目标群系就用粗样本（面积 ×s²），否则用 `base`（其他群系完全不变）。
沙滩、平原各用一套 s：**`boostBeachArea` 默认 24（最终面积 ×24 → 总线性 ×4.90）**、**`boostPlainsArea` 默认 6（最终面积 ×6 → 总线性 ×2.45）**；
这两个值是**最终面积倍数（相对原版，已含 biomeZoom 的 ×2^biomeZoom）**，实现里 s = √面积 / 2^biomeZoom
（biomeZoom=1 → 沙滩 s≈2.449、平原 s≈1.2247）。≤1 = 关闭。

**地形横向拉伸（0.5.9）**：`stretch` 默认 2.0 —— RTGWorld 的 simplex / cellular 噪声输入坐标先除以 2，
地形 / 河流 / 湖泊的波长整体 ×2（山体更宽、坡更缓，高度不变）。1 = 关闭。

**高海拔补矿（0.5.13）**：原版矿石的 y 范围写死在 ≤128（煤 128、铁 64、钻石 16 …）。现在把
**`[64, maxY)`** 整段补上**煤和铁**（其他矿不在山上生成），密度按原版（×1）
—— 煤 60 脉/区块、铁 120 脉/区块，y 在 `[64, maxY)` 均匀取。矿是替换石头、埋在内部的，要挖才看得到。

## 六、已知限制

| 项 | 状态 |
|---|---|
| 实机测试 | **0.5.6 已通过**（Outlands 0.13.2，2026-12-26）；0.5.9 实测最高 310；0.5.10 未实机 |
| 旧存档升级 | 0.5.6 存档 → 0.5.7：新生成区块按 zoom 6 的群系布局生成，与旧区块会出现断层；`-Drtg.highworld.biomeZoom=0` 可保留旧布局 |
| 道路网络 | **不内置**。古道系统只保留在 `feature/roads` 分支，主线 0.5.3 起已移除全部道路代码；跨海桥段的观感还不够，不适合直接内置 |
| 洞穴 | 扩展段用独立的三维噪声雕刻，不是 RTG 原算法，洞形相近但不同；阈值未实机校准 |
| 结构 | 只在 0..255。矿井 / 村庄 / 要塞 / 神殿的选址与放置都基于 primer |
| JourneyMap（世界地图） | **未测试**。高度未适配——CaveBiomesAPI 没有它的补丁，地图高度可能不准，未实机验证 |
| BetterCaves / ModernCaves | 全按 256 硬编码，扩展段不参与雕刻 |
| 与其他替换 Chunk 光照的 mod | 未验证。理论上和 Alfheim 一样会冲突 |
| 上游源码基线 | 公开源码只到 9.0，**不含 9.0.4 那 43 个未推送的类**，详见 [docs/upstream.md](docs/upstream.md) |
| 地形与 9.0.4 是否完全一致 | 地形数学已逐常量比对，相同；但类组织方式不同，没法 100% 保证 |

## 七、构建

推送到仓库后 GitHub Actions 自动跑，构建产物在 Actions → 对应 run → Artifacts。

> 那只是构建产物的临时存放点（90 天后过期）。**正式下载请用上面的 Release 链接。**

流水线配置（**这两个 JDK 都要，别只留一个**）：

| 环节 | 用什么 | 原因 |
|---|---|---|
| 跑 Gradle | **JDK 25** | RFG 2.0.6 的插件 jar 是 Java 25 字节码（major 69），低版本 JVM 直接 `Unsupported class file major version` |
| Gradle 版本 | **9.9.4** | Gradle 8.x 不支持 JDK 25 |
| 编译 toolchain | **JDK 8** | 1.12.2 的 mod 必须输出 Java 8 字节码，否则 Mixin 的 ASM 解析不了 |

> 「跑在 JDK 25」和「编译成 Java 8」是两件事：前者是构建环境，后者是产物格式。

本地构建：

```bash
mkdir -p libs
curl -L -o libs/BiomesOPlenty-1.12.2-7.0.1.2445-universal.jar \
  https://cdn.modrinth.com/data/HXF82T3G/versions/e5wgKLKS/BiomesOPlenty-1.12.2-7.0.1.2445-universal.jar
curl -L -o libs/cavebiomesapi-1.1.6.jar \
  https://cdn.modrinth.com/data/5PQiDrTN/versions/3ooTo5K6/cavebiomesapi-1.1.6.jar
gradle build -Porg.gradle.java.installations.paths="$JAVA8_HOME"
```

产物在 `build/libs/`，装进游戏的是**不带 `-dev` 后缀**的那个。

## 八、许可证

GPL-3.0，见 [LICENSE.txt](LICENSE.txt)。

**本项目反对 Anthropic 限制公开研究。**

本项目是 [RTG Plus](https://github.com/Zeno410/Realistic-Terrain-Generation-Plus) 的 fork，基线是该仓库 `main` 分支的 `ce51d0573a`（2026-09-14）。

CaveBiomesAPI 是 GPL-3.0，与本项目一致。Biomes O' Plenty 为可选编译依赖，不打包。

所有相对上游的改动逐条记录在 [PATCH.md](PATCH.md)。

---

<a id="ai-assistance"></a>

## 声明：本 mod 由 AI 辅助开发

**本 mod 由 AI 辅助开发。**

具体分工：

| 环节 | 由谁完成 |
|---|---|
| 需求定义、目标取舍、是否继续的判断 | 项目作者 |
| 反编译整合包内 202 个 jar、扫描世界高度 API 调用 | AI 助手 |
| 分析 RTG 字节码、定位 256 的真实来源、比对五个仓库的类集合 | AI 助手 |
| Java 代码编写、Gradle 构建脚本、CI 工作流 | AI 助手 |
| 构建失败排查（共 2 次：JDK 版本、toolchain 插件） | AI 助手 |
| 文档撰写 | AI 助手 |
| 实机测试与验收 | **项目作者（0.5.6，2026-12-26 通过）** |

需要说明的是：

- 文中所有关于 RTG 内部结构与 256 来源的结论，均来自对 jar 字节码的解析与公开源码的查阅，不是推测
- `ExtendChunkAPI` / `WorldHeightAPI` 的签名都经过实际编译验证
- **但游戏内行为尚未验证。** 编译通过不等于功能正确
- 代码没有经过第三方审查
- 装饰密度的数学（`loops / range` 保持不变）是推导结果，没有实机统计佐证

如果你认为 AI 辅助开发的代码不适合进入你的整合包，这是合理的判断，本项目不对此做任何辩解。

---

<a id="english"></a>

# English

> [!WARNING]
> **0.5.6 passed in-game on Outlands 0.13.2 (2026-12-26, FCL phone): launches, loads a world,
> height probe OK (active=true), highest mountain 285, 448 boundary works. 0.5.7 / 0.5.8 are not yet tested in-game.**
> Cave thresholds and decoration density have not been measured statistically.
> **Old 0.5.6 saves -> 0.5.7**: the biome zoom changes 4 -> 6, so newly generated chunks get a different
> biome layout and a seam against old chunks; add `-Drtg.highworld.biomeZoom=0` to keep the old layout. Use a new world.
> Do not install it into a save you care about. It also **replaces your current RTG** (same modid).

> **This mod was developed with AI assistance.** Full disclosure at the [end of this section](#ai-assistance-english).

## 1. What this mod does

RTG Plus already produces taller mountains than vanilla, but the **ceiling is still 256**. RTG's own
terrain functions have no such limit - Minecraft's storage layout is what pins it.

With this installed:

- Peaks reach roughly **300-380** (configurable, hard ceiling 447)
- The 0..255 band is stretched, so vertical relief grows from about 1x to about 2.4x
- Trees, grass, flowers, mushrooms and pumpkins follow the terrain upward
- Snow appears on cold peaks

## 2. Why 256 is hard

| Where | Structure | Consequence |
|---|---|---|
| `Chunk` | `ExtendedBlockStorage[] storageArrays`, allocated as `new ExtendedBlockStorage[16]` | 16 sections x 16 = 256 |
| `ChunkPrimer` | `char[] data = new char[65536]` | 16x16x256, index `y << 8 \| z << 4 \| x` |
| `World` | `isOutsideBuildHeight(y)` -> `y < 0 \|\| y >= 256` | build/break checks |
| `AnvilChunkLoader` | NBT Sections array | save format |
| `SPacketChunkData` | section bitmask | network sync |
| `WorldLightManager` | per-section light arrays | lighting |

RTG's `generateTerrain` looks like this:

```java
for (int y = 0; y < 256; y++) {
    if (y > height) { /* water or air */ }
    else            { /* stone */ }
}
```

That `256` is forced by `ChunkPrimer`'s length, not chosen.

**So a Mixin that merely scales the noise array cannot work** - the array physically cannot hold
blocks above 255. It only deepens the relief inside 0..255, and peaks still stop around 227.

## 3. How this mod works

The backend is **CaveBiomesAPI**, the only working world-height extension for 1.12.2. It widens
`Chunk` section count together with the network packet, lighting and save format:

```
MAX_SECTIONS = 32          -> total span 512 blocks
min_world_y in [-256, 0]
max_world_y in [256, 512]
```

**But it does not touch `ChunkPrimer`.** A generator can still only write 0..255; anything above
must be written into chunk sections directly via `ExtendedChunkAPI.setBlockState()`.

This project modifies RTG's source rather than patching at runtime. All extension logic lives in
**one new file**: `rtg/world/gen/SkyRailwaySupport.java`.

Three stages:

```
(1) scaledCopy(noise)      build an amplified copy (the cached original is left untouched)
(2) RTG fills 0..255       using the amplified copy, so mountains rise immediately
(3) fillExtended(chunk)    after the chunk exists, fill 256..h
```

**Why two stages are unavoidable**: `ChunkPrimer` is a fixed `char[65536]`, so RTG cannot write
above 255 while filling it. Anything above must wait until the `Chunk` is built, then be written
through CaveBiomesAPI.

Four details that matter:

| Problem | Handling |
|---|---|
| `ChunkLandscape` is cached; scaling it in place amplifies again on every cache hit | Amplify a copy, leave the original alone |
| After scaling, RTG paints a grass top at y=255 because it thinks that is the summit | Replace that block with stone when filling above |
| `storageArrays` only has 16 sections, writes above fail | Reflectively grow the array (find the field by type, not by obfuscated name) |
| `heightMap` stops at 255, so trees look for ground at 255 | Recompute `generateSkylightMap()` after filling |

**Caves** in the extended band (above 256) use a different mechanism:

Vanilla `MapGenCaves` writes through `ChunkPrimer` in `addTunnel` / `addRoom`, so it physically
cannot reach above 255 and cannot be reused. The extended band therefore uses a separate 3D-noise
carver (`SkyRailwayCaves`): a block is carved out when two independent noise fields both sit close
to their own zero isosurface, which yields winding tube-like tunnels.

| Property | Default | Meaning |
|---|---|---|
| `rtg.highworld.caveWidth` | 0.07 | Tunnel radius; 0 disables extended-band caves |
| `rtg.highworld.caveScaleXZ` | 0.05 | Horizontal frequency, lower is smoother |
| `rtg.highworld.caveScaleY` | 0.10 | Vertical frequency |

`caveWidth` was derived from the noise distribution (0.07 carves roughly 2.6% of the volume,
close to vanilla cave density) and **has not been calibrated in-game**. Lower it if caves are too
dense, raise it if too sparse; a 0.02 step is clearly visible.

Carving runs after the stone is filled and before the skylight map is recomputed, and each column
keeps five intact layers below its surface so the mountainside is never punctured.

Decoration is handled in two different ways:

| Kind | How Y is chosen | Handling |
|---|---|---|
| **Threshold** (trees, cactus, crops, fallen logs, shrubs) | `y` comes from `world.getHeight()`, `maxY` is just a gate | Raise the gate to 447 - **density is unaffected** |
| **Sampled** (grass, flowers, mushrooms, pumpkins, reeds, cobwebs, boulders, sponge) | `rand.nextInt(maxY)` | Widen the range to 448 and **scale the loop count back up**, keeping density constant |

There is also a less obvious trap: the generators themselves hardcode a ceiling.

- `WorldGenDoublePlant` (vanilla): `blockpos.getY() < 254`
- `WorldGenFlowersRTG` (RTG's own): `pos.getY() < 255`

Both were raised, otherwise a correct sampling range still produces nothing up high.

## 4. Requirements

| Required | Version | Notes |
|---|---|---|
| **CaveBiomesAPI** | 1.1.6 | Provides the height extension and section-array resizing; missing it causes `NoClassDefFoundError` |
| **MixinBooter** | 12.6+ | CaveBiomesAPI's mixins are loaded through it |

| Optional | Version |
|---|---|
| Biomes O' Plenty | 7.0.1.2445 |

## 5. Installation

### 1. Remove Alfheim

**This is mandatory, not a suggestion.**

Alfheim's `ChunkMixin` takes over `Chunk.getLightFor` / `setLightFor` / `getLightSubtracted` /
`generateSkylightMap` with `@Overwrite`, and everything inside assumes Y stays within 0..255.
CaveBiomesAPI contains a hard check that throws `LoaderException` when it detects Alfheim:

```java
public static boolean conflicts(int minY, int maxY, boolean alfheimInstalled) {
    return alfheimInstalled && (minY < 0 || maxY > 256);
}
```

**Keeping Alfheim means the world height must stay at 0..256. Pick one.**

### 2. Remove the old RTG

Same modid (`rtg`); they cannot coexist.

### 3. Drop the jar in

`RTGP-SkyRailway-1.12.2-9.1.0-0.6.1.jar` goes into `mods`.


Do **not** use the `-dev` / `-sources` / `-javadoc` variants - the `-dev` jar is not reobfuscated
and will not load in game.

### 4. Configure world height

`config/cavebiomesapi.cfg`:

```ini
world {
    I:min_world_y=0
    I:max_world_y=448
}
```

> **CaveBiomesAPI defaults to `-64 .. 320`, not the `0 .. 448` shown above.**
> Skip this step and every peak above **319** is clamped to `maxY - 1` by `fillExtended`,
> flattening whole mountain tops into one plateau - and the 64 blocks below y=0 are pure air,
> wasting four section slots.

Keep `min_world_y` at **0**. RTG only fills 0..255, so a negative minimum just leaves an air pocket
underneath bedrock while consuming section slots.

### 5. JVM arguments

```
-Drtg.highworld.anchor=63 -Drtg.highworld.scale=4.0
```

| Argument | Default | Meaning |
|---|---|---|
| `rtg.highworld.anchor` | 63 | Height above which amplification starts |
| `rtg.highworld.scale` | 4.0 | Amplification factor (150 raw -> 411, ~390 after soft cap by default) |
| `rtg.highworld.softCap` | 380 | Soft cap: increments above it are compressed by `softFactor` |
| `rtg.highworld.softFactor` | 0.2 | Compression factor above the soft cap (1 = no compression) |
| `rtg.highworld.biomeZoom` | 1 | Extra GenLayer zoom layers for biomes (each layer linear x2, area x4; 0 = off) |
| `rtg.highworld.stretch` | 2.0 | Horizontal terrain stretch: noise wavelengths x stretch (wider mountains/rivers/lakes, gentler slopes; 1 = off) |
| `rtg.highworld.mountainLink` | 50 | Mountain linking (bridges only): percent chance a cell with mountain on both sides within `reach` along one axis is absorbed into that mountain biome (0 = off, 100 = always) |
| `rtg.highworld.mountainLinkSteps` | 2 | Bridge iterations (re-rolls each step; 1..8) |
| `rtg.highworld.mountainLinkReach` | 8 | Bridge scan distance in cells (1 cell = 4x2^biomeZoom blocks, 8 blocks at biomeZoom=1; 1..32) |
| `rtg.highworld.boostBeachArea` | 24.0 | Separate boost (0.6.2 branch): **final area multiple** for beach (BiomeDictionary BEACH) relative to vanilla, including biomeZoom (24 -> total linear x4.90; <=1 = off) |
| `rtg.highworld.boostPlainsArea` | 6.0 | Separate boost (0.6.2 branch): final area multiple for plains (PLAINS) relative to vanilla, including biomeZoom (6 -> total linear x2.45; <=1 = off) |

With the defaults (0.5.10), RTG's original 150-block peaks become `63 + 87 x 4 = 411` -> `380 + 31 x 0.2 = about 386` after the soft cap;
174 -> 507 -> ~405; the post-`mountainCap` extreme (about 220) -> 691 -> `380 + 311 x 0.2 = about 442`
(a graded peak; only raw above 226 clamps to the 447 ceiling).

**`scale` and `max_world_y` still belong together.** The amplification is
`anchor + (h - anchor) x scale`; anything above `softCap` is multiplied by `softFactor`, then
clamped to `maxY - 1`. With `softFactor` at 1 (no compression) the 447 plateau comes back.

**Biome size:** `biomeZoom` defaults to 1 (since 0.6.1; 3 = x8 in 0.5.17~0.6.0; 5 = x32 in 0.5.15~0.5.16) - one extra `GenLayerZoom` layer wrapped around `genBiomes`,
i.e. biomes **x2 linear, x4 area**. The chain is shared by every
biome, so BoP and other mods' biomes grow with it.
(0.5.16 fix: Outlands' `GenLayer` never calls `getModdedBiomeSize`, so `WorldTypeEvent.BiomeSize` is never fired and
the 0.5.10~0.5.15 `biomeZoom` had no effect at all; `BiomeProviderRTG` now wraps the zoom layers itself.)

**Mountain linking (0.5.15; insertion fixed in 0.5.16; moved after the zoom loop in 0.6.0; bridges only since 0.6.1):** `GenLayerMountainLink` sits after the
vanilla zoom loop (under `GenLayerSmooth`) and before `GenLayerRiverMix` - 1 cell = 4x2^biomeZoom blocks (8 blocks at biomeZoom=1).
**Bridges only:** a non-mountain cell qualifies only if one of the 4 axes (N-S / E-W / both diagonals) has a mountain biome
(BiomeDictionary `MOUNTAIN`) on **both sides within `reach` cells**; it then becomes the nearer side's mountain biome with
`mountainLink`% chance (default 50), repeated `mountainLinkSteps` times (default 2).
So narrow bridges join nearby mountains into ranges; cells next to a mountain without a mountain on the far side stay untouched
(no longer eats neighbouring biomes, mountains no longer balloon).
(0.6.0's "8-neighbour, 50% x 3 steps creep" is removed; 0.5.15~0.5.17 was a 512-block-cell layer before the zoom loop.)

**Separate beach + plains boost (0.6.2 branch feature/beach-plains-boost, 0.2):** new `GenLayerBiomeBoost` (same slot under `GenLayerSmooth`) -
re-sampling boost for BiomeDictionary `BEACH` and `PLAINS` only: each output cell takes the normal sample `base(x,z)`
and a coarse sample `coarse(floor(x/s), floor(z/s))`; if the coarse sample is the target biome, use it (area x s^2), otherwise use `base`.
Beach and plains use separate scales: **`boostBeachArea` default 24 (final area x24 -> total linear x4.90)**, **`boostPlainsArea` default 6 (final area x6 -> total linear x2.45)**.
These are **final area multiples relative to vanilla (already including biomeZoom's x2^biomeZoom)**; s = sqrt(area) / 2^biomeZoom
(biomeZoom=1 -> beach s~2.449, plains s~1.2247). <=1 = off.

**Horizontal terrain stretch (0.5.9):** `stretch` defaults to 2.0 - RTGWorld's simplex / cellular noise
inputs are divided by 2, so terrain / river / lake wavelengths are doubled (wider mountains, gentler
slopes, same heights). 1 = off.

**High-altitude ores (0.5.13):** vanilla ore bands stop at y 128 (coal 128, iron 64, diamond 16 ...). Now the whole
**`[64, maxY)`** band gets **coal and iron** only (no other ores on mountains), at the **vanilla (1x)** per-height density
- coal 60 veins/chunk, iron 120 veins/chunk, y uniform in `[64, maxY)`. Ore replaces stone (buried - dig to see it).

## 6. Known limitations

| Item | Status |
|---|---|
| In-game testing | **0.5.6 passed** on Outlands 0.13.2 (FCL, phone, 2026-12-26): height probe all good, highest mountain 285, 448 boundary works; 0.5.9 tested: highest 310, bald, biomes too small -> 0.5.10 raises scale 4.0 / biomeZoom 4 / high-altitude ores (untested) |
| Old-save upgrade | A 0.5.6 save opened with 0.5.7+ generates new chunks with the zoom-6 biome layout -> a seam against old chunks; add `-Drtg.highworld.biomeZoom=0` to keep the old layout |
| Road network | **Not built in.** The ancient-road system is kept only on the `feature/roads` branch; all road code was removed from the main line in 0.5.3. The sea-bridge visuals were not good enough to ship |
| Caves | The extended band uses a separate 3D-noise carver, not RTG's own algorithm; similar look, different shape, threshold not calibrated in-game |
| Structures | Still 0..255. Mineshafts, villages, strongholds and temples all place through the primer |
| JourneyMap (world map) | **Untested.** Height not adapted — CaveBiomesAPI ships no patch for it, so map height may be wrong; never verified in-game |
| BetterCaves / ModernCaves | Hardcoded to 256; the extended band is not carved |
| Other Chunk-lighting replacements | Untested; likely conflicting in the same way Alfheim is |
| Upstream baseline | Public source only reaches 9.0 and **lacks the 43 classes never pushed for 9.0.4**, see [docs/upstream.md](docs/upstream.md) |
| Exact parity with 9.0.4 | Terrain math compared constant by constant and identical; class organisation differs, so no absolute guarantee |

## 7. Building

Pushing to the repository triggers GitHub Actions; build outputs appear under Actions -> run -> Artifacts.

> That is only temporary storage for build outputs (expires after 90 days). **Use the Release link above for the official download.**

Both JDKs are required:

| Stage | Uses | Why |
|---|---|---|
| Running Gradle | **JDK 25** | RFG 2.0.6's plugin jar is Java 25 bytecode (major 69); older JVMs fail with `Unsupported class file major version` |
| Gradle version | **9.9.4** | Gradle 8.x cannot run on JDK 25 |
| Compile toolchain | **JDK 8** | 1.12.2 mods must emit Java 8 bytecode or Mixin's ASM cannot parse them |

Local build:

```bash
mkdir -p libs
curl -L -o libs/BiomesOPlenty-1.12.2-7.0.1.2445-universal.jar \
  https://cdn.modrinth.com/data/HXF82T3G/versions/e5wgKLKS/BiomesOPlenty-1.12.2-7.0.1.2445-universal.jar
curl -L -o libs/cavebiomesapi-1.1.6.jar \
  https://cdn.modrinth.com/data/5PQiDrTN/versions/3ooTo5K6/cavebiomesapi-1.1.6.jar
gradle build -Porg.gradle.java.installations.paths="$JAVA8_HOME"
```

Output lands in `build/libs/`. Ship the jar **without** the `-dev` suffix.

## 8. License

GPL-3.0, see [LICENSE.txt](LICENSE.txt).

**This project opposes Anthropic's restrictions on public research.**

This project is a fork of [RTG Plus](https://github.com/Zeno410/Realistic-Terrain-Generation-Plus),
baselined at `ce51d0573a` (2026-09-14) on its `main` branch.

CaveBiomesAPI is GPL-3.0 as well. Biomes O' Plenty is an optional compile-only dependency and is not bundled.

Every deviation from upstream is recorded in [PATCH.md](PATCH.md).

---

<a id="ai-assistance-english"></a>

## AI assistance disclosure

**This mod was developed with AI assistance.**

Division of work:

| Stage | Done by |
|---|---|
| Requirements, goal trade-offs, go/no-go decisions | The project author |
| Decompiling 202 jars from the modpack, scanning world-height API usage | AI assistant |
| Analysing RTG bytecode, locating the real source of the 256 limit, comparing five repositories | AI assistant |
| Java code, Gradle build scripts, CI workflow | AI assistant |
| Build-failure debugging (two iterations: JDK version, toolchain plugin) | AI assistant |
| Documentation | AI assistant |
| In-game testing and acceptance | **The project author (passed on 0.5.6, 2026-12-26)** |

To be clear:

- Every claim about RTG internals and the origin of the 256 limit comes from parsing jar bytecode and
  reading public sources, not guesswork
- Every `ExtendedChunkAPI` / `WorldHeightAPI` signature was validated by actually compiling against them
- **In-game behaviour is verified for Outlands 0.13.2 (0.5.3).**
- The code has not been reviewed by any third party
- The decoration-density arithmetic (holding `loops / range` constant) is derived, not measured

If you consider AI-assisted code unsuitable for your modpack, that is a reasonable position,
and this project makes no argument against it.
