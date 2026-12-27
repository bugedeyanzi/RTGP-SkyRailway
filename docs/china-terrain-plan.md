# 中国地理 · 更新计划（feature/china-terrain 分支）

本分支（`feature/china-terrain`，基于 0.6.4）把**中国地貌原型**做成 RTGP-SkyRailway 的**新群系**
（不改原版群系）。

> 新群系只在 **REID（Roughly Enough IDs，modid `jeid`）** 加载时注册 —— REID 把 Forge 的群系 id 上限
> 从 255 放开、Chunk 群系存 int[]；没装 REID 时直接跳过（日志：
> `[RTGP] china terrain: REID (jeid) not loaded - new biome registration skipped.`）。

## 版本进度

| 版本 | 内容 | 状态 |
|---|---|---|
| 0.6.5-china-terrain-0.1 | 为 >255 群系 id 铺路：`RTGAPI.highestBiomeID()` 差一修复 + `mesaPlateauBiome` 动态大小 | 已推分支 |
| 0.6.5-china-terrain-0.2 | **T01 横断山脉**（`rtg:hengduan_mountains`） | 已推分支，未实机 |
| 后续 | T02 ~ T16（见下表，按需挑） | 待做 |

## 编号表（T01–T16）

| 编号 | 地貌 | 代表地区 | 特征 | 游戏里怎么做 |
|---|---|---|---|---|
| **T01** | 横断岭谷 | 川西、滇西北 | 相对高差 2000~3000+，山脊尖、V 形深谷、南北平行、雪峰 | **ridged 噪声** + 方向场做「平行」+ 大振幅 |
| T02 | 川中丘陵 | 四川盆地中部 | 馒头山、相对高差 50~200、坡缓顶圆/顶平、密而连片 | 低振幅中频圆丘 + 偶尔方山台地 |
| T03 | 川东平行岭谷 | 重庆—川东 | 一山一槽、窄条状平行岭 + 宽谷 | 定向一维 ridged 波 |
| T04 | 云贵喀斯特 | 桂林、石林、贵州 | 峰林峰丛、洼地、天坑、溶洞 | Worley/Voronoi：F1 → 峰、空处 → 洼 |
| T05 | 黄土高原 | 陕甘宁 | 塬梁峁、台面被深沟切碎 | 高台面 + 反向 ridge 冲沟 + 陡坎 |
| T06 | 青藏高原 | 藏北、珠峰 | 大面积 4000+ 高原面 + 雪峰 | 大 base + 低频缓噪声 + 少量尖峰 |
| T07 | 西北沙丘 | 塔克拉玛干 | 沙垄、新月丘 | 定向 sin 波 + 噪声 |
| T08 | 雅丹 | 敦煌 | 垄槽相间、走向一致 | 定向拉长 ridge |
| T09 | 丹霞 | 张掖、丹霞山 | 红色陡壁方山、石柱 | 台地平滑切平 + 陡坎（smoothstep） |
| T10 | 张家界峰林 | 张家界 | 石英砂岩细柱、近乎垂直 | Worley 细柱 + 陡直峰壁 |
| T11 | 东部平原 | 长江中下游、华北 | 低平、河网、残丘 | 低 base + 低起伏 |
| T12 | 河流峡谷 | 长江三峡、虎跳峡 | 河流深切、两壁陡立 | 现有 terrainCanyon 强化 + river 切谷 |
| T13 | 冰川雪峰 | 珠峰、各雪山 | 雪线以上冰雪带 | 高度雪线 + 峰顶 |
| T14 | 火山 | 五大连池、长白山 | 锥形山 + 火山口湖 | 径向锥 + 顶坑 |
| T15 | 盆地 | 四川盆地、塔里木 | 四周高、中间低平 | 大尺度低频负噪声 |
| T16 | 海岸地貌 | 东南沿海 | 岬角、海湾、沙滩、岩岸 | 已有 beach 逻辑 + 岩岸 |

## 新群系的注册流程（0.6.5-china-terrain-0.2 起）

1. `rtg/world/biome/BiomeChinaXxx extends Biome`：`BiomeProperties`（温度/降雨/高度）+ `setRegistryName("rtg", "...")`
2. `rtg/init/ChinaBiomeInit.preInit()`（RTG.initPre 里调）：
   - `ForgeRegistries.BIOMES.register(biome)`
   - `BiomeManager.addBiome(BiomeManager.BiomeType.COOL, new BiomeEntry(biome, weight))` → 进 GenLayerBiome 抽签池
   - `BiomeDictionary.addTypes(biome, MOUNTAIN/HILLS/COLD …)` → BiomeAnalyzer 的 flag 系统
3. `rtg/world/biome/realistic/china/RealisticBiomeChinaXxx extends RealisticBiomeBase`：
   `initConfig` / `initTerrain`（T 号的地形）/ `initSurface` / `initDecos`
4. `ChinaBiomeInit.init()`（RTG.initPost 里调，`BiomeInit.init()` 之后）：`RTGAPI.addRTGBiomes(...)`
5. `rtg/compat/ModCompat.Mods` 枚举里已有 `rtg`（`getConfigFile()` 要求）

## T01 横断山脉（0.6.5-china-terrain-0.2）实现概要

- 群系：`rtg:hengduan_mountains`（温度 0.15、降雨 0.4），COOL 池 weight 8，BiomeDictionary：MOUNTAIN / HILLS / COLD
- 地形 `TerrainChinaHengduan`：`ridged = 1 - |simplex(x/420, y/2600)|`（三次方更尖）→ 南北向平行山脊；
  `h = 68 + ridge * 97`（raw，经 SkyRailwaySupport 的 scale≈4 放大到 ~400+ 格）；叠加中高频丘陵细节；
  `riverized(h, river)`
- 表面 `SurfaceChinaHengduan`：顶部草方块 / 下面泥土；陡崖露岩石；`k >= 150` 以上盖雪（雪线）
- 装饰：第一版先不加 RTG 装饰

## 待定

- 每个 T 号一个独立群系名（`rtg:t01_...` 还是拼音/意译）
- T01 的群系要不要写在 BiomeManager 的 COOL 池 / 权重多少（现 8）
- 没装 REID 的存档：新群系不注册、不生成（安全）
