# Changelog

## 0.6.8 —— 修复 LatePopulatingChunk 重入导致的 StructureStart ConcurrentModificationException（Genesis 预生成崩溃）

- 崩溃（2027-01-02，零号-复兴 B0.1.1 测试 / Genesis 2.5.1 预生成 4225 区块时）：
  `StructureStart.generateStructure` → `ConcurrentModificationException`，堆栈经过 `ChunkGeneratorRTG.populate:339`（废弃矿井）← `LatePopulatingChunk.populate` ← `ChunkPresence.populateIfNeeded` → `populateAllNeeded` ← `ChunkProviderServer.provideChunk` ← `World.getChunk` ← `Genesis Pregen$Job.generate`。
- 根因：`LatePopulatingChunk.populate` 在 `provideChunk` 调用栈内**同步递归**地填充 5×5 邻域 → 结构生成（`setBlockState` 触发 `World.getChunk` → `provideChunk`）时再次进入同一个 `StructureStart.generateStructure`（重入）→ 内层 `iterator.remove()` 让外层迭代器失效。
- 修法（方案 A，只改 `LatePopulatingChunk.java`）：
  - 新增 `ThreadLocal` 重入标记 `POPULATING` + 延迟队列 `PENDING`；
  - 已处于一次 populate 调用栈时，`populate()` 不再立刻执行，只把 `ChunkPresence.populateAllNeeded()` 入队并返回；
  - 最外层 `populateAllNeeded()` 结束后，同一线程按队列顺序 drain（drain 期间仍视为「在 populate 中」，新触发的继续入队）；
  - `finally` 清空队列并复位标记；队列任务异常用 `FMLLog.log.error` 记录，不中断后续 drain；
  - 不改变填充条件（仍是原来的 `generated[8][8]` 与 5×5 扫描），也不改世界生成结果。
- 版本号 0.6.7 → 0.6.8

## 0.6.7 —— 0.6.6 审查修复（3 Major / 7 Nit）+ 像素图标进 jar

- 依据 `RTGP-SkyRailway-0.6.6-代码审查.md`：
  - **M1** `ChunkGeneratorRTG.isMesaPlateau`：守卫 `Id > 255` → `Id < 0 || Id >= mesaPlateauBiome.length`（REID 下 id>255 才真正生效，口径统一）。
  - **M2** `SkyRailwayOres`：补矿带按每种矿的「原版上限」起算——煤从 128 起（避开原版 0..127）、铁从 64 起，整段密度真正「原版 ×1」（原来 64..127 的煤是 ×2）。
  - **M3** `SkyRailwayOres`：加区块门限——区块 64 以上没有实心方块（海洋/平原）就直接跳过，不再每区块白跑 180 条矿脉。
  - **Nit1** `GenLayerMountainLink`：`catch (Throwable)` → `catch (Exception | LinkageError)`。
  - **Nit2** `MOUNTAIN_CACHE`：`HashMap` → `ConcurrentHashMap`。
  - **Nit3** `EventHandlerCommon`：删两个未使用 import（`WorldTypeEvent` / `WorldTypeRTG`）。
  - **Nit4** `WorldGenCacti`：删掉已成死字段的 `sand`（构造函数签名不变）。
  - **Nit5** `PATCH.md` 头部「最后同步」→ 0.6.7。
  - **Nit6** `SkyRailwayOres.oreBand`：去掉 `Math.max(1, …)`——`vanillaCount<=0` 或算出 0 时直接不生成。
  - **Nit7** `SkyRailwaySupport`：`scale` / `softCap` 加 `> 0` 校验，非法 → 警告 + 回落默认值。
  - Nit8（构建链遗留）/ Nit9（REID 下 SparseList 线性扩张）本轮未处理。
- **图标进 jar**：`src/main/resources/rtgp-skyrailway-icon.png`（512×512 像素图标），`mcmod.info` 的 `logoFile` 从 `rtg-logo.png` → 新图标（启动器模组列表可显示）。
- 版本号 0.6.6 → 0.6.7
- 未实机。

## 0.6.6 —— REID 兼容：为 >255 群系 id 铺路（合入 feature/china-terrain 的 REID 部分）

- 从分支 feature/china-terrain（0.6.5-china-terrain-0.1）只合入 REID 相关两处（T01 新群系留在分支，不进主线）：
  - `RTGAPI.highestBiomeID()` 差一：`Math.max(result, ID)` → `Math.max(result, ID + 1)`（最大 id ≥ 256 时 `BIOME_IDS[ID]` 原来会越界）。
  - `ChunkGeneratorRTG.mesaPlateauBiome`：`new boolean[256]` → `new boolean[RTGAPI.getMaxBiomeIDs()]`（`isMesaPlateau(i)` 用 biome id 当下标）。
- 装了 REID（Roughly Enough IDs，modid jeid）时：群系 id 上限 65536（Chunk 群系存 int[]；`trySetIntBiomeArray` 反射已接上）。
- 没装 REID 时两处都退化回原值（256 / 256），行为不变。
- **版本号去掉上游 `9.1.0-` 前缀**：`9.1.0-0.6.4` → `0.6.6`（以后版本号就是 `0.6.x`）。
- 未实机。

## 0.6.4 —— 撤掉沙滩/平原单独放大，群系大小只由全局 biomeZoom 控制

- 0.6.3 实测「没看见仙人掌了，但是沙滩又太大了」→ 撤掉 `GenLayerBiomeBoost`（0.6.2 引入的沙滩/平原单独放大）：
  - 删除 `rtg/world/biome/GenLayerBiomeBoost.java`；
  - `SkyRailwaySupport` 去掉 `BOOST_BEACH_AREA` / `BOOST_PLAINS_AREA` / `boostAreaProperty`；
  - `BiomeProviderRTG` 去掉 boost 插入与日志；
  - README 去掉 `boostBeachArea` / `boostPlainsArea` 行与说明。
- 现在群系大小**只由全局 `biomeZoom` 控制**：默认 `biomeZoom=1` → 相对原版线性 ×2、面积 ×4；
  可用 `-Drtg.highworld.biomeZoom=N`（0..8）调。
- 保留：0.6.3 的仙人掌修复；0.6.1 的山地绵延只搭桥（mountainLink=50 / steps=2 / reach=8）。
- 版本号 9.1.0-0.6.3 → 9.1.0-0.6.4
- 未实机。

## 0.6.3 —— 仙人掌修复（红土高原 / 沙滩不再长仙人掌）+ 合并 feature/beach-plains-boost

- 合并分支 feature/beach-plains-boost（0.6.2-beach-plains-boost-0.1 ~ 0.3）：单独放大沙滩（面积 ×24）与平原（面积 ×5）的 `GenLayerBiomeBoost`（`boostBeachArea` / `boostPlainsArea`）。
- **仙人掌修复**：
  - `WorldGenCacti`：去掉「`!sand && (GRASS || DIRT)` 也能长」的兜底（还会把草方块换成土壤）——仙人掌只在配置的 `soilBlock`（沙 / 红沙）上长；热带高原等草地群系不再长仙人掌。
  - `DecoCactus`：放置前检查落脚点的实际群系，是沙滩（BiomeDictionary `BEACH`）就跳过 —— 区块级装饰用的群系是区块角上那一点采样（`ChunkGeneratorRTG.populate` 的 `blockPos.add(16,0,16)`，上游如此），沙滩列会被隔壁沙漠的仙人掌装饰扫到。
  - `ALLOW_CACTUS` 默认改 **false**：恶地 Mesa / MesaBryce / MesaPlateau / MesaPlateauF / MesaPlateauFM / MesaPlateauM + 热带高原 SavannaPlateau / SavannaPlateauM → 红土高原不再长仙人掌（配置里可再打开）。
- 版本号 9.1.0-0.6.2-beach-plains-boost-0.3 → 9.1.0-0.6.3
- 未实机。

## 0.6.2-beach-plains-boost-0.3 —— 平原面积 6 → 5 倍

（分支 feature/beach-plains-boost 第 3 版；基于 0.6.1）

- 0.2 实测「都差不多合适，再改一下 5 倍平原面积」→ `rtg.highworld.boostPlainsArea` 默认 **6 → 5**
  （最终面积 ×5 → 总线性 √5 ≈ 2.24；biomeZoom=1 时 s = √5/2 ≈ 1.118）。
- 沙滩不变（`boostBeachArea`=24）；其它同 0.2。
- 版本号 9.1.0-0.6.2-beach-plains-boost-0.2 → 9.1.0-0.6.2-beach-plains-boost-0.3
- 未实机。

## 0.6.2-beach-plains-boost-0.2 —— 沙滩 面积 ×24、平原 面积 ×6（boost 拆成两个值）

（分支 feature/beach-plains-boost 第 2 版；基于 0.6.1）

- `boostArea` 拆成两个：`rtg.highworld.boostBeachArea` 默认 **24**、`rtg.highworld.boostPlainsArea` 默认 **6**。
  值是**最终面积倍数（相对原版，已含 biomeZoom 的 ×2^biomeZoom）**：实现里在 biomeZoom 之上乘的线性倍数
  s = √面积 / 2^biomeZoom → biomeZoom=1 时 沙滩 s=√24/2≈2.449（总线性 ×4.90）、平原 s=√6/2≈1.2247（总线性 ×2.45）。
- `GenLayerBiomeBoost` 支持沙滩/平原两套独立 scale（各一条粗采样网格）。
- 日志：`[RTGP] biome boost: beach area x24.0 (scale x2.449...) plains area x6.0 (scale x1.2247...) inserted=true`
- 版本号 9.1.0-0.6.2-beach-plains-boost-0.1 → 9.1.0-0.6.2-beach-plains-boost-0.2
- 未实机。

## 0.6.2-beach-plains-boost-0.1 —— 分支：单独放大沙滩 + 平原（面积 ×3）

（分支 feature/beach-plains-boost，不在 main；基于 0.6.1。分支版本数 0.1 = 第 1 版）

- 新 `GenLayerBiomeBoost`（插在 `GenLayerSmooth` 下面，跟 `GenLayerMountainLink` 同一个位置）：
  只对 沙滩（BiomeDictionary `BEACH`）+ 平原（`PLAINS`）做「重采样放大」：
  每个输出格先取正常样本 `base(x,z)`，再按 1/√3 的坐标取粗样本 `coarse(⌊x/√3⌋,⌊z/√3⌋)`；
  粗样本是沙滩/平原就用它（**面积 ×3、线性 ×√3**），否则用 `base` —— 其他群系完全不动。
- 新属性 `rtg.highworld.boostArea`（默认 3.0；≤1 = 关闭）。
- 日志：`[RTGP] biome boost: area x3.0 (linear x1.7320508) beach+plains inserted=true`
- 版本号 9.1.0-0.6.1 → 9.1.0-0.6.2-beach-plains-boost-0.1
- 未实机。

## 0.6.1 —— biomeZoom 默认 3 → 1（×2）+ 山地绵延改成「只搭桥」

0.6.0 实测反馈：「除了山地群系外的群系，都感觉过大了」+「山地绵延连着其他群系一起生成」。

- **`biomeZoom` 默认 3 → 1**：在 `genBiomes` 外面只包 1 层 `GenLayerZoom` → 群系**线性 ×2、面积 ×4**
  （0.5.17~0.6.0 是 ×8 / ×64；0.5.15~0.5.16 是 ×32 / ×1024）。
- **山地绵延改成「只搭桥」**（`GenLayerMountainLink` 重写）：
  - 0.6.0 的「8 邻有山 → 50% 变山、迭代 3 步」会把挨着山的森林/平原/海…一圈圈吃掉、山体整体变宽 → **撤掉**。
  - 新规则：非山地格只有在 4 条轴（N-S / E-W / 两条对角）里某条轴的**两侧 `reach` 格内都有山**（BiomeDictionary MOUNTAIN）时，
    才按 `mountainLink`%（默认 50）的概率变成（较近一侧的）山地群系；重复 `mountainLinkSteps` 步（默认 **2**）重掷骰。
  - 新属性 `rtg.highworld.mountainLinkReach`（默认 **8** 格，1..32；1 格 = 4×2^biomeZoom 格方块 → biomeZoom=1 时 8 格方块）。
  - 日志：`[RTGP] mountain link: percent=50 steps=2 reach=8 inserted=true`
- 版本号 9.1.0-0.6.0 → 9.1.0-0.6.1
- 未实机。

## 0.6.0 —— 山地绵延重做：链接层挪到 zoom 之后（1 格 32 格方块）+ 8 邻 + 多步

0.5.17 实测「有味道了，但山体链接段过大、噪声过小、更多山连不上」。

- **插入点挪到 zoom 循环之后**（`GenLayerSmooth` 下面、`GenLayerRiverMix` 之前）：
  1 格 = **32 格方块**（0.5.15~0.5.17 是 zoom 循环之前的 512 格方块 → 一连上就是一大块方形）。
- **8 邻 + 多步**：新属性 `rtg.highworld.mountainLinkSteps`（默认 **3**，1..8）——
  每步可再往外爬 1 格（32 格方块），最多 96 格；每格变成「8 邻里出现最多的那个山地群系」。
- `rtg.highworld.mountainLink` 默认 **20 → 50**（噪声更多、更容易连上）。
- 日志：`[RTGP] mountain link: percent=50 steps=3 inserted=true`
- 版本号 9.1.0-0.5.17 → **9.1.0-0.6.0**（feature/biome-expand-mountains 并入 main）
- 未实机。

## 0.5.17 —— biomeZoom 默认 5 → 3（×32 → ×8）

- 0.5.16 实机后觉得 ×32 太大 → `rtg.highworld.biomeZoom` 默认 **3**（3 层 zoom → 群系**线性 ×8、面积 ×64**）。
- 仍可用 `-Drtg.highworld.biomeZoom=N` 调（0..8；每 +1 = 线性 ×2）。
- 其余同 0.5.16。分支 feature/biome-expand-mountains，不发 Release。
- 版本号 9.1.0-0.5.16 → 9.1.0-0.5.17
- 未实机。

## 0.5.16 —— 修复 biomeZoom 从未生效（Outlands 不发 BiomeSize 事件）+ 山地绵延 tryInsert 失败

主人质疑「根本没生成那么大的群系，改这个参数没用」→ 代码核查：**确实没用**。

- **原因 1**：Outlands 0.13.2 的 `GenLayer.initializeAllBiomeGenerators` 没有调用 Forge 的
  `getModdedBiomeSize(worldType, i)`（Outlands 的 GenLayer patch 只保留了方法定义，全库没有调用点；
  Forge 1.12.2 的 patch 里本来在 `i = 6;` 之后有一行 `i = getModdedBiomeSize(worldType, i);`）。
  → `WorldTypeEvent.BiomeSize` 永远不发 → `EventHandlerCommon.onBiomeSize` 是死代码 →
  0.5.10 起的 `biomeZoom`（2 → 4 → 5）**一次都没生效过**，群系一直是 vanilla 默认大小（i=4）。
- **修法**：`BiomeProviderRTG` 在 `genBiomes`（RiverMix）外面再包 `BIOME_EXTRA_ZOOMS` 层
  `GenLayerZoom`（每层线性 ×2），再把 `biomeIndexLayer`（VoronoiZoom）的父链接到新链上并
  `initWorldGenSeed(seed)`。删除 `EventHandlerCommon.onBiomeSize`（Outlands 上永不触发；
  在会发该事件的 Forge/Cleanroom 环境里反而会和手动 zoom 双倍叠加）。
  - 日志：`[RTGP] biomeZoom: +5 zoom layers wrapped around genBiomes (linear x32, area x1024)`
- **原因 2（顺带发现）**：`GenLayerMountainLink.tryInsert(this.genBiomes, ...)` 永远返回 false——
  vanilla `GenLayerRiverMix` 不设 `parent`（两条子链在 `biomePatternGeneratorChain` /
  `riverPatternGeneratorChain` 字段里），walk 从 RiverMix 第一步就 break → `mountainLink` 也没生效过。
- **修法**：`tryInsert` 先沿 parent 找到 RiverMix，再从 `biomePatternGeneratorChain` 往下走。
- 版本号 9.1.0-0.5.15 → 9.1.0-0.5.16
- 未实机。

## 0.5.15 —— feature/biome-expand-mountains：群系再扩大（×32）+ 山地群系绵延

（分支实验，不在 main；基于 0.5.13。旧的 cliff-balance 分支已删除。）

- **群系再扩大**：`biomeZoom` 默认 4 → **5**（再叠 5 层 GenLayer zoom）→ 群系 **线性 ×32、面积 ×1024**（原 ×16）。
- **山地群系绵延**：新增 `rtg/world/biome/GenLayerMountainLink.java`，`BiomeProviderRTG` 在链建好后
  调 `GenLayerMountainLink.tryInsert(...)` 把它插在 vanilla 链的 `GenLayerRareBiome` 之后、zoom 循环之前。
  - 与山地群系（BiomeDictionary `Type.MOUNTAIN`）相邻的格子，按 `-Drtg.highworld.mountainLink`%
    （默认 **20**）的概率改成相邻的那个山地群系；
  - 这 1 格会被后面的 zoom 链放大 2^biomeZoom 格 → 山地伸出去，和附近的山连成绵延的山脉。
  - 新属性 `rtg.highworld.mountainLink`（0..100，0 = 关闭；越界夹取/非法回落）。
  - 日志：`[RTGP] mountain link: percent=20 inserted=true`（插入成功与否）。
- 版本号 9.1.0-0.5.13 → 9.1.0-0.5.15
- 未实机。

## 0.5.13 —— 补矿带改为 [64, maxY)，密度按原版（×1）；+ 诊断日志

0.5.12 实测：「高海拔矿石我根本没看见」→ 分析：补矿带只在 [256, maxY)，原版矿只到 127，
128..256 是空档；矿又埋在石头里。主人定：煤、铁矿带补到 **64..448 都有**，倍数不调、按原版密度。

- `SkyRailwayOres`：补矿带 `[256, maxY)` → **`[64, maxY)`**（带高 384）。
  - 密度 ×2 → **×1（原版每单位高度密度，不翻倍）**：煤 60 脉/区块、铁 120 脉/区块。
  - 仍然只补煤和铁（金/红石/钻石/青金石不补）。
- 新增一次性日志：`[RTGP] ores: band 64..447 coal x1.0 iron x1.0`（第一次执行时打）。
- 版本号 9.1.0-0.5.12 → 9.1.0-0.5.13
- 未实机。

## 0.5.12 —— 高海拔补矿改为「只补煤/铁，比地下更密」

主人要求：高山上只补充煤和铁，而且高山上可以比地下生成的更多，其他矿不在高山上生成。

- `SkyRailwayOres`：高海拔段 [256, maxY) **只生成煤和铁**（去掉 0.5.10 的金 / 红石 / 钻石 / 青金石）。
- 密度：原版「每单位高度」密度的 **×2**（`MOUNTAIN_ORE_MULTIPLIER = 2.0f`）→ 煤 60 脉/区块、铁 120 脉/区块（原 0.5.10 为 30 / 60）。
- 版本号 9.1.0-0.5.10 → 9.1.0-0.5.12（0.5.11 是 feature/cliff-balance 分支的实验版号，未进 main）。
- 未实机。

## 0.5.10 —— 0.5.9 实测反馈：山更高、群系更大、高海拔补矿

主人 0.5.9 实测：最高山 310（要 ~390）、山太光秃（待后续单独处理）、群系不够大（要 ×16）、高山没有矿。

- **scale 2.85 → 4.0**：原始 150 的山顶 → `63 + 87 × 4 = 411` → 经软上限 ≈ 390；174 → 507 → ≈ 405。
- **softFactor 0.35 → 0.2**：配合 scale 4.0，避免 220 的峰被夹到 447 平顶（220 → 691 → 380 + 311 × 0.2 ≈ 442；226 以上才碰 447）。
- **biomeZoom 2 → 4**：GenLayer zoom 再 +4 层 → 群系**线性 ×16（面积 ×256）**；整条链共用，BoP 等 mod 群系一起。
- **高海拔补矿**：新增 `rtg/world/gen/SkyRailwayOres.java`，在 `ChunkGeneratorRTG.populate` 的装饰之后调用：
  把原版矿石（煤/铁/金/红石/钻石/青金石）按「每单位高度数量相同」复制到 [256, maxY) 段
  （计数 = 原版计数 × 扩展段高 / 原版带宽，y 在段内均匀）。
- **作者元数据**：`mcmod.info` 的 `authorList` 由上游 `Team-RTG` 改为 `不鸽的燕子 (bugedeyanzi)`，`url` 指向 fork 仓库；`credits` 保留上游（Team-RTG / Zeno410 / ted80 / KdotJPG）。
- 版本号 9.1.0-0.5.9 → 9.1.0-0.5.10
- 未实机；光秃问题本版未动（主人：「用花草不合适」→ 之后再单独问）。

## 0.5.9 —— 地形横向拉伸（山体更宽）

- 新增 `rtg.highworld.stretch`（默认 **2.0**，范围 1..16）：`RTGWorld` 的 simplex / cellular 噪声实例套 `StretchedSimplexNoise` 包装，输入坐标先除以 stretch → 地形 / 河流 / 湖泊的横向波长 ×2（山体更宽、坡更缓；高度振幅不变）。1 = 关闭。
- 新增文件 `rtg/api/util/noise/StretchedSimplexNoise.java`；`RTGWorld` 构造器里包 simplex（10 个）与 cellular（5 个，lambda 包装）。
- 版本号 9.1.0-0.5.8 → 9.1.0-0.5.9

## 0.5.8 —— 0.5.7 代码复审修复

来源：`RTGP-SkyRailway-0.5.7-代码复审.md`（6 条：中 2、低 3、Nit 1）

- **发现 4（配置健壮性）**：`rtg.highworld.*` 系统属性改走安全解析 —— 新增 `floatProperty` / `softFactorProperty` / `zoomProperty`：缺失用默认值，解析失败 / 非有限值记一次警告并回落默认值（不再 `NumberFormatException` 静态初始化崩溃）；`softFactor` 限制在 (0,1]、`biomeZoom` 夹到 0..8，越界警告并修正。
- **发现 3（文档 + 自检）**：README 的「不会撞 447」加限定条件（对 RTG 典型 raw≤220 成立；raw 约 >241.4 仍会夹到 447 硬顶）。首次 active 时自检并警告：`max_world_y ≤ 320`、`softCap > maxY−1`、`biomeZoom > 0`（提示旧世界新块群系会变与 `-Drtg.highworld.biomeZoom=0`）。
- **发现 1（旧存档兼容，文档）**：README 警告块与已知限制加「0.5.6 旧存档 → 0.5.7：新块群系布局变（zoom 4→6），要旧布局加 `-Drtg.highworld.biomeZoom=0`」。默认仍为 2（big biome 要默认开）。
- **发现 5.1**：`WorldGenPond` 的 257 硬编码改为 `SkyRailwaySupport.buildHeight()`（高海拔池塘可生成）。
- **发现 6（Nit）**：README 实机 / 审查状态统一（0.5.6 已通过；0.5.7/0.5.8 未实机；代码审查：0.5.7 复审）。
- **发现 2（性能）**：仅风险提示，本版未改（待实机测）。
- 版本号 9.1.0-0.5.7 → 9.1.0-0.5.8

## 0.5.7 —— 山更高、群系更大（0.5.6 实机通过后）

0.5.6 实机（Outlands 0.13.2）通过：`height probe` 全部正常（`active=true`、`maxY=448`），最高山 285，448 边界可用。本版按主人要求把地形尺度整体放大：

- **山抬到 ~380**：`rtg.highworld.scale` 默认 2.0 → **2.85**（`63 + (h−63)×2.85`；实测 174 的原始山顶 → 380）。为免原始 198 以上的山撞上 447 被削成平顶，新增 **软上限**：放大值超过 `softCap`（默认 380）的部分再乘 `softFactor`（默认 0.35）向 447 收（原始 220 → ≈425，仍是尖峰）。新属性：`-Drtg.highworld.softCap=380`、`-Drtg.highworld.softFactor=0.35`。
- **群系线性 ×4（面积 ×16）**：监听 Forge 的 `WorldTypeEvent.BiomeSize`，给 RTG 世界的 GenLayer zoom 链 **+2 层**（等同「大型生物群系」倍率）。整条 GenLayer 链共享，BoP 等 mod 的群系一起变大。新属性：`-Drtg.highworld.biomeZoom=2`（每层线性 ×2，0 = 关闭）。
- 高度换算三处（`scaledCopy` / `scaledHeight` / `scaleY`）统一走新的 `scaleValue`，`unscaleY` 同步支持分段反推。
- 版本号 9.1.0-0.5.6 → 9.1.0-0.5.7
- 未实机测试（改动只涉及高度映射与群系层数，链路未变）。

## 0.5.6 —— 0.5.5 复审修复

来源：`RTGP-SkyRailway-0.5.5-代码复审.md`（1 条新问题，低优先级；4 条仍开放）

- **`decoLoops` 两参数版不再 +1**。0.5.5 给两个重载都加了 +1，但两参数版服务的 `rand.nextInt(maxY)` 是半开区间（取值 `0..max-1`，共 `max` 个），正确比例是 `scaleY(max) / max`，不是 `(scaleY(max)+1) / (max+1)`。以默认 `max=255` 为例：正确 `447/255 = 1.7529`，0.5.5 用了 `448/256 = 1.75`，偏差 −0.168%。现已拆成独立实现，三参数版（闭区间 `getRangedRandom`）保持 +1。
- 仍然开放（本版未处理）：`WorldGenPond` 的 257 硬编码、Mesa 色带 / 单层 filler、结构方块污染 255/254、`LimitedBiomeDecorator.clampY`、`DecoTreeSet` 固定 32 粗筛。
- 版本号 9.1.0-0.5.5 → 9.1.0-0.5.6
- 仍未实机测试（与 0.5.5 相比只改了一个密度比例公式）。

## 0.5.5 —— 0.5.4 复审修复

来源：`RTGP-SkyRailway-0.5.4-代码复审.md`（6 条，全部低优先级；其中 1 条是 0.5.4 自己引入的回归）

- **回归修复：`fillExtended` 的 255 格石头**。0.5.4 把 stone@255 无条件放到填充层之后，导致 h=256~258 时表层下方冒出石头层 / filler 夹心。改为只在 255 不属于填充层（h ≥ 259）时写石头。
- **树高越界不再误杀小树**：`DecoVariableTree` / `TreeRTGResizable` 在完整高度越界时先缩到世界顶以内，连最小树都放不下才放弃。
- **`decoLoops` 闭区间 +1**：`getRangedRandom` 是 `min + nextInt(max-min+1)`，范围长度应为 `max-min+1`；原实现少算 1（默认群系约 0.17% 密度偏差）。
- **诊断日志**：`probeLogged` 改为 volatile；第一次调用和第一次 `active=true` 各记一条，避免只看到非扩展世界的记录。
- **`DecoTreeSet`** 的 32 格加注释，说明它是粗筛、真正上界在 `doVariableGenerate`。
- 仍然开放（本版未处理）：`WorldGenPond` 的 257 硬编码（高海拔池塘不会生成，调用方的随机范围暂时无效果）、Mesa 色带与单层 filler 的视觉近似。
- 版本号 9.1.0-0.5.4 → 9.1.0-0.5.5
- 仍未实机测试（与 0.5.4 相比只是边界修复）。

## 0.5.4 —— 0.5.3 代码审查收尾

来源：`RTGP-SkyRailway-0.5.3-代码审查.md`（0.4.1 的 15 条全部验收通过；本版处理 2 条 Major + 5 条 Nit）

- **M1 删除道路残留的死代码**：`ChunkGeneratorRTG` 里为道路服务的整套结构索引机制（`getStructureBoxes`、`StructureIndex`、`SIZEABLE_METHODS`、`STRUCTURE_MAP_FIELDS`、`structureMapFields`、`indexBox`、`chunkKey`、`isSizeable`，约 180 行）在 0.5.3 已无调用方，整段删除，并清掉 5 个不再使用的 import。
- **M2 同步 PATCH.md**：雪层阈值改为 `snowTemp` 参数；`fillExtended` 签名补全为 `(..., long seed, String logger, float snowTemp)`；方法表补 `unscaleY` / `scaledHeight` 与 `decoLoops` 的新语义；文首加「最后同步：0.5.3」。
- **Nit 1** 删除 `src/main/resources/rtgu_at.cfg` 死副本（manifest 只声明 `META-INF/rtg_at.cfg`）。
- **Nit 2** `System.err` 全部换成 `Logger.error`（SkyRailwaySupport ×3、SkyRailwayCaves ×1）。
- **Nit 3** `fillExtended` 的 255 格石头改到填充层之后写，不再被 `h-3..h-1` 覆盖。
- **Nit 4** 地牢 `rand.nextInt(256)` 加注释说明「刻意不扩展」。
- **Nit 5** `catch (Throwable)` 收窄为 `catch (Exception | LinkageError)`，不再吞 `OutOfMemoryError`（SkyRailwaySupport、SkyRailwayCaves、ChunkGeneratorRTG、LoaderGate 共 8 处）。
- 版本号 9.1.0-0.5.3 → 9.1.0-0.5.4
- 与 0.5.3 相比只是删除与清理，未新增功能；仍未实机测试。

## 0.5.3 —— 从主线移除道路代码

道路网络的开发与验证留在 `feature/roads` 分支；主线不再包含任何道路代码，jar 里也不会再有 `rtg.world.road` 包。

- 删除 `rtg/world/road/` 全部 8 个类：`RoadBuilder`、`RoadConfig`、`RoadEdge`、`RoadMaterials`、`RoadNetwork`、`RoadProfile`、`RoadSupport`、`RoadTerrain`。
- `ChunkGeneratorRTG`：移除 `cacheTerrain` 与 `buildChunk` 两处调用。
- `RTGWorld` / `RTGConfig`：移除 `RoadProfile.clear()` / `RoadTerrain.clear()`。
- `RTGConfig`：移除 `[roads]` 分类下 12 个配置项、对应 getter、switch 分支与 `Category.roads`。
- 旧存档 `rtg.cfg` 里残留的 `[roads]` 键会被忽略。
- 版本号 9.1.0-0.5.2 → 9.1.0-0.5.3
- 仍未实机测试。

## 0.5.2 —— 道路默认关闭

实机观察到跨海桥段观感过于简陋：默认 `roadWidth=3` 时 `half=1`，栏杆条件 `half >= 2` 永远不成立；
桥墩按采样点每 4 根，而不是按格数；桥面直接复用路面材质。先把道路默认关掉，等桥的观感处理好再开。

- `roadsEnabled` 默认值 `true` → `false`。新建世界不再生成古道网络。
- `RoadSupport.cacheTerrain` 增加开关判断：关闭时连 16×16 的地形高度缓存也不写，避免每区块的无谓内存开销。
- 配置界面仍可手动打开：`config/RTG/rtg.cfg` → `[roads]` → `roadsEnabled=true`（只影响新生成的区块）。
- 版本号 9.1.0-0.5.1 → 9.1.0-0.5.2
- 仍未实机测试。

## 0.5.1 —— 0.5.0 代码复审修复

来源：`RTGP-SkyRailway-0.5.0-代码复审.md`（7 条：6 条成立，1 条误报）

- **结构包围盒按区块建索引**：`getStructureBoxes` 不再每个区块遍历六个生成器的全部 `structureMap`；改为按区块分桶的索引，只在 `structureMap` 变长时重建。查询从 O(全部结构) 降到 O(周围 7×7 桶)。
- **早退条件修正**：`edges.isEmpty()` 换成「真正穿过本区块的边」判断。候选列表默认间距下几乎永远非空，原来的早退基本不触发。
- **结构 Y 范围补齐**：`insideStructure` 的区间从 `[y, clearTop]` 扩到 `[min(y-1, ground+1), max(y+1, clearTop)]`，覆盖托底、桥墩一路向下的填充、以及桥面栏杆。
- **过滤未生成的结构**：索引只收 `isSizeableStructure()` 为真的候选，避免「幽灵保护区」让道路整列跳过。
- **府邸基座高度修正**：`WoodlandMansionRTG` 改用未截断的浮点噪声算放大高度（新增 `SkyRailwaySupport.scaledHeight(float)`），消除 `(int)` 与 `scaleY` 取整顺序不同造成的一格错位。
- **装饰密度修正**：`decoLoops` 的新范围改为从未缩放的 `minY` 算起，与采样区间一致；`minY > 63` 的装饰不再密度偏低。
- **可变树硬上界**：`DecoVariableTree.doVariableGenerate` 补上 `y + actualHeight >= buildHeight` 检查。
- 复审第 6 条（支线 `villageSpacing < 8` 索引不一致）经核实为误报：`spurFor` 收到的本来就是 `spacingChunks`。

- 版本号 9.1.0-0.5.0 → 9.1.0-0.5.1
- 仍未实机测试。

## 0.5.0 —— 0.4.1 代码审查修复（B1-B4 / M1-M11）

来源：`RTGP-SkyRailway-0.4.1-代码审查.md`

- **B1** `MapGenCavesRTG`：`caveChance` / `caveDensity` 为 0 时 `rand.nextInt(0)` 必崩 —— 护栏变量终于用上了（`densityBase`、`chance`），构造器也先钳到 ≥1。
- **B2** `DecoVariableTree`：删掉 `throw new RuntimeException()` 调试残留。
- **B3** `WoodlandMansionRTG`：选址改回未放大的噪声（primer 只到 255），放置时 `scaleY(lowestY)` 换算；`isValid` 加 `boundingBox.maxY < buildHeight()`。
- **B4** `DecoVariableTree` / `TreeRTGResizable`：新增 `SkyRailwaySupport.unscaleY()`；高度惩罚公式先逆变换回 256 世界尺度，且负值判断改成判 `actualHeightIndex`。
- **M1** `LimitedBiomeDecorator`：`getY() * 2` / `+ 32` 全部 `clampY` 到 `buildHeight() - 1`。
- **M2** 雪线阈值统一：`fillExtended` 增加 `snowTemp` 参数，调用方传 `settings.getClampedSnowLayerTemp()`。
- **M3** `fillExtended` 取 255/254 表层时加 `isNormalCube()` 检查（雪片不再冒充 top/filler）。
- **M4** `DecoTreeSet` 的 `if (true)` 换成 `y + 32 < buildHeight()`。
- **M5** `TreeRTG.doVariableGenerate` / `TreeRTGResizable.doVariableGenerate` 加 Y 上界闸门。
- **M6** `DecoFlowersRTG` / `DecoCobwebs` / `DecoBoulder`：采样下界不再 `scaleY(minY)`，用原 `minY`。
- **M7** `scaledCopy` 钳到 `WorldHeightAPI.getMaxY() - 1`。
- **M8** `LatePopulatingChunk.populateAllNeeded` 的 depth 用 try/finally 还回去。
- **M9** `trySetIntBiomeArray` 反射方法缓存（不再每区块 getMethod / 异常试错）。
- **M10** `growSections` 的 storage 字段缓存。
- **M11** `replaceBiomeBlocks` 直接用 `landscape.river[x*16+z]`（不再每列重算）。
- **Nit 5** 水面/岩浆湖的 `rand.nextInt(256)` → `buildHeight()`。
- 未修：M12-M14（构建/CI 工程化）、其余 Nit（rtgu_at.cfg、PATCH.md、System.err、catch Throwable、dungeon 256、CI 细节、jittered 群系雪判、getCloudHeight 多世界不确定）。
- 版本号 9.1.0-0.4.1 → 9.1.0-0.5.0

## 0.4.1 —— 0.4.0 复审修复

来源：`RTGP-SkyRailway-0.4.0-代码复审.md`

- **结构包围盒加 Y 区间**（新问题 1）：`insideStructure` 还要 Y 区间有交集（`y` 到 `max(y, clearTop)`）才跳过 —— 地下矿井 / 要塞上空的地面道路不再被挖出空洞，海底神殿上方的跨海桥也不会被 XZ 一刀切。
- **包围盒按区块过滤 + 反射缓存**（新问题 2）：
  - `getStructureBoxes(chunkX, chunkZ, margin)` 只返回与本区块外扩 32 格相交的盒子；
  - 反射出来的 Map 字段按 Class 缓存（`STRUCTURE_MAP_FIELDS`），不再每区块 `getDeclaredFields()`；
  - `RoadSupport` 先算 edges / spurs，两样都空就直接返回，不收集包围盒。
- **`groundBelow` 修正**（新问题 3）：循环改成 `yy >= lowest`（真的 48 格）；找不到实心返回 -1，调用方跳过该列。
- **`roadWidth = 1` 断路**（新问题 4）：相邻采样点之间用整数直线补点（按 y 线性插值），贝塞尔端点步长 > 1 也不再跳列。
- **村庄支线**（新问题 5）：`reach` 计入弯道余量（× (1 + 0.4×meander)）；`spacingChunks` 下限 8；`nextInt(villageSpacing - 8)` 加 `max(1, …)`；`areBiomesViable` 挪到距离 / 长度 / 概率检查之后。
- **藤蔓上限**（新问题 6）：`scaleY(200)` → `scaleY(this.maxY)`。
- **结构盒获取移进 try**（新问题 7）：异常不再冒泡进区块 populate。
- 未修：新问题 1 提到的「其它 mod 注册的结构不在 six 生成器里」；旧 #6 的 Mesa 按绝对 y 取色带、只取 254 做 filler 的视觉残留（复审「其他观察」）。
- 版本号 9.1.0-0.4.0 → 9.1.0-0.4.1

## 0.4.0 —— 结构包围盒 / 湖泊 / 扩展段表层

- **道路与结构（#2 完成）**：
  - 不再整块跳过有村庄的区块（撤销 0.3.3 的权宜之计）；
  - 新增 `ChunkGeneratorRTG.getStructureBoxes()`：反射读各 `MapGenStructure` 的 `structureMap`，拿村庄 / 要塞 / 神殿 / 纪念碑 / 府邸 / 矿井的 `StructureBoundingBox`；
  - `RoadBuilder.buildColumn` 里落在包围盒的列直接跳过（不碰那一列）—— 路在结构边缘停下，不再挖房子；
  - 湖泊等后置地形修改：`RoadBuilder` 先看数学高度那格是不是实心，不是就往下找实际地表（≤48 格），再用实际高度算 terrain / 桥；
  - 普通填充分支的 `isAirBlock` 换成 `isAirOrLiquid`（水面 / 岩浆会被填上基础）。
- **扩展段表层（#6 完成）**：
  - `fillExtended` 不再用 `baseBiome().topBlock / fillerBlock`；
  - 直接取 0..255 那段 RTG surface 已画好的 255 / 254 格（含 surface blend 与 BiomeConfig 自定义）；
  - 取不到时回落到 `realistic.surface().getTopBlock() / getFillerBlock()`，最后才用原版群系方块。
- 版本号 9.1.0-0.3.3 → 9.1.0-0.4.0

## 0.3.3 —— 按代码审查报告修一轮

来源：`RTGP-SkyRailway-代码审查.md`（7 条，静态审查）。

- **#1 桥面没有支撑**（RoadBuilder）：
  - 桥（`rise > maxFill` 或跨水）每一列桥面下都补一层 `foundation` 托底 —— 砂砾路面不会再掉；
  - 桥墩能穿过水，一直落到实际地面 / 海床（以前只判 `isAirBlock`、停在 SEA_FLOOR=62）；
  - `ground < SEA_FLOOR` 的海面列也走桥的逻辑（以前 `rise=1` 时一段支撑都没有）。
- **#2 道路与结构 / 村庄**（部分）：
  - `ChunkGeneratorRTG.populate` 把 `hasVillage` 传给 `RoadSupport.buildChunk`，有村庄的区块整块不铺路；
  - 未修：湖泊改写的列、除村庄外的其它结构（仍按数学高度铺）。
- **#3 道路缓存过期**（RoadProfile / RoadTerrain）：
  - `RTGConfig.sync()` 里清两处缓存；`RTGWorld.onWorldLoad` / `onWorldUnload` 也清。
- **#4 村庄支线设置**（RoadNetwork）：
  - 不再写死 `VILLAGE_SPACING=48`，改用 `settings.villageDistance`；
  - 扫描范围按 `roadSpurMaxLength / (villageDistance × 16)` 推导（不再固定 ±1）；
  - `useVillages=false` / 未开结构生成时不铺支线。
- **#5 藤蔓上限**（DecoLeafVines）：`while (start.getY() < 200)` → `scaleY(200)`，300 格以上的树叶也能长藤蔓。
- **#6 扩展段填充层**（部分，SkyRailwaySupport.fillExtended）：`h-3..h-1` 不再用 `y >= 256` 截断，`h = 256..258` 的列也有完整 3 层填充；表层材质仍未走 RTG surface 逻辑。
- **#7 roadWidth=1 断点**（RoadProfile）：采样数 `ceil(L) + 1`，相邻采样 ≤ 1 格，取整后不会跳过整列。
- 版本号 9.1.0-0.3.2 → 9.1.0-0.3.3

## 0.3.2 —— 给自动订阅的两处补上闸门

- 两个带 `@Mod.EventBusSubscriber` 的类漏了 `LoaderGate` 闸门（FML 会自动订阅它们，不看 `initPre` 有没有返回）：
  - `RTGConfig.onConfigChange`：加载器不受支持时 `globalConfig == null`，一旦收到 `OnConfigChangedEvent` 就会在 `sync()` 里空指针 —— 现在先判 `LoaderGate.isSupported()`；
  - `RTGWorld.onWorldLoad` / `RTGWorld.onWorldUnload`：不受支持时直接返回，不再打日志、不再碰 `world.getChunkProvider()`。
- `mcmod.info` 英文描述里的 `disables itself on Cleanroom 0.7.0+` 改为 `cannot be enabled on Cleanroom 0.7.0+`（与 README 的「无法启用此 mod」统一）。
- 版本号 9.1.0-0.3.1 → 9.1.0-0.3.2

## 0.3.1 —— 类名/文件名跟随新名字

- 更名后还留着旧名字的类与文件一起改掉：
  - `rtg/world/gen/HighWorldSupport.java` → `SkyRailwaySupport.java`（类 `HighWorldSupport` → `SkyRailwaySupport`）
  - `rtg/world/gen/HighWorldCaves.java` → `SkyRailwayCaves.java`（类 `HighWorldCaves` → `SkyRailwayCaves`）
  - 35 个引用这两个类的 Java 文件同步改名
- `settings.gradle.kts`：`rootProject.name` 从 `RTGP-HighWorld` 改成 `RTGP-SkyRailway`
- 注释与日志字符串里的 `RTGP-HighWorld` 改成 `RTGP-SkyRailway`
- README / PATCH.md 里的 `HighWorldSupport` / `HighWorldCaves` 全部同步
- 没改的：`rtg.highworld.*` 这几个 JVM 参数名（`-Drtg.highworld.anchor` 等）—— 它们是给玩家用的参数名，不是文件名；要改的话得连 README 一起改
- 版本号 9.1.0-0.3.0 → 9.1.0-0.3.1

## 0.3.0 —— 更名 RTGP-SkyRailway + 运行环境闸门

### 更名

- 模组名改为 **RTGP-SkyRailway**（中文名 **RTGP-天路**，简称 **RTGP-SR**）。
  寓意：**我们终将突破层层困难，取得成功。**
- modid 仍是 `rtg`，世界类型名仍是 `RTG`，配置文件目录仍是 `config/RTG` ——
  旧存档、旧配置原样可用。
- jar 名从 `RTG-1.12.2-highworld-*` 改为 `RTGP-SkyRailway-1.12.2-*`。
- `@Mod(version)` 和 `mcmod.info` 的 version 一起改成 `9.1.0-0.3.0`
  （之前 `mcmod.info` 里的 `9.1.0-0.1.3` 是陈旧的）。

### 新增：运行环境闸门 `rtg.compat.LoaderGate`

| 环境 | 行为 |
|---|---|
| Outlands 2026-11-11 及以后 | 正常启用 |
| Cleanroom 0.3.0 - 0.6.13 | 正常启用 |
| **Cleanroom 0.7.0 及以后** | **无法启用此 mod**：不注册世界类型、不读配置、不订阅事件、不改世界生成；日志打 4 行说明；游戏照常运行，不崩 |
| 其它（原版 Forge 1.12.2） | 按原行为启用 |

- 版本来源（全靠反射，编译期不依赖任何一个加载器）：
  - Outlands：`net.minecraftforge.common.LoaderVersion.getBuildVersion()`，格式 `2026.12.14-1`，
    取日期部分和 `2026-11-11` 比；读不到就退到 mod 容器 `outlands` 的版本。
  - Cleanroom：`com.cleanroommc.common.CleanroomVersion.getVersion()`，取 `major.minor.patch`，
    落在 `[0.3.0, 0.6.13]` 才算支持；读不到就退到 mod 容器 `cleanroom` 的版本。
  - 都读不到（或解析失败）就放行，不误伤。
- 无法启用时的 4 行日志（中英各一遍写在同一行）：
  1. `RTGP-SkyRailway 无法启用：<加载器 版本> 不在支持范围内。`
  2. `支持的版本：Outlands 2026-11-11 及以后、Cleanroom 0.3.0 - 0.6.13。`
  3. `本模组不注册世界类型、不读配置、不订阅事件，没有改动任何东西。`
  4. `游戏会照常运行，这不是崩溃。`
- 无法启用时的配套防护：
  - `RTG.initPre` 直接返回（后面所有生命周期事件也都会直接返回）；
  - `RTGAPI.checkWorldType()` 返回 false（不会懒创建 `WorldTypeRTG`）；
  - `RTGConfig.RTGGuiConfigFactory.hasConfigGui()` 返回 false（Mod 列表里的 Config 按钮点不开，
    避免配置没读时开界面 NPE）；`RTGGuiConfig.getElements()` 加了 null 防护；
  - `EventHandlerClient.onGuiCreateWorld` 直接返回（它原本会碰 `RTGConfig`）。

### 文档

- `README.md` 最开头加「支持的版本」红色横幅（`docs/supported-versions.svg`）+ 同样的文字列表；
- 标题改为 RTGP-SkyRailway（RTGP-天路 / RTGP-SR），并写上名字寓意。

## 0.2.4

### 修正 · 第三轮复查

- **采样区间的下界没换算**：`DecoBoulder` / `DecoCobwebs` / `DecoFlowersRTG` 里
  `getRangedRandom(rand, this.minY, decoSampleRange(this.maxY))` 的 minY 还是原值。
  例：SavannaPlateau 的巨石 minY=110，在 448 世界里等价于 157，采样区间却从 110 开始，
  多出 110~157 这一段无效候选（约 14% 浪费）。
  改为 `getRangedRandom(rand, HighWorldSupport.scaleY(this.minY), ...)`。
  默认 minY 是 1 / 60，scaleY 后不变。
- `decoMaxY()` 现在已无调用方（全部改走 `scaleY(this.maxY)`），保留不动。

## 0.2.3

### 修正 · 第二轮全量复查

- **装饰的下界 minY 也没换算**：上一轮把 maxY 改成 scaleY 了，但比较式另一头
  `y >= this.minY` 还是原值。`RealisticBiomeVanillaMesaPlateauF` 的树设了 minY=74、
  `RealisticBiomeVanillaSavannaPlateau` 的巨石设了 minY=110，这些阈值在 448 世界里的
  等价高度分别是 85 和 157。已改为 `HighWorldSupport.scaleY(this.minY)`。
  受影响：DecoTree 及四个 DecoVariable 子类、DecoCrop、DecoShrub、DecoWorldGen、DecoBoulder。
  默认值（1 / 60 / 63）本来就 <= anchor(63)，换算后不变。
- **云层卡在山腰**：`WorldTypeRTG.getCloudHeight()` 写死 256，山体最高能到 377，
  云会从山顶穿过去。改为 `max(256, buildHeight() - 64)`：448 世界是 384，原版高度仍是 256。

## 0.2.2

### 修正 · 扩展高度没接完的几处硬编码

- **树线被抹掉了**：`DecoTree` / `DecoCactus` / `DecoCrop` / `DecoFallenTree` / `DecoShrub` /
  `DecoVariableFallenTree` / `DecoWorldGen` 的 `setMaxY` 之前写的是
  `Math.max(maxY, decoMaxY())`，把群系刻意设的小上限（灌木 90、倒木 80、巨石 80……）
  一律抬到了 447，高山上该没有的灌木/倒木/蘑菇全冒出来了。
  改为保存原值，比较时用 `HighWorldSupport.scaleY(maxY)` 按地形的放大公式换算
  （90 -> 117，80 -> 97，255 -> 447）。`DecoVariableTree` 等四个子类一并改。
- **`decoSampleRange` 无视原值**：之前只要开了扩展高度就一律返回世界最大高度 448，
  同一批「只该长在 90 以下」的装饰采样范围也被拉满。改为 `scaleY(originalMaxY)`。
- **`decoLoops` 的比例**：新范围改用 `scaleY(maxY) - scaleY(minY)`，与采样范围一致。
- **藤蔓上不去**：`DecoLeafVines` / `WorldGenVinesRTG` 的 `maxY` 还是 200 / 254，
  256 以上没有藤蔓。改为换算后的值。
- **树的光照追踪从 255 起算**：`SkylightTracker` 的 `lowest[x][z]` 初始值写死 255，
  256 以上种下的树永远更新不到这个值，`checkLighting` 从错误的高度往下扫。
  改为 `buildHeight() - 1`。
- **松树还卡在 256**：`TreeRTGPinusMonticola` 的外层判断和叶子判断里各有一处 256
  （只改了第三处），高于 255 的松树直接 `return false`。两处改用 `buildHeight()`。
- **h == 256 的列被跳过**：`fillExtended` 里 `h <= VANILLA_MAX_Y` 应为 `h < VANILLA_MAX_Y`，
  刚好落在 256 的那一列会少掉表层方块（表现：那列顶上是石头而不是草）。
- **道路缓存没带种子**：`RoadTerrain` / `RoadProfile` 的缓存是静态的、键里只有坐标
  （`edge.key` 也只由节点 id 构成）。同一 JVM 里换一个存档，另一份世界的地形会被当成
  当前世界的路面高度。键里补上 `world.getSeed()`。
- **缺依赖声明**：`@Mod` 的 `dependencies` 里没有 `cavebiomesapi`，没装时 FML 不会给
  可读的缺失提示，而是 `NoClassDefFoundError`。已加 `required-after:cavebiomesapi`。

## 0.2.1

### 调整 · 扩展段洞穴向下延伸

- `HighWorldCaves` 的雕刻下界从 `VANILLA_MAX_Y`（256）改为常量 `CAVE_FLOOR_Y = 200`。
  200..255 这一段现在也会被噪声洞挖开，和 0..255 那边的洞穴生成器
  （BetterCaves / RTG 自带的 `MapGenCavesRTG`）产生重叠，接缝不再是一整层石头。
- 256 以上的洞形**完全不变**：噪声按世界 Y 采样，`yLo` 只决定从哪一层开始算。
- 只在区块最高列超过 `CAVE_FLOOR_Y + SURFACE_GUARD + STEP = 207` 时才会雕刻，
  平原、丘陵、森林不受影响。
- 代价：每区块噪声采样从约 7,857 点涨到约 10,125 点（+29%），只影响高山区块。
- 这个值可以再调：160 连得更深但密度更高，200 偏保守。

## 0.2.0

### 新增 · 古道网络

> **只在分支 `feature/roads` 上，`main` 仍是 0.1.3。**

- **确定性路网**：新增 `rtg.world.road` 包（8 个类）。
  路面位置是 `(世界种子, 坐标)` 的纯函数，没有存档、没有预生成、没有区块加载顺序依赖。
  - 节点：间距 256 格 + ±32% 抖动
  - 连边：每个节点连 3 个最近邻，按 `roadPrune` 随机删 25%
  - 曲线：二次贝塞尔，中点法线方向偏移 ±30% 边长
- **村庄支线**：复刻原版 `MapGenVillage` 的候选点判定（distance=48，salt=10387312），
  村庄候选点到最近节点连一条支路。
  注意：候选点通过 ≠ 真的成村，一部分支线会通向荒地 —— 按古道遗迹理解。
- **纵断面**：平滑（±24 格三角窗）→ 最大开挖包络 → 双向限坡 3 轮。
  必须整条路段一起算，否则区块边界会出现台阶。
- **横断面**：贴地 / 路堤 / 路堑 / 桥 / 隧道 / 半砖过渡。
- **群系材质**：雪原石砖、沙漠砂岩、恶地红砂岩、沼泽木栈道、丛林苔石、高山安山岩、默认砂砾。
- **游戏内可调**：`RTGConfig` 新增 `roads` 分类，出现在 Mod Options → RTG → Config 里。
  改完只影响新生成的区块。

### 修正 · 两处既有缺陷

- **林地府邸被埋进山体**：`WoodlandMansionRTG` 用 `landscape.noise`（放大前）找平地，
  但世界里真实地面已经乘过 2.0，府邸会生成在山体内部。已改为先 `scaledCopy`。
- **天光补丁在扩展高度下完全失效**：`EventHandlerCommon.fixLighting` 硬编码 `y=255` 起，
  而且 255 是实心方块就直接 return —— 山林区块基本都会命中这个 early return。
  已改为从 `chunk.getHeightValue(x, z)` 往下扫。

### 已知限制

- 老区块不会补路；只有新生成的区块有。
- 隧道比例强烈依赖地形起伏，模拟里是 30%，需要实机校准 `roadMaxSlope` / `roadMaxCut`。
- `MapGenVillage.Start` 的 rand 序列无法离线复刻，所以支线无法确认终点是否真的有村庄。

## 0.1.3

### 修正（0.1.2 发布后全量源码复核发现）

- **洞穴可能挖穿山顶**：`HighWorldCaves.carve` 用的是未经钳制的列高度，
  而 `fillExtended` 把 h 钳到了 `maxY-1`。当放大倍数调高、原始高度超过 `max_world_y` 时，
  洞穴的雕刻上界会落到 `maxY-1` —— 正好是表层方块的位置，山顶出现破洞。
  已改为先钳制再计算。
- **天光图被重复计算**：`generateChunk` 里调用了一次，`fillExtended` 结尾又调用一次，
  扩展高度下每区块多跑一整遍 28 段的天光计算。已合并为一次，并把顺序调整为
  「先填充 + 挖洞，再算天光」。
- **枯木长不到高处**：`DecoDeadBush` 的采样范围已扩到 448，但外层门槛还是 `y <= this.maxY`（255），
  256 以上永远不生成。已改为 `decoMaxY()`。
- **花丛多生成 76%**：`DecoFlowersRTG` 的循环补偿被无差别应用，但
  `RealisticBiomeBOPFlowerField` 与 `RealisticBiomeVanillaFlowerForest` 把它设成了
  `GET_HEIGHT_VALUE`（y 取自地形高度，不受采样范围影响）。已改为按 `heightType` 分支。


## 0.1.2

### 新增

- **扩展段洞穴**：256 以上不再是实心山体
  - 新增 `rtg/world/gen/HighWorldCaves.java`，用两条独立三维噪声的零值面相交挖出管状通道
  - 不能复用 RTG 的 `MapGenCaves`：它的 `addTunnel` / `addRoom` 只写 `ChunkPrimer`，够不到 256
  - 2 格粗网格采样 + 三线性插值，每区块约 5000 个噪声点
  - 每列顶部保留 5 层完整地表，不把山面挖穿
  - 雕刻在填石之后、`generateSkylightMap()` 之前
  - 参数：`rtg.highworld.caveWidth`（默认 0.07）/ `caveScaleXZ` / `caveScaleY`

### 变更

- `HighWorldSupport.fillExtended` 签名新增 `long seed` 参数
- `ChunkGeneratorRTG` 调用时传入 `this.rtgWorld.seed()`

### 说明

`caveWidth` 的默认值是按 OpenSimplex 噪声分布推算的（约挖空 2.6%），**未实机校准**。


## 9.1.0-highworld

基于 RTG Plus 公开源码 `ce51d0573a` 改造，把地形推到 256 格以上。

### 新增

- **高度扩展核心** `HighWorldSupport`
  - 地形高度按 `anchor` / `scale` 放大
  - 区块建好后补 256..h 这一段
  - 反射扩容 `Chunk.storageArrays` 到 CaveBiomesAPI 要求的段数
  - 补段后重算天光与高度图
- **装饰全面支持扩展高度**
  - 门槛型（树 / 仙人掌 / 农作物 / 倒木 / 灌木）：放开 Y 上限
  - 采样型（草 / 花 / 蘑菇 / 南瓜 / 芦苇 / 蛛网 / 巨石 / 海绵）：
    采样范围 + 循环次数同比例放大，密度不变
  - `WorldGenDoublePlantRTG` 重写，去掉 vanilla 的 `y < 254` 硬上限
  - `WorldGenFlowersRTG` 的 `y < 255` 改成世界高度
  - `SkylightTracker`、`TreeRTGPinusMonticola` 的 Y 上限
- **高海拔雪层**：`fillExtended` 按群系温度补雪

### 变更

- 构建系统从 ForgeGradle 5.1 + Gradle 7.2 换成 RetroFuturaGradle 2.0.6 + Gradle 9.9.4
- CI：JDK 25 跑 Gradle，JDK 8 做编译 toolchain
- 移除 JEID 编译依赖，改用反射调用 `setIntBiomeArray`
- `mcmod.info` / `RTGAPI` 的构建期 token 改成硬编码

### 修正（构建通过后自查发现）

- `scale` 默认值 2.8 → **2.0**。2.8 配合 `max_world_y=448` 会把原始高度超过 200.5 的列夹到 447，
  山顶塌成平台；2.0 的夹取阈值是 255.5，碰不到
- `DecoSponge` 还原为原始逻辑。它的 `maxY=45` 是「水底往下多少格」，被误当成世界高度，
  导致密度降到 1/17 且海绵能长到山上
- `decoLoops` 新增 `minY` 感知重载，修正 `DecoBoulder` 等约 0.5% 的密度偏差
- `WorldGenDoublePlantRTG` 恢复 `isNether()` 判断（下界仍限 254），另加 `y < buildHeight()` 硬上限
- 循环基数 `(int)` 改为 `(int) Math.ceil(...)`，与原版浮点循环语义一致

### 已知限制

- 洞穴只在 0..255
- 结构（村庄 / 矿井 / 要塞 / 神殿）只在 0..255
- JourneyMap 高度未适配
- 与 Alfheim 硬冲突（CaveBiomesAPI 写死拒绝启动）
