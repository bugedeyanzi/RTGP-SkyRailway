package rtg.world.gen;

import java.util.Random;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.feature.WorldGenMinable;

import net.celestiald.cavebiomes.api.WorldHeightAPI;

import rtg.api.world.gen.RTGChunkGenSettings;


/**
 * 0.5.13：高海拔矿石补充（64 .. maxY-1）—— 只补煤和铁，密度按原版（×1）。
 *
 * <p>原版 {@code BiomeDecorator.generateOres} 的 y 范围写死（煤 0..127、铁 0..63、钻石 0..15 ……），
 * 高度放大之后 128 以上就再也没有矿了。0.5.12 的补矿带是 [256, maxY)，留下了 128..256 的空档；
 * 0.5.13 按主人要求把带子下界直接降到 64：**整段 [64, maxY) 都有煤和铁**。
 *
 * <p>按主人要求（0.5.13）：**只**生成煤和铁（金 / 红石 / 钻石 / 青金石等不在高山生成），
 * 密度**按原版**：每单位高度的数量 = 原版密度（×{@link #MOUNTAIN_ORE_MULTIPLIER}，1.0 = 不放大）。
 * 计数 = 原版计数 × (带高 / 原版带宽) × 倍数，y 在 [64, maxY) 里均匀取。
 */
public final class SkyRailwayOres {

    /** 高海拔煤/铁的密度倍数（相对原版「每单位高度」的密度）。0.5.13 起按主人要求 = 1.0（原版密度，不翻倍）。 */
    private static final float MOUNTAIN_ORE_MULTIPLIER = 1.0f;

    /** 诊断日志：第一次真正执行时打一条，确认补矿代码有跑。 */
    private static volatile boolean logged;

    private SkyRailwayOres() {
    }

    public static void generate(final World world, final Random rand, final ChunkPos pos, final RTGChunkGenSettings settings) {

        final int maxY = WorldHeightAPI.getMaxY();
        if (maxY <= 256) {
            return;
        }
        // 0.5.13：带子下界 256 → 64（主人要求「64 到 448 都有」）。
        final int lo = 64;
        final int band = maxY - lo;   // 384 for maxY=448
        if (band <= 0) {
            return;
        }

        if (!logged) {
            logged = true;
            rtg.api.util.Logger.info("[RTGP] ores: band " + lo + ".." + (maxY - 1)
                + " coal x" + MOUNTAIN_ORE_MULTIPLIER + " iron x" + MOUNTAIN_ORE_MULTIPLIER);
        }

        // 0.6.7（审查 M3）：这个区块 64 以上没有实心方块就不用跑补矿（海洋/平原区块占大多数）。
        final Chunk chunk = world.getChunk(pos.x, pos.z);
        final int top = Math.max(
            Math.max(chunk.getHeightValue(0, 0), chunk.getHeightValue(15, 0)),
            Math.max(chunk.getHeightValue(0, 15), chunk.getHeightValue(15, 15)));
        if (top < lo) {
            return;
        }

        // 0.6.7（审查 M2）：补矿带不能和原版矿石重叠 —— 每种矿从「原版上限」起算：
        //   煤：原版 0..127 → 从 128 起；铁：原版 0..63 → 从 64 起（正好等于 lo）。
        // 这样整段密度才是真正的「原版 ×1」，否则 64..127 的煤是别处的 2 倍。
        final int coalLo = Math.max(lo, settings.coalMaxHeight);
        final int coalBand = maxY - coalLo;
        if (coalBand > 0) {
            oreBand(world, rand, pos, coalLo, coalBand, settings.coalCount,
                    settings.coalMaxHeight - settings.coalMinHeight,
                    Blocks.COAL_ORE.getDefaultState(), settings.coalSize);
        }
        final int ironLo = Math.max(lo, settings.ironMaxHeight);
        final int ironBand = maxY - ironLo;
        if (ironBand > 0) {
            oreBand(world, rand, pos, ironLo, ironBand, settings.ironCount,
                    settings.ironMaxHeight - settings.ironMinHeight,
                    Blocks.IRON_ORE.getDefaultState(), settings.ironSize);
        }
    }

    /** 按「每单位高度数量相同 × 倍数」把一种矿复制到扩展段。 */
    private static void oreBand(final World world, final Random rand, final ChunkPos pos,
                                final int lo, final int band, final int vanillaCount, final int vanillaRange,
                                final IBlockState state, final int veinSize) {
        if (vanillaCount <= 0) {
            return;
        }
        final int count = Math.round(
                vanillaCount * (band / (float) Math.max(1, vanillaRange)) * MOUNTAIN_ORE_MULTIPLIER);
        if (count <= 0) {
            return;
        }
        final WorldGenMinable gen = new WorldGenMinable(state, veinSize);
        for (int i = 0; i < count; i++) {
            final int x = pos.x * 16 + rand.nextInt(16);
            final int y = lo + rand.nextInt(band);
            final int z = pos.z * 16 + rand.nextInt(16);
            gen.generate(world, rand, new BlockPos(x, y, z));
        }
    }
}
