package rtg.world.road;

import java.util.List;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.structure.StructureBoundingBox;

import rtg.world.gen.ChunkGeneratorRTG;
import rtg.world.gen.SkyRailwaySupport;


/**
 * 把一条路段落在某个区块里的那一部分铺成方块。
 *
 * <p>规矩只有一条：<b>只写本区块的 16×16。</b>
 * 任何越界写入都会去加载邻居区块，从而触发级联世界生成。
 */
public final class RoadBuilder {

    /** 桥面高于地形多少格时开始架桥。 */
    private static final int BRIDGE_RAILING_RISE = 3;

    /** 水面以下统一当成这个高度，于是跨海自动变成桥。 */
    private static final int SEA_FLOOR = 62;

    private RoadBuilder() {
    }

    public static void build(final World world, final ChunkGeneratorRTG generator,
                             final RoadEdge edge, final int chunkX, final int chunkZ,
                             final List<StructureBoundingBox> structureBoxes) {

        if (!edge.intersectsChunk(chunkX, chunkZ)) {
            return;
        }

        final float[] profile = RoadProfile.get(edge, world, generator);
        final int samples = profile.length;
        if (samples < 2) {
            return;
        }

        final int half = Math.max(0, RoadConfig.width() / 2);
        final int maxY = SkyRailwaySupport.buildHeight() - 1;

        for (int i = 0; i < samples; i++) {
            final double t = i / (double) (samples - 1);
            final double[] point = edge.pointAt(t);
            final int x = (int) Math.round(point[0]);
            final int z = (int) Math.round(point[1]);

            int y = Math.round(profile[i]);
            if (y < 3) {
                y = 3;
            }
            if (y > maxY - 4) {
                y = maxY - 4;
            }

            final boolean slab = i > 0 && Math.round(profile[i - 1]) != y;
            final boolean pillar = (i & 3) == 0;

            if (i > 0) {
                // 贝塞尔采样在端点附近的步长会超过 1 格（roadWidth=1 时取整跳列）。
                // 在上一采样点和当前点之间用整数直线补点，保证中心线连续。
                final double[] prevPoint = edge.pointAt((i - 1) / (double) (samples - 1));
                final int px = (int) Math.round(prevPoint[0]);
                final int pz = (int) Math.round(prevPoint[1]);
                int py = Math.round(profile[i - 1]);
                if (py < 3) {
                    py = 3;
                }
                if (py > maxY - 4) {
                    py = maxY - 4;
                }
                final int steps = Math.max(Math.abs(x - px), Math.abs(z - pz));
                for (int k = 1; k < steps; k++) {
                    final int ix = px + (int) Math.round((x - px) * (k / (double) steps));
                    final int iz = pz + (int) Math.round((z - pz) * (k / (double) steps));
                    final int iy = py + (int) Math.round((y - py) * (k / (double) steps));
                    buildAround(world, generator, ix, iz, iy, false, false, half, chunkX, chunkZ, structureBoxes);
                }
            }

            buildAround(world, generator, x, z, y, slab, pillar, half, chunkX, chunkZ, structureBoxes);
        }
    }

    /** 以 (x, z) 为中心铺一格路面（半径 half 的圆形范围，只写本区块）。 */
    private static void buildAround(final World world, final ChunkGeneratorRTG generator,
                                    final int x, final int z, final int y,
                                    final boolean slab, final boolean pillar,
                                    final int half, final int chunkX, final int chunkZ,
                                    final List<StructureBoundingBox> structureBoxes) {

        if ((x >> 4) != chunkX || (z >> 4) != chunkZ) {
            return;
        }
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {

                if (dx * dx + dz * dz > half * half + half) {
                    continue;
                }
                final int bx = x + dx;
                final int bz = z + dz;
                if ((bx >> 4) != chunkX || (bz >> 4) != chunkZ) {
                    continue;
                }
                buildColumn(world, generator, bx, bz, y,
                    slab && dx == 0 && dz == 0, pillar, half, dx, dz, structureBoxes);
            }
        }
    }

    private static void buildColumn(final World world, final ChunkGeneratorRTG generator,
                                    final int x, final int z, final int y,
                                    final boolean slab, final boolean pillar,
                                    final int half, final int dx, final int dz,
                                    final List<StructureBoundingBox> structureBoxes) {

        final int maxY = SkyRailwaySupport.buildHeight() - 1;
        if (y < 3 || y > maxY - 4) {
            return;
        }

        int ground = Math.round(RoadTerrain.heightAt(world, generator, x, z));
        // 湖泊等后置修改：数学高度处不是实心 → 用实际往下找到的地表；找不到就跳过这一列。
        if (!isSolidGround(world, x, ground, z)) {
            ground = groundBelow(world, x, ground, z);
            if (ground < 0) {
                return;
            }
        }
        final int terrain = Math.max(ground, SEA_FLOOR);
        final int depth = terrain - y;
        final int rise = y - terrain;
        // 实际地面比海平面低（海底）：这一列算「水上」，要走桥的逻辑。
        final boolean overWater = ground < terrain;

        // 太深的地方直接放弃，避免挖出「地心隧道」，路在这里断开。
        if (depth > RoadConfig.maxTunnel()) {
            return;
        }

        final int clearTop;
        if (depth > RoadConfig.maxCut()) {
            clearTop = Math.min(y + 3, maxY);   // 隧道：挖 3 格高，留出岩层顶
        } else {
            clearTop = Math.min(terrain, maxY); // 露天：一直清到地面
        }

        // 结构包围盒带 Y 范围：只有垂直方向也真有交集才跳过（别把地下矿井上空的地面路挖断）。
        // 范围要覆盖这一列可能写入的全部高度：托底 y-1、桥墩一路填到 ground+1、栏杆 y+1。
        final int structureLowY = Math.min(y - 1, ground + 1);
        final int structureHighY = Math.max(y + 1, clearTop);
        if (insideStructure(structureBoxes, x, z, structureLowY, structureHighY)) {
            return;
        }

        for (int yy = y + 1; yy <= clearTop; yy++) {
            final BlockPos pos = new BlockPos(x, yy, z);
            if (!world.isAirBlock(pos)) {
                world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2);
            }
        }

        final IBlockState surface = RoadMaterials.surface(world, x, z, y, ground);
        final IBlockState top = slab ? Blocks.STONE_SLAB.getDefaultState() : surface;
        world.setBlockState(new BlockPos(x, y, z), top, 2);

        final IBlockState foundation = RoadMaterials.foundation(world, x, z, y, ground);

        if (rise > RoadConfig.maxFill() || overWater) {
            // 桥：桥面下面先铺一层托底 —— 路面可能是砂砾（重力方块），下面必须有实心块。
            final BlockPos soffit = new BlockPos(x, y - 1, z);
            if (isAirOrLiquid(world, soffit)) {
                world.setBlockState(soffit, foundation, 2);
            }
            // 每 4 个采样点一根桥墩；能穿过水，一直落到实际地面 / 海床。
            if (pillar) {
                for (int yy = y - 2; yy > ground; yy--) {
                    final BlockPos pos = new BlockPos(x, yy, z);
                    if (isAirOrLiquid(world, pos)) {
                        world.setBlockState(pos, foundation, 2);
                    }
                }
            }
        } else if (rise > 0) {
            for (int yy = y - 1; yy > terrain; yy--) {
                final BlockPos pos = new BlockPos(x, yy, z);
                if (isAirOrLiquid(world, pos)) {
                    world.setBlockState(pos, foundation, 2);
                }
            }
        } else {
            for (int yy = y - 1; yy >= y - 2 && yy > 0; yy--) {
                final BlockPos pos = new BlockPos(x, yy, z);
                if (isAirOrLiquid(world, pos)) {
                    world.setBlockState(pos, foundation, 2);
                }
            }
        }

        if (rise > BRIDGE_RAILING_RISE && half >= 2
            && (Math.abs(dx) == half || Math.abs(dz) == half)) {
            world.setBlockState(new BlockPos(x, y + 1, z),
                Blocks.OAK_FENCE.getDefaultState(), 2);
        }
    }

    /** 空气或液体（水 / 岩浆）都能被支撑方块替换。 */
    private static boolean isAirOrLiquid(final World world, final BlockPos pos) {
        final IBlockState state = world.getBlockState(pos);
        return state.getBlock().isAir(state, world, pos) || state.getMaterial().isLiquid();
    }

    /** (x, z) 这一列在不在某个结构包围盒的 XZ 范围里，并且 Y 区间 [lowY, highY] 与盒子有交集。 */
    private static boolean insideStructure(final List<StructureBoundingBox> boxes, final int x, final int z,
                                           final int lowY, final int highY) {
        if (boxes == null) {
            return false;
        }
        for (int i = 0; i < boxes.size(); i++) {
            final StructureBoundingBox b = boxes.get(i);
            if (b != null && x >= b.minX && x <= b.maxX && z >= b.minZ && z <= b.maxZ
                && highY >= b.minY && lowY <= b.maxY) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSolidGround(final World world, final int x, final int y, final int z) {
        return world.getBlockState(new BlockPos(x, y, z)).getMaterial().isSolid();
    }

    /** 从 startY 往下找最近的实际地表（最多 48 格，两端都含）。找不到返回 -1。 */
    private static int groundBelow(final World world, final int x, final int startY, final int z) {
        final int lowest = Math.max(1, startY - 48);
        for (int yy = startY; yy >= lowest; yy--) {
            if (isSolidGround(world, x, yy, z)) {
                return yy;
            }
        }
        return -1;
    }
}
