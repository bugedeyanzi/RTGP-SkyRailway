package rtg.world.biome.realistic.china;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkPrimer;

import rtg.api.config.BiomeConfig;
import rtg.api.util.noise.SimplexNoise;
import rtg.api.world.RTGWorld;
import rtg.api.world.biome.RealisticBiomeBase;
import rtg.api.world.surface.SurfaceBase;
import rtg.api.world.terrain.TerrainBase;
import rtg.init.ChinaBiomeInit;


/**
 * 中国地理 T01「横断山脉」（feature/china-terrain 分支 0.6.5-china-terrain-0.2）。
 *
 * <p>特征：南北向的平行岭谷 —— 一条条高耸的山脊夹着深谷（高差大、脊线尖）。
 * 地形做法：ridged 噪声（{@code 1 - |simplex|}）沿 v 轴（z）拉长、u 轴（x）做高频 →
 * 一条条南北走向的山脊；山脊处 raw ~165（经 SkyRailwaySupport 的 scale=4 放大到 400+ 格），
 * 谷底 raw ~68。
 */
public class RealisticBiomeChinaHengduan extends RealisticBiomeBase {

    public RealisticBiomeChinaHengduan() {
        super(ChinaBiomeInit.HENGDUAN, BeachType.STONE);
    }

    @Override
    public void initConfig() {
        this.getConfig().ALLOW_RIVERS.set(false);
        this.getConfig().ALLOW_SCENIC_LAKES.set(false);
        this.getConfig().addProperty(this.getConfig().SURFACE_MIX_BLOCK).set("");
        this.getConfig().addProperty(this.getConfig().SURFACE_MIX_FILLER_BLOCK).set("");
    }

    @Override
    public TerrainBase initTerrain() {
        return new TerrainChinaHengduan();
    }

    @Override
    public SurfaceBase initSurface() {
        return new SurfaceChinaHengduan(getConfig(), ChinaBiomeInit.HENGDUAN.topBlock, ChinaBiomeInit.HENGDUAN.fillerBlock);
    }

    @Override
    public void initDecos() {
        // T01 第一版：暂不加 RTG 自己的装饰（先看地形效果）。
    }

    /**
     * T01 横断地形：南北走向的平行岭谷（ridged 噪声）。
     */
    public static class TerrainChinaHengduan extends TerrainBase {

        /** 两条山脊的间距（横跨山岭方向，格） */
        private static final float RIDGE_SPAN = 420f;
        /** 沿山岭走向的拉伸（格）—— 越大山脊越「长」 */
        private static final float ALONG_SPAN = 2600f;
        /** 走向摆动幅度（格） */
        private static final float SWAY = 160f;

        public TerrainChinaHengduan() {
        }

        @Override
        public float generateNoise(RTGWorld rtgWorld, int x, int y, float border, float river) {

            final SimplexNoise sn = rtgWorld.simplexInstance(0);

            // 岭谷走向轻微摆动（低频噪声）
            final float sway = sn.noise2f(x / 1400f, y / 1400f) * SWAY;
            final float u = (x + sway) / RIDGE_SPAN;
            final float v = y / ALONG_SPAN;

            // ridged 噪声：脊线处 = 1，谷地 = 0
            float ridge = 1f - Math.abs(sn.noise2f(u, v));
            ridge = ridge * ridge * ridge; // 更尖的脊

            // 谷底 ~68 → 山脊 ~165（raw；再经 SkyRailwaySupport 的 scale=4 放大到 400+ 格）
            float h = 68f + ridge * 97f;

            // 中频 / 高频细节
            h += blendedHillHeight(rtgWorld.simplexInstance(1).noise2f(x / 90f, y / 90f), 0.2f) * 6f;
            h += blendedHillHeight(rtgWorld.simplexInstance(2).noise2f(x / 37f, y / 37f), 0.2f) * 3f;

            return riverized(h, river);
        }
    }

    /**
     * T01 表面：草地；陡崖（calcCliff > 1.4）露岩石；k >= 150 以上盖雪（雪线）。
     */
    public static class SurfaceChinaHengduan extends SurfaceBase {

        public SurfaceChinaHengduan(BiomeConfig config, IBlockState top, IBlockState filler) {
            super(config, top, filler);
        }

        @Override
        public void paintTerrain(ChunkPrimer primer, int i, int j, int x, int z, int depth, RTGWorld rtgWorld, float[] noise, float river, Biome[] base) {

            final Random rand = rtgWorld.rand();
            final float c = TerrainBase.calcCliff(x, z, noise, river);
            final boolean cliff = c > 1.4f;

            for (int k = 255; k > -1; k--) {
                final Block b = primer.getBlockState(x, k, z).getBlock();
                if (b == Blocks.AIR) {
                    depth = -1;
                } else if (b == Blocks.STONE) {
                    depth++;

                    if (cliff) {
                        if (depth > -1 && depth < 2) {
                            primer.setBlockState(x, k, z, rand.nextInt(3) == 0 ? hcCobble() : hcStone());
                        } else if (depth < 10) {
                            primer.setBlockState(x, k, z, hcStone());
                        }
                    } else {
                        if (depth == 0 && k > 61) {
                            if (k >= 150) {
                                primer.setBlockState(x, k, z, Blocks.SNOW.getDefaultState()); // 雪线以上
                            } else {
                                primer.setBlockState(x, k, z, topBlock);
                            }
                        } else if (depth < 4) {
                            primer.setBlockState(x, k, z, fillerBlock);
                        }
                    }
                }
            }
        }
    }
}
