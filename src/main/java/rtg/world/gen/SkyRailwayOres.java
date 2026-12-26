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
 * 0.5.10：扩展段（256 .. maxY-1）的矿石补充。
 *
 * <p>原版 {@code BiomeDecorator.generateOres} 的 y 范围写死（煤 0..128、铁 0..64、钻石 0..16 ……），
 * 高度放大之后 256 以上的山体是纯石头。这里把每种矿石按「每单位高度数量相同」复制到扩展段：
 * 扩展段计数 = 原版计数 × (扩展段高度 / 原版带宽)，y 在 [256, maxY) 里均匀取。
 */
public final class SkyRailwayOres {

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

        // 真正的矿石：煤 / 铁 / 金 / 红石 / 钻石 / 青金石
        oreBand(world, rand, pos, lo, band, settings.coalCount, settings.coalMaxHeight - settings.coalMinHeight,
                Blocks.COAL_ORE.getDefaultState(), settings.coalSize);
        oreBand(world, rand, pos, lo, band, settings.ironCount, settings.ironMaxHeight - settings.ironMinHeight,
                Blocks.IRON_ORE.getDefaultState(), settings.ironSize);
        oreBand(world, rand, pos, lo, band, settings.goldCount, settings.goldMaxHeight - settings.goldMinHeight,
                Blocks.GOLD_ORE.getDefaultState(), settings.goldSize);
        oreBand(world, rand, pos, lo, band, settings.redstoneCount, settings.redstoneMaxHeight - settings.redstoneMinHeight,
                Blocks.REDSTONE_ORE.getDefaultState(), settings.redstoneSize);
        oreBand(world, rand, pos, lo, band, settings.diamondCount, settings.diamondMaxHeight - settings.diamondMinHeight,
                Blocks.DIAMOND_ORE.getDefaultState(), settings.diamondSize);
        oreBand(world, rand, pos, lo, band, settings.lapisCount, Math.max(1, settings.lapisSpread * 2),
                Blocks.LAPIS_ORE.getDefaultState(), settings.lapisSize);
    }

    /** 按「每单位高度数量相同」把一种矿复制到扩展段。 */
    private static void oreBand(final World world, final Random rand, final ChunkPos pos,
                                final int lo, final int band, final int vanillaCount, final int vanillaRange,
                                final IBlockState state, final int veinSize) {
        final int count = Math.max(1, Math.round(vanillaCount * (band / (float) Math.max(1, vanillaRange))));
        final WorldGenMinable gen = new WorldGenMinable(state, veinSize);
        for (int i = 0; i < count; i++) {
            final int x = pos.x * 16 + rand.nextInt(16);
            final int y = lo + rand.nextInt(band);
            final int z = pos.z * 16 + rand.nextInt(16);
            gen.generate(world, rand, new BlockPos(x, y, z));
        }
    }
}
