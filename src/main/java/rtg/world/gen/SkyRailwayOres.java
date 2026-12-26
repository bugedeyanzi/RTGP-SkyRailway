package rtg.world.gen;

import java.util.Random;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.WorldGenMinable;

import net.celestiald.cavebiomes.api.WorldHeightAPI;

import rtg.api.world.gen.RTGChunkGenSettings;


/**
 * 0.5.12：扩展段（256 .. maxY-1）的矿石补充 —— 只补煤和铁。
 *
 * <p>原版 {@code BiomeDecorator.generateOres} 的 y 范围写死（煤 0..128、铁 0..64、钻石 0..16 ……），
 * 高度放大之后 256 以上的山体是纯石头。
 *
 * <p>按主人要求（0.5.12）：高山上**只**生成煤和铁（金 / 红石 / 钻石 / 青金石等不再在高山生成），
 * 而且高山上比地下更密：每单位高度的数量 = 原版密度 × {@link #MOUNTAIN_ORE_MULTIPLIER}（2 倍）。
 * 计数 = 原版计数 × (扩展段高度 / 原版带宽) × 倍数，y 在 [256, maxY) 里均匀取。
 */
public final class SkyRailwayOres {

    /** 高海拔煤/铁的密度倍数（相对原版「每单位高度」的密度）。 */
    private static final float MOUNTAIN_ORE_MULTIPLIER = 2.0f;

    private SkyRailwayOres() {
    }

    public static void generate(final World world, final Random rand, final ChunkPos pos, final RTGChunkGenSettings settings) {

        final int maxY = WorldHeightAPI.getMaxY();
        if (maxY <= 256) {
            return;
        }
        final int lo = 256;
        final int band = maxY - lo;   // 192 for maxY=448
        if (band <= 0) {
            return;
        }

        // 高山上只补煤和铁（其他矿不生成）；密度比地下更高（×MOUNTAIN_ORE_MULTIPLIER）。
        oreBand(world, rand, pos, lo, band, settings.coalCount, settings.coalMaxHeight - settings.coalMinHeight,
                Blocks.COAL_ORE.getDefaultState(), settings.coalSize);
        oreBand(world, rand, pos, lo, band, settings.ironCount, settings.ironMaxHeight - settings.ironMinHeight,
                Blocks.IRON_ORE.getDefaultState(), settings.ironSize);
    }

    /** 按「每单位高度数量相同 × 倍数」把一种矿复制到扩展段。 */
    private static void oreBand(final World world, final Random rand, final ChunkPos pos,
                                final int lo, final int band, final int vanillaCount, final int vanillaRange,
                                final IBlockState state, final int veinSize) {
        final int count = Math.max(1, Math.round(
                vanillaCount * (band / (float) Math.max(1, vanillaRange)) * MOUNTAIN_ORE_MULTIPLIER));
        final WorldGenMinable gen = new WorldGenMinable(state, veinSize);
        for (int i = 0; i < count; i++) {
            final int x = pos.x * 16 + rand.nextInt(16);
            final int y = lo + rand.nextInt(band);
            final int z = pos.z * 16 + rand.nextInt(16);
            gen.generate(world, rand, new BlockPos(x, y, z));
        }
    }
}
