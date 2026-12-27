package rtg.world.gen;

import java.lang.reflect.Field;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import net.celestiald.cavebiomes.api.ExtendedChunkAPI;
import net.celestiald.cavebiomes.api.WorldHeightAPI;

import rtg.api.util.Logger;
import rtg.api.world.biome.IRealisticBiome;


/**
 * RTGP-SkyRailway —— 把 RTG 的地形延伸到原版 256 格以上。
 *
 * <h2>三段式</h2>
 * <ol>
 *   <li>{@link #scaledCopy(float[])} 把列高度按比例放大（这一步不碰缓存数组）；</li>
 *   <li>RTG 自己的 {@code generateTerrain} / {@code replaceBiomeBlocks} 用放大后的数组，
 *       于是 0..255 这段立刻变高；</li>
 *   <li>{@link #fillExtended} 在区块建好之后，把 256 以上补出来。</li>
 * </ol>
 *
 * <h2>为什么必须分两步</h2>
 * {@code ChunkPrimer} 是固定的 {@code char[65536]}（16×16×256），
 * RTG 填它的时候写不进 256 以上。所以 256 以上只能等 {@code Chunk} 建好之后，
 * 通过 CaveBiomesAPI 的 {@link ExtendedChunkAPI} 直接写段。
 *
 * <h2>参数</h2>
 * 系统属性（加在 JVM 参数里）：
 * <ul>
 *   <li>{@code -Drtg.highworld.anchor=63} 从哪个高度开始放大</li>
 *   <li>{@code -Drtg.highworld.scale=4.0} 放大倍数（默认把 150 的原始山顶放大到约 390）</li>
 *   <li>{@code -Drtg.highworld.softCap=380} 软上限：超过它之后把增量按 softFactor 压缩</li>
 *   <li>{@code -Drtg.highworld.softFactor=0.2} 软上限之上的压缩系数（1 = 不压缩）</li>
 *   <li>{@code -Drtg.highworld.biomeZoom=1} 群系 GenLayer 额外 zoom 层数（每层线性 ×2；默认 1 → ×2）</li>
 *   <li>{@code -Drtg.highworld.stretch=2.0} 地形横向拉伸：噪声波长 × stretch（山体/河流/湖泊更宽）</li>
 *   <li>{@code -Drtg.highworld.mountainLink=50} 山地群系绵延：只在两座山之间搭桥（两侧 reach 格内都有山才按此概率变山；0=关，100=总是）</li>
 *   <li>{@code -Drtg.highworld.mountainLinkSteps=2} 搭桥迭代步数（每步重掷骰；1..8）</li>
 *   <li>{@code -Drtg.highworld.mountainLinkReach=8} 桥接扫描距离（格，每格 = 4×2^biomeZoom 方块；1..32）</li>
 *   <li>{@code -Drtg.highworld.boostBeachArea=24} 单独放大：沙滩的最终面积倍数（相对原版，含 biomeZoom；默认 24 → 线性 ×4.9；≤1 关闭）</li>
 *   <li>{@code -Drtg.highworld.boostPlainsArea=6} 单独放大：平原的最终面积倍数（相对原版，含 biomeZoom；默认 6 → 线性 ×2.45；≤1 关闭）</li>
 * </ul>
 *
 * <p>放大公式是 {@code anchor + (h - anchor) * scale}。0.5.10 起 scale 默认 4.0：
 * RTG 原始 150 的山顶 → 63 + 87 × 4 ≈ 411 → 经软上限 ≈ 390；174 → 507 → ≈ 405。
 * 若只做线性放大，超过 198 的山会撞 maxY-1（447）被削成平台；所以超过 softCap（默认 380）
 * 的部分再乘 softFactor（默认 0.2）向 447 收：220 → 63 + 157 × 4 = 691 → 380 + 311 × 0.2 ≈ 442，
 * 仍是渐变尖峰（226 以上才会碰 447）。
 */
public final class SkyRailwaySupport {

    /** 原版高度上限。 */
    public static final int VANILLA_MAX_Y = 256;

    private static final float ANCHOR = floatProperty("rtg.highworld.anchor", 63f);
    private static final float SCALE = floatProperty("rtg.highworld.scale", 4.0f);
    /** 软上限：放大值超过它之后，增量按 {@link #SOFT_FACTOR} 压缩，避免撞 447 变成平顶。 */
    private static final float SOFT_CAP = floatProperty("rtg.highworld.softCap", 380f);
    /** 软上限之上的压缩系数；必须在 (0, 1]，越界回落默认值（1 = 不压缩）。 */
    private static final float SOFT_FACTOR = softFactorProperty("rtg.highworld.softFactor", 0.2f);
    /**
     * 群系放大：vanilla 的 GenLayer zoom 链额外多叠几层。
     * 每多一层 = 群系线性 ×2（面积 ×4）；0.6.1 起默认 1 → 线性 ×2、面积 ×4（0.5.17~0.6.0 默认 3 → ×8；0.5.15~0.5.16 默认 5 → ×32）。
     * 0.5.16 起由 {@code BiomeProviderRTG} 直接在 GenLayer 链（genBiomes）外面包 zoom 层——
     * Outlands 的 GenLayer 不调用 getModdedBiomeSize，WorldTypeEvent.BiomeSize 永远不发。
     * 0 = 关闭。夹在 0..8（再大 zoom 链会指数增长）。
     */
    public static final int BIOME_EXTRA_ZOOMS = zoomProperty("rtg.highworld.biomeZoom", 1);
    /**
     * 地形横向拉伸（0.5.9）：RTGWorld 的所有 simplex / cellular 噪声的输入坐标先除以这个值，
     * 山体 / 河流 / 湖泊等噪声特征的波长整体 × stretch（高度振幅与噪声值域不变）。
     * 必须在 1..16；默认 2（山体横向宽 2 倍）；1 = 关闭。
     */
    public static final float TERRAIN_STRETCH = stretchProperty("rtg.highworld.stretch", 2.0f);
    /**
     * 山地群系绵延（0.5.15 引入；0.6.1 改成「只搭桥」）：{@code GenLayerMountainLink} 里，
     * 只有「一条轴的两侧 reach 格内都有山地群系」的格子才按这个百分比被并进山地（窄桥）。
     * 0.6.0 那种「8 邻有山就一圈圈往外爬」会把旁边其他群系吃掉、山体整体变宽 —— 已去掉。
     * 0 = 关闭；100 = 总是并。默认 50。
     */
    public static final int MOUNTAIN_LINK_PERCENT = percentProperty("rtg.highworld.mountainLink", 50);
    /**
     * 搭桥迭代步数（0.6.1）：每一步给候选桥格一次机会（重掷骰）。默认 2；夹在 1..8。
     */
    public static final int MOUNTAIN_LINK_STEPS = stepsProperty("rtg.highworld.mountainLinkSteps", 2);
    /**
     * 桥接扫描距离（0.6.1）：4 条轴（N-S / E-W / 两条对角）上，两侧各看 reach 格有没有山。
     * 单位是 GenLayer 格 = 4 × 2^biomeZoom 格方块（biomeZoom=1 → 8 格）。默认 8；夹在 1..32。
     */
    public static final int MOUNTAIN_LINK_REACH = reachProperty("rtg.highworld.mountainLinkReach", 8);
    /**
     * 单独放大沙滩（0.6.2 分支 feature/beach-plains-boost，0.2 起拆成两个值）：
     * {@code GenLayerBiomeBoost} 只对 沙滩（BiomeDictionary BEACH）做重采样放大，其他群系完全不动。
     * 值 = **最终面积倍数（相对原版，已含 biomeZoom 的 ×2^biomeZoom）**。
     * 默认 24 → 总线性 ×√24 ≈ 4.90；实现里在 biomeZoom 之上乘 √24 / 2^biomeZoom（biomeZoom=1 → ×2.449）。
     * ≤1 = 关闭（夹在 1..1024）。
     */
    public static final float BOOST_BEACH_AREA = boostAreaProperty("rtg.highworld.boostBeachArea", 24.0f);
    /**
     * 单独放大平原（0.6.2 分支 feature/beach-plains-boost，0.2 起拆成两个值）：
     * BiomeDictionary PLAINS 的最终面积倍数（相对原版，已含 biomeZoom）。
     * 默认 6 → 总线性 ×√6 ≈ 2.45；实现里在 biomeZoom 之上乘 √6 / 2^biomeZoom（biomeZoom=1 → ×1.2247）。≤1 = 关闭。
     */
    public static final float BOOST_PLAINS_AREA = boostAreaProperty("rtg.highworld.boostPlainsArea", 6.0f);

    /** 读 float 系统属性：缺失 → 默认值；解析失败/非有限值 → 警告一次并回落默认值（不抛异常）。 */
    private static float floatProperty(final String key, final float fallback) {
        final String raw = System.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            final float v = Float.parseFloat(raw.trim());
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw new NumberFormatException("not finite");
            }
            return v;
        } catch (final NumberFormatException e) {
            rtg.api.util.Logger.warn("[RTGP] bad value for -D{}={} - using default {}.", key, raw, fallback);
            return fallback;
        }
    }

    /** softFactor 必须在 (0, 1]；越界或非法 → 警告并回落默认值。 */
    private static float softFactorProperty(final String key, final float fallback) {
        final float v = floatProperty(key, fallback);
        if (v <= 0f || v > 1f) {
            rtg.api.util.Logger.warn("[RTGP] -D{}={} is outside (0,1] - using default {}.", key, v, fallback);
            return fallback;
        }
        return v;
    }

    /** biomeZoom 夹在 0..8；越界 → 警告并夹取，非法 → 警告并回落默认值。 */
    private static int zoomProperty(final String key, final int fallback) {
        final String raw = System.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            final int v = Integer.parseInt(raw.trim());
            if (v < 0 || v > 8) {
                final int clamped = Math.max(0, Math.min(8, v));
                rtg.api.util.Logger.warn("[RTGP] -D{}={} is outside 0..8 - clamped to {}.", key, v, clamped);
                return clamped;
            }
            return v;
        } catch (final NumberFormatException e) {
            rtg.api.util.Logger.warn("[RTGP] bad value for -D{}={} - using default {}.", key, raw, fallback);
            return fallback;
        }
    }

    /** 百分比属性：夹在 0..100（越界警告并夹取）；非法 → 警告并回落默认值。 */
    private static int percentProperty(final String key, final int fallback) {
        final String raw = System.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            final int v = Integer.parseInt(raw.trim());
            if (v < 0 || v > 100) {
                final int clamped = Math.max(0, Math.min(100, v));
                rtg.api.util.Logger.warn("[RTGP] -D{}={} is outside 0..100 - clamped to {}.", key, v, clamped);
                return clamped;
            }
            return v;
        } catch (final NumberFormatException e) {
            rtg.api.util.Logger.warn("[RTGP] bad value for -D{}={} - using default {}.", key, raw, fallback);
            return fallback;
        }
    }

    /** 扩散步数：夹在 1..8（越界警告并夹取）；非法 → 警告并回落默认值。 */
    private static int stepsProperty(final String key, final int fallback) {
        final String raw = System.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            final int v = Integer.parseInt(raw.trim());
            if (v < 1 || v > 8) {
                final int clamped = Math.max(1, Math.min(8, v));
                rtg.api.util.Logger.warn("[RTGP] -D{}={} is outside 1..8 - clamped to {}.", key, v, clamped);
                return clamped;
            }
            return v;
        } catch (final NumberFormatException e) {
            rtg.api.util.Logger.warn("[RTGP] bad value for -D{}={} - using default {}.", key, raw, fallback);
            return fallback;
        }
    }

    /** 桥接扫描距离：夹在 1..32（越界警告并夹取）；非法 → 警告并回落默认值。 */
    private static int reachProperty(final String key, final int fallback) {
        final String raw = System.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            final int v = Integer.parseInt(raw.trim());
            if (v < 1 || v > 32) {
                final int clamped = Math.max(1, Math.min(32, v));
                rtg.api.util.Logger.warn("[RTGP] -D{}={} is outside 1..32 - clamped to {}.", key, v, clamped);
                return clamped;
            }
            return v;
        } catch (final NumberFormatException e) {
            rtg.api.util.Logger.warn("[RTGP] bad value for -D{}={} - using default {}.", key, raw, fallback);
            return fallback;
        }
    }

    /** boost*Area（最终面积倍数）：≤1 = 关闭（返回 1）；>1024 夹到 1024；非法 → floatProperty 已回落默认值。 */
    private static float boostAreaProperty(final String key, final float fallback) {
        final float v = floatProperty(key, fallback);
        if (v <= 1f) {
            return 1f;
        }
        if (v > 1024f) {
            rtg.api.util.Logger.warn("[RTGP] -D{}={} is above 1024 - clamped to 1024.", key, v);
            return 1024f;
        }
        return v;
    }

    /** stretch 必须在 1..16；越界/非法 → 警告并回落默认值。 */
    private static float stretchProperty(final String key, final float fallback) {
        final float v = floatProperty(key, fallback);
        if (v < 1f || v > 16f) {
            rtg.api.util.Logger.warn("[RTGP] -D{}={} is outside 1..16 - using default {}.", key, v, fallback);
            return fallback;
        }
        return v;
    }

    private SkyRailwaySupport() {
    }

    /**
     * 统一的高度放大公式：{@code anchor + (h - anchor) * scale}，超过 softCap 的部分
     * 再乘 softFactor，最后夹到 maxY-1。所有高度换算（scaledCopy / scaledHeight /
     * scaleY）都走这里，保证三处结果一致。
     */
    private static float scaleValue(final float h) {
        if (h <= ANCHOR) {
            return h;
        }
        float v = ANCHOR + (h - ANCHOR) * SCALE;
        if (v > SOFT_CAP) {
            v = SOFT_CAP + (v - SOFT_CAP) * SOFT_FACTOR;
        }
        final float limit = WorldHeightAPI.getMaxY() - 1;
        if (v > limit) {
            v = limit;
        }
        return v;
    }

    /** 诊断日志：第一次调用记一条，第一次 active 再记一条（避免只看到非扩展世界的记录）。 */
    private static volatile boolean probeLogged;
    private static volatile boolean probeLoggedActive;

    /** 该世界是否启用了扩展高度。 */
    public static boolean isActive(final World world) {
        final boolean active = world != null
            && world.provider != null
            && WorldHeightAPI.usesExtendedHeight(world)
            && WorldHeightAPI.getMaxY() > VANILLA_MAX_Y;
        if (!probeLogged || (active && !probeLoggedActive)) {
            if (active) {
                probeLoggedActive = true;
            }
            probeLogged = true;
            try {
                final String type = world == null ? "null"
                    : String.valueOf(world.getWorldType()) + " (" + world.getWorldType().getClass().getName() + ")";
                rtg.api.util.Logger.info("[RTGP] height probe: worldType=" + type
                    + ", dim=" + (world == null ? -1 : world.provider.getDimension())
                    + ", usesExtended=" + (world != null && world.provider != null
                        && WorldHeightAPI.usesExtendedHeight(world))
                    + ", maxY=" + WorldHeightAPI.getMaxY()
                    + ", active=" + active);
                if (active) {
                    configWarnings();
                }
            } catch (final Exception | LinkageError ignored) {
            }
        }
        return active;
    }

    /** 配置自检（只在第一次 active 时打一次，由 isActive 调用，外层已 try/catch）。 */
    private static void configWarnings() {
        final int maxY = WorldHeightAPI.getMaxY();
        if (maxY <= 320) {
            rtg.api.util.Logger.warn("[RTGP] max_world_y={} (<=320): terrain above {} is clamped flat. "
                + "Set I:max_world_y=448 in config/cavebiomesapi.cfg for the intended height range.", maxY, maxY - 1);
        }
        if (SOFT_CAP > maxY - 1) {
            rtg.api.util.Logger.warn("[RTGP] softCap={} is above maxY-1={}: heights above {} all clamp to {} (flat plateaus).",
                SOFT_CAP, maxY - 1, maxY - 1, maxY - 1);
        }
        if (BIOME_EXTRA_ZOOMS > 0) {
            rtg.api.util.Logger.warn("[RTGP] biomeZoom=+{} active: extra GenLayerZoom layers wrapped around genBiomes "
                + "(linear x{}, area x{}). New chunks get the enlarged biome layout; "
                + "use -Drtg.highworld.biomeZoom=0 to keep the vanilla layout.",
                BIOME_EXTRA_ZOOMS, 1 << BIOME_EXTRA_ZOOMS, 1 << (2 * BIOME_EXTRA_ZOOMS));
        }
    }

    /**
     * 装饰的随机采样范围。
     *
     * <p>那些用 {@code rand.nextInt(maxY)} 取随机 Y 的装饰
     * （草、花、蘑菇、南瓜、芦苇、仙人掌……）原本只覆盖 0..255，
     * 有了扩展高度之后高海拔那一大段完全采样不到，山顶就秃了。
     *
     * <p>这里返回世界高度，配合 {@link #decoLoops} 按比例补回循环次数，
     * 保证单位体积的生成密度不变。
     */
    public static int decoSampleRange(final int originalMaxY) {

        final int max = WorldHeightAPI.getMaxY();
        return max > VANILLA_MAX_Y ? scaleY(originalMaxY) : originalMaxY;
    }

    /**
     * 把「原版世界坐标里的 Y 阈值」换算到扩展世界。
     *
     * <p>和地形放大用同一个公式 {@code anchor + (y - anchor) * scale}，
     * 再夹到世界高度以内。低于 anchor 的值原样返回。
     *
     * <p>装饰的 {@code maxY} 写的是原版尺度下的高度上限（255 = 不设限，90 = 只长到 90），
     * 直接拿去和放大后的世界坐标比较会全部失效，必须先经过这里。
     */
    public static int scaleY(final int y) {

        final int max = WorldHeightAPI.getMaxY();
        if (max <= VANILLA_MAX_Y) {
            return y; // 原版高度，不需要换算
        }
        if (y <= ANCHOR) {
            return y;
        }
        return Math.max(0, Math.round(scaleValue(y)));
    }

    /**
     * {@link #scaleY(int)} 的逆变换：把扩展世界里的 Y 换回 RTG 原始「256 世界」的高度。
     * 世界没启用扩展高度时原样返回。
     */
    public static float unscaleY(final float y) {
        final int max = WorldHeightAPI.getMaxY();
        if (max <= VANILLA_MAX_Y) {
            return y;
        }
        if (y <= ANCHOR) {
            return y;
        }
        if (y <= SOFT_CAP || SOFT_FACTOR <= 0f) {
            return ANCHOR + (y - ANCHOR) / SCALE;
        }
        // 软上限之上：先抵消 softFactor 的压缩，再按 SCALE 反推原始高度。
        return ANCHOR + (SOFT_CAP + (y - SOFT_CAP) / SOFT_FACTOR - ANCHOR) / SCALE;
    }

    /**
     * 采样范围扩大后按比例补回循环次数（从 0 开始、用 {@code rand.nextInt(maxY)} 半开区间的情况）。
     *
     * <p>命中概率 ∝ loops / range。range 从 255 变成 448 时，
     * loops 也要乘 448/255，否则低海拔的密度会跟着掉。
     *
     * <p><b>注意</b>：{@code nextInt(max)} 的取值是 {@code 0..max-1}，共 {@code max} 个，
     * 所以比例用 {@code scaleY(max) / max}，<b>不要</b> +1 —— +1 是闭区间
     * {@code getRangedRandom} 的算法（见三参数版）。
     */
    public static int decoLoops(final int loops, final int originalMaxY) {
        final int max = WorldHeightAPI.getMaxY();
        if (max <= VANILLA_MAX_Y || loops <= 0) {
            return loops;
        }
        final int oldRange = originalMaxY;
        final int newRange = scaleY(originalMaxY);
        if (oldRange <= 0 || newRange <= 0) {
            return loops;
        }
        return Math.max(1, Math.round(loops * (newRange / (float) oldRange)));
    }

    /**
     * 同上，但把采样下界一并算进去。
     *
     * <p>用 {@code getRangedRandom(rand, minY, maxY)} 取样时，实际范围长度是
     * {@code maxY - minY}，比例必须按这个长度算，否则密度会有偏差
     * （{@code DecoBoulder} 这类 minY=60 的装饰约有 0.5% 误差）。
     */
    public static int decoLoops(final int loops, final int originalMinY, final int originalMaxY) {
        final int max = WorldHeightAPI.getMaxY();
        if (max <= VANILLA_MAX_Y || loops <= 0) {
            return loops;
        }
        final int oldMin = Math.max(0, originalMinY);
        // getRangedRandom 是闭区间 min + nextInt(max-min+1)，范围长度要 +1。
        final int oldRange = originalMaxY - oldMin + 1;
        // 采样下界没有缩放（调用方用的是 minY 原值），所以新范围也从未缩放的下界算起；
        // 再用 scaleY(oldMin) 会把范围算小，minY 高的装饰密度偏低。
        final int newRange = scaleY(originalMaxY) - oldMin + 1;
        if (oldRange <= 0 || newRange <= 0) {
            return loops;
        }
        return Math.max(1, Math.round(loops * (newRange / (float) oldRange)));
    }

    /** 生成器可用的最高 Y（原版是 255，这里跟着世界高度走）。 */
    public static int buildHeight() {
        final int max = WorldHeightAPI.getMaxY();
        return max > VANILLA_MAX_Y ? max : VANILLA_MAX_Y;
    }

    /**
     * 装饰（树、倒木、仙人掌等）的 Y 上限。
     *
     * <p>这些装饰的判断是 {@code y <= maxY}，其中 {@code y} 来自
     * {@code world.getHeight(pos).getY()}，也就是该列真实地表高度 ——
     * 所以抬高这个上限<b>不会</b>稀释密度，只是放行高处的生成。
     *
     * <p>注意：用 {@code rand.nextInt(maxY)} 取随机 Y 的装饰
     * （草、花、蘑菇……）<b>不要</b>用这个方法，那会按比例稀释密度。
     * 它们走 {@link #decoSampleRange} + {@link #decoLoops} 这一对。
     *
     * <p>还有一类装饰的 {@code maxY} 根本表示别的含义，例如
     * {@code DecoSponge} 的 {@code maxY=45} 是「水底往下多少格」，
     * 与世界高度无关，<b>必须保持原值</b>，两个方法都不能用。
     */
    public static int decoMaxY() {
        final int max = WorldHeightAPI.getMaxY();
        return max > VANILLA_MAX_Y ? max - 1 : 255;
    }

    /**
     * 返回放大后的高度副本。<b>不修改传入数组</b> ——
     * {@code ChunkLandscape} 会被 RTG 缓存，就地改会随着缓存命中被重复放大。
     */
    public static float[] scaledCopy(final float[] noise) {
        final float[] out = new float[noise.length];
        for (int i = 0; i < noise.length; i++) {
            out[i] = scaleValue(noise[i]);
        }
        return out;
    }

    /**
     * 单个高度值的放大版本，公式与 {@link #scaledCopy} 完全一致（含上限 clamp）。
     *
     * <p>给需要保留浮点精度的调用方用：先 {@code (int)} 再 {@link #scaleY} 会多一次取整，
     * 与 {@code fillExtended} 里 {@code (int) scaledCopy} 的结果可能差一格。
     */
    public static float scaledHeight(final float raw) {

        final int max = WorldHeightAPI.getMaxY();
        if (max <= VANILLA_MAX_Y) {
            return raw;
        }
        return scaleValue(raw);
    }

    /**
     * 把 256 以上补出来。
     *
     * @param chunk    已建好的区块
     * @param noise    放大后的列高度（16×16，索引 {@code x * 16 + z}）
     * @param biomes   每列的现实主义群系
     * @param skyLight 该维度是否有天光
     * @param seed     世界种子，用于扩展段洞穴的噪声
     *
     * <p>调用方必须在返回后调用一次 {@code chunk.generateSkylightMap()}。
     */
    public static void fillExtended(final Chunk chunk, final float[] noise,
                                    final IRealisticBiome[] biomes, final boolean skyLight,
                                    final long seed, final String logger, final float snowTemp) {
        final int maxY = WorldHeightAPI.getMaxY();

        if (!growSections(chunk, logger)) {
            return;
        }

        final IBlockState stone = Blocks.STONE.getDefaultState();

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int h = (int) noise[x * 16 + z];
                if (h < VANILLA_MAX_Y) {
                    continue;
                }
                if (h >= maxY) {
                    h = maxY - 1;
                }

                // 上层材质：优先用 0..255 那一段由 RTG surface 画好的表层（255 / 254 格）——
                // 它已经考虑了 surface blend 抖动和 BiomeConfig 的自定义 top/filler。
                // 没画出来（air 等）才回落到 RTG surface 的 getTopBlock()，最后才用原版群系方块。
                IBlockState top = chunk.getBlockState(x, VANILLA_MAX_Y - 1, z);
                IBlockState filler = chunk.getBlockState(x, VANILLA_MAX_Y - 2, z);
                boolean snowy = false;
                final IRealisticBiome realistic = biomes[x * 16 + z];
                final Biome biome = realistic != null ? realistic.baseBiome() : null;

                if (top == null || top.getBlock() == Blocks.AIR || !top.isNormalCube()) {
                    top = (realistic != null && realistic.surface() != null && realistic.surface().getTopBlock() != null)
                        ? realistic.surface().getTopBlock()
                        : (biome != null && biome.topBlock != null ? biome.topBlock : stone);
                }
                if (filler == null || filler.getBlock() == Blocks.AIR || !filler.isNormalCube()) {
                    filler = (realistic != null && realistic.surface() != null && realistic.surface().getFillerBlock() != null)
                        ? realistic.surface().getFillerBlock()
                        : (biome != null && biome.fillerBlock != null ? biome.fillerBlock : stone);
                }
                if (biome != null) {
                    // 高海拔那一段没有经过原版的 calcSnowHeight（它只写 ChunkPrimer），
                    // 这里按群系温度补雪层。
                    snowy = biome.getTemperature(new BlockPos(chunk.x * 16 + x, h, chunk.z * 16 + z)) < snowTemp;
                }

                try {
                    // 256 .. h-4 全部填石头
                    for (int y = VANILLA_MAX_Y; y <= h - 4; y++) {
                        ExtendedChunkAPI.setBlockState(chunk, x, y, z, stone, skyLight);
                    }

                    // h-3 .. h-1 是填充层（h 刚过 256 时会落到 253~255，一起补上）
                    for (int y = Math.max(0, h - 3); y < h; y++) {
                        ExtendedChunkAPI.setBlockState(chunk, x, y, z, filler, skyLight);
                    }

                    // 255 那格原来是 RTG 画的表层（因为噪声被放大后它以为这里是山顶），
                    // 现在它变成了山体内部，换成石头。
                    // 但只在它确实不属于填充层时才写：h = 256~258 时 255 落在 h-3..h-1 里，
                    // 应该由 filler 覆盖（否则表层正下方会冒出石头层 / filler 夹心）。
                    if (h - 3 > VANILLA_MAX_Y - 1) {
                        ExtendedChunkAPI.setBlockState(chunk, x, VANILLA_MAX_Y - 1, z, stone, skyLight);
                    }

                    // h 是表层
                    ExtendedChunkAPI.setBlockState(chunk, x, h, z, top, skyLight);

                    // 寒冷群系补雪层
                    if (snowy && h + 1 < maxY) {
                        ExtendedChunkAPI.setBlockState(chunk, x, h + 1, z,
                            Blocks.SNOW_LAYER.getDefaultState(), skyLight);
                    }
                } catch (final Exception | LinkageError t) {
                    // 单列出错不该拖垮整个区块
                    if (logger != null) {
                        Logger.error("[" + logger + "] 扩展高度写入失败 @ " + x + "," + z + ": " + t);
                    }
                }
            }
        }

        // 扩展段的洞穴：RTG 自己的洞穴只能雕 ChunkPrimer（0..255），这一段要另起一套。
        // 必须在 generateSkylightMap 之前挖，否则天光/高度图算的是没挖的空心山体。
        SkyRailwayCaves.carve(chunk, noise, seed, skyLight, logger);

        // 注意：这里不调 generateSkylightMap()。
        // 调用方必须在 fillExtended 之后调用一次，否则在扩展高度下会白跑两遍天光计算
        // （每遍 28 段，成本翻倍）。
    }

    /**
     * 把 {@code storageArrays} 扩到 CaveBiomesAPI 要求的段数。
     *
     * <p>原版 {@code Chunk(World, ChunkPrimer, int, int)} 构造器只会建 16 段，
     * 而 CaveBiomesAPI 的扩容注入挂在 {@code Chunk(World, int, int)} 上，
     * RTG 走的是 primer 那条路，所以这里要自己补。
     *
     * <p>CaveBiomesAPI 的 {@code MixinChunk} 用 {@code @Shadow @Final @Mutable}
     * 声明了该字段，也就是运行时已经去掉了 final，反射赋值是安全的。
     */
    private static boolean growSections(final Chunk chunk, final String logger) {
        final int wanted = WorldHeightAPI.getSectionCount();
        final ExtendedBlockStorage[] current = chunk.getBlockStorageArray();
        if (current.length == wanted) {
            return true;
        }

        final ExtendedBlockStorage[] grown = new ExtendedBlockStorage[wanted];
        // 原版 16 段要落到 [0..15] - minSection 的位置
        final int offset = -WorldHeightAPI.getMinSection();
        final int copy = Math.min(current.length, Math.max(0, wanted - offset));
        if (offset >= 0 && copy > 0) {
            System.arraycopy(current, 0, grown, offset, copy);
        }

        try {
            final Field field = storageArrayField(chunk.getClass());
            if (field == null) {
                if (logger != null) {
                    Logger.error("[" + logger + "] 找不到 storageArrays 字段，跳过高度扩展");
                }
                return false;
            }
            field.setAccessible(true);
            field.set(chunk, grown);
            return true;
        } catch (final Exception | LinkageError t) {
            if (logger != null) {
                Logger.error("[" + logger + "] storageArrays 扩容失败: " + t);
            }
            return false;
        }
    }


    private static volatile boolean storageFieldLookedUp;
    private static Field storageArrayField;

    /** 字段只按类型找一次，之后复用。 */
    private static Field storageArrayField(final Class<?> type) {
        if (!storageFieldLookedUp) {
            storageArrayField = findStorageArrayField(type);
            storageFieldLookedUp = true;
        }
        return storageArrayField;
    }

    /** 按类型找字段，不依赖混淆名。 */
    private static Field findStorageArrayField(Class<?> type) {
        while (type != null && type != Object.class) {
            for (final Field field : type.getDeclaredFields()) {
                if (field.getType() == ExtendedBlockStorage[].class) {
                    return field;
                }
            }
            type = type.getSuperclass();
        }
        return null;
    }
}
