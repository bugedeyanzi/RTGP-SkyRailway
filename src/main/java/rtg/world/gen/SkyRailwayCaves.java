package rtg.world.gen;

import net.minecraft.init.Blocks;
import net.minecraft.world.chunk.Chunk;

import net.celestiald.cavebiomes.api.ExtendedChunkAPI;
import net.celestiald.cavebiomes.api.WorldHeightAPI;

import rtg.api.util.Logger;
import rtg.api.util.noise.OpenSimplexNoise;
import rtg.api.util.noise.SimplexNoise;


/**
 * 扩展段（256 以上）的洞穴雕刻。
 *
 * <h2>为什么不能直接复用 RTG 的洞穴</h2>
 * {@code MapGenCavesRTG} 继承自 {@code MapGenCaves}，真正干活的 {@code addTunnel} /
 * {@code addRoom} 全部都把方块写进 {@code ChunkPrimer}。而 primer 是固定的
 * {@code char[65536]}（16×16×256），256 以上根本写不进去。所以扩展段只能另起一套，
 * 在 {@code Chunk} 建好之后直接写段。
 *
 * <h2>怎么做的</h2>
 * 用的是「两个互相独立的三维噪声零值面相交」这个经典做法：
 *
 * <pre>
 * |noiseA(x,y,z)| &lt; T 且 |noiseB(x,y,z)| &lt; T  →  挖空
 * </pre>
 *
 * 单个噪声的等值面是一张起伏的曲面，两张独立曲面相交得到的就是一条蜿蜒的管状通道，
 * 形状和原版洞穴相近。T 控制洞的粗细，采样频率控制弯曲程度。
 *
 * <h2>性能</h2>
 * 噪声先在 2 格间隔的粗网格上算一遍（每区块约 5000 个采样点 × 2 个噪声），
 * 再对每个方块做三线性插值。直接逐方块算要 60 倍以上的开销。
 *
 * <h2>关于 {@code caveWidth} 的取值</h2>
 * 这个阈值直接决定挖空比例。OpenSimplex 的三维噪声标准差约 0.3~0.4，两条独立场同时落在
 * {@code |n| < T} 的概率约等于 {@code P(|n| < T)²}：
 *
 * <pre>
 * T = 0.07  →  单场约 0.16，交集约 2.6%   （当前默认，接近原版洞穴的占比）
 * T = 0.15  →  单场约 0.33，交集约 11%    （会把山体挖成蜂窝，不要用）
 * </pre>
 *
 * <p>这个数值是按分布推算的，<b>没有实机校准</b>。如果进游戏发现洞太密就把 T 调小、
 * 太稀就调大，两档之间大概差 0.02 就能看出明显区别。
 *
 * <h2>参数</h2>
 * 系统属性（JVM 参数）：
 * <ul>
 *   <li>{@code -Drtg.highworld.caveWidth=0.07} 洞的粗细，越大洞越粗，0 关闭</li>
 *   <li>{@code -Drtg.highworld.caveScaleXZ=0.05} 水平方向弯曲程度</li>
 *   <li>{@code -Drtg.highworld.caveScaleY=0.10} 垂直方向弯曲程度</li>
 * </ul>
 */
public final class SkyRailwayCaves {

    /** 洞的半径阈值。越大洞越粗；≤ 0 直接关闭。 */
    private static final double WIDTH =
        Double.parseDouble(System.getProperty("rtg.highworld.caveWidth", "0.07"));

    private static final double SCALE_XZ =
        Double.parseDouble(System.getProperty("rtg.highworld.caveScaleXZ", "0.05"));

    private static final double SCALE_Y =
        Double.parseDouble(System.getProperty("rtg.highworld.caveScaleY", "0.10"));

    /** 粗网格间隔（格）。2 在精度和开销之间比较平衡。 */
    private static final int STEP = 2;

    /** 洞穴顶部与地表之间保留的完整层数，避免把地表挖穿导致悬空。 */
    private static final int SURFACE_GUARD = 5;

    /**
     * 洞穴向下延伸到这一层（必须是 {@link #STEP} 的整数倍）。
     *
     * <p>原来直接取 {@code VANILLA_MAX_Y}（256），也就是只挖扩展段。
     * 降到 200 之后，200..255 这一段会和 0..255 那边的洞穴生成器
     * （BetterCaves / RTG 自带的 MapGenCavesRTG）重叠：两边恰好挖到同一片空腔时
     * 会自然连通，接缝不再是一整层石头天花板。
     *
     * <p>注意这不会改变 256 以上的洞形——噪声是按世界 Y 采样的
     * （{@code wy = (yLo + iy * STEP) * SCALE_Y}），yLo 只决定从哪里开始算。
     */
    private static final int CAVE_FLOOR_Y = 200;

    private SkyRailwayCaves() {
    }

    /**
     * 在扩展段雕刻洞穴。
     *
     * @param chunk    已填好石头的区块
     * @param noise    放大后的列高度（16×16，索引 {@code x * 16 + z}）
     * @param seed     世界种子
     * @param skyLight 该维度是否有天光
     * @param logger   日志前缀，可为 null
     */
    public static void carve(final Chunk chunk, final float[] noise, final long seed,
                             final boolean skyLight, final String logger) {

        if (WIDTH <= 0.0D) {
            return;
        }

        final int maxY = WorldHeightAPI.getMaxY();
        if (maxY <= SkyRailwaySupport.VANILLA_MAX_Y) {
            return;
        }

        // 本区块最高的地形，决定洞穴要算到多高
        int tallest = 0;
        for (int i = 0; i < 256; i++) {
            int h = (int) noise[i];
            if (h >= maxY) {
                h = maxY - 1;
            }
            if (h > tallest) {
                tallest = h;
            }
        }

        final int yLo = CAVE_FLOOR_Y;
        final int yHi = Math.min(tallest - SURFACE_GUARD, maxY - 1);
        if (yHi <= yLo + STEP) {
            return;
        }

        final int nx = 16 / STEP + 1;
        final int nz = nx;
        // 用向上取整，保证网格顶 >= yHi。用普通除法时若 (yHi - yLo) 不是 STEP 的整数倍，
        // 最后一个 y 会落到网格外，三线性插值会变成外推，洞形会失真。
        final int ny = (yHi - yLo + STEP - 1) / STEP + 1;

        final double[] fieldA = new double[nx * nz * ny];
        final double[] fieldB = new double[nx * nz * ny];

        final SimplexNoise noiseA = new OpenSimplexNoise(seed + 0x9E3779B97F4A7C15L);
        final SimplexNoise noiseB = new OpenSimplexNoise(seed + 0x7F4A7C1511B0F3A5L);

        final double originX = chunk.x * 16.0D;
        final double originZ = chunk.z * 16.0D;

        for (int ix = 0; ix < nx; ix++) {
            final double wx = (originX + ix * STEP) * SCALE_XZ;
            for (int iz = 0; iz < nz; iz++) {
                final double wz = (originZ + iz * STEP) * SCALE_XZ;
                final int base = (ix * nz + iz) * ny;
                for (int iy = 0; iy < ny; iy++) {
                    final double wy = (yLo + iy * STEP) * SCALE_Y;
                    fieldA[base + iy] = noiseA.noise3d(wx, wy, wz);
                    fieldB[base + iy] = noiseB.noise3d(wx, wy, wz);
                }
            }
        }

        try {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {

                    // 必须和 fillExtended 用同一个钳制后的高度，否则放大倍数调高时
                    // columnTop 会超过 maxY，columnMax 落到 maxY-1，正好把 fillExtended
                    // 放在 maxY-1 的表层方块挖掉，山顶出现破洞。
                    int columnTop = (int) noise[x * 16 + z];
                    if (columnTop >= maxY) {
                        columnTop = maxY - 1;
                    }
                    final int columnMax = Math.min(columnTop - SURFACE_GUARD, maxY - 1);

                    for (int y = yLo; y <= columnMax; y++) {

                        final double a = sample(fieldA, nx, nz, ny, x, z, y, yLo);
                        final double b = sample(fieldB, nx, nz, ny, x, z, y, yLo);

                        if (Math.abs(a) < WIDTH && Math.abs(b) < WIDTH) {
                            ExtendedChunkAPI.setBlockState(chunk, x, y, z,
                                Blocks.AIR.getDefaultState(), skyLight);
                        }
                    }
                }
            }
        } catch (final Exception | LinkageError t) {
            if (logger != null) {
                Logger.error("[" + logger + "] 扩展段洞穴雕刻失败: " + t);
            }
        }
    }

    /**
     * 粗网格上的三线性插值。
     *
     * @param field 展平后的网格，索引 {@code (ix * nz + iz) * ny + iy}
     */
    private static double sample(final double[] field, final int nx, final int nz, final int ny,
                                 final int x, final int z, final int y, final int yLo) {

        final double gx = x / (double) STEP;
        final double gz = z / (double) STEP;
        final double gy = (y - yLo) / (double) STEP;

        int ix0 = (int) gx;
        int iz0 = (int) gz;
        int iy0 = (int) gy;

        if (ix0 > nx - 2) { ix0 = nx - 2; }
        if (iz0 > nz - 2) { iz0 = nz - 2; }
        if (iy0 > ny - 2) { iy0 = ny - 2; }
        if (ix0 < 0) { ix0 = 0; }
        if (iz0 < 0) { iz0 = 0; }
        if (iy0 < 0) { iy0 = 0; }

        final double tx = gx - ix0;
        final double tz = gz - iz0;
        final double ty = gy - iy0;

        final int ix1 = Math.min(ix0 + 1, nx - 1);
        final int iz1 = Math.min(iz0 + 1, nz - 1);
        final int iy1 = Math.min(iy0 + 1, ny - 1);

        final double c000 = field[(ix0 * nz + iz0) * ny + iy0];
        final double c001 = field[(ix0 * nz + iz0) * ny + iy1];
        final double c010 = field[(ix0 * nz + iz1) * ny + iy0];
        final double c011 = field[(ix0 * nz + iz1) * ny + iy1];
        final double c100 = field[(ix1 * nz + iz0) * ny + iy0];
        final double c101 = field[(ix1 * nz + iz0) * ny + iy1];
        final double c110 = field[(ix1 * nz + iz1) * ny + iy0];
        final double c111 = field[(ix1 * nz + iz1) * ny + iy1];

        final double c00 = c000 + (c001 - c000) * ty;
        final double c01 = c010 + (c011 - c010) * ty;
        final double c10 = c100 + (c101 - c100) * ty;
        final double c11 = c110 + (c111 - c110) * ty;

        final double c0 = c00 + (c01 - c00) * tz;
        final double c1 = c10 + (c11 - c10) * tz;

        return c0 + (c1 - c0) * tx;
    }
}
