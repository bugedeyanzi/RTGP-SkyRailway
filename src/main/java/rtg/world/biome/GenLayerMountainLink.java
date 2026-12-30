package rtg.world.biome;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.layer.GenLayer;
import net.minecraft.world.gen.layer.GenLayerRiverMix;
import net.minecraft.world.gen.layer.GenLayerSmooth;
import net.minecraft.world.gen.layer.IntCache;
import net.minecraftforge.common.BiomeDictionary;

/**
 * 山地群系「绵延」层（0.5.15 引入；0.5.16 修好插入；0.6.0 挪到 zoom 之后；0.6.1 改为「只搭桥」）。
 *
 * <p>位置：vanilla 群系链的 zoom 循环之后（{@link GenLayerSmooth} 与其 parent 之间）、
 * {@link GenLayerRiverMix} 之前。1 格 = 4 × 2^biomeZoom 格方块（biomeZoom=1 时 8 格方块）。
 *
 * <p>0.6.1 规则（只搭桥，不再吃旁边其他群系）：
 * 一个非山地格只有在 4 条轴（N-S / E-W / 两条对角）里，某一条轴的两侧 {@code reach} 格内
 * 都有山地群系时，才算「候选桥」；候选按 {@code rtg.highworld.mountainLink}%（默认 50）
 * 的概率变成（较近那一侧的）山地群系。重复 {@code mountainLinkSteps} 步（默认 2）重掷骰。
 *
 * <p>0.6.0 的「8 邻有山 → 按概率变山，迭代往外爬」被去掉了：那样会把挨着山的
 * 其他群系（森林/平原/海…）一圈圈吃掉，山体整体变宽。
 */
public class GenLayerMountainLink extends GenLayer {

    private final int percent;
    private final int steps;
    private final int reach;

    /** biome id → 是否山地（BiomeDictionary Type.MOUNTAIN），懒加载缓存。 */
    private static final Map<Integer, Boolean> MOUNTAIN_CACHE = new ConcurrentHashMap<>();

    /** 4 条轴（只看正方向；反方向用 -dx/-dz）。 */
    private static final int[] AX = {0, 1, 1, 1};
    private static final int[] AZ = {1, 0, 1, -1};

    public GenLayerMountainLink(final long seed, final GenLayer parent, final int percent,
                                final int steps, final int reach) {
        super(seed);
        this.parent = parent;
        this.percent = percent;
        this.steps = Math.max(1, steps);
        this.reach = Math.max(1, reach);
    }

    @Override
    public int[] getInts(int areaX, int areaY, int areaWidth, int areaHeight) {
        final int margin = (this.steps + 1) * this.reach + 1;
        final int pw = areaWidth + margin * 2;
        final int ph = areaHeight + margin * 2;
        final int[] src = this.parent.getInts(areaX - margin, areaY - margin, pw, ph);
        int[] cur = Arrays.copyOf(src, src.length);

        for (int step = 0; step < this.steps; ++step) {
            final int[] next = Arrays.copyOf(cur, cur.length);
            for (int i = this.reach; i < ph - this.reach; ++i) {
                for (int j = this.reach; j < pw - this.reach; ++j) {
                    final int idx = j + i * pw;
                    if (isMountain(cur[idx])) {
                        continue;
                    }
                    final int cand = bridgeMountain(cur, j, i, pw, this.reach);
                    if (cand < 0) {
                        continue;
                    }
                    this.initChunkSeed(
                        (long) (areaX - margin + j) + (long) step * 100003L,
                        (long) (areaY - margin + i) - (long) step * 100003L);
                    if (this.nextInt(100) < this.percent) {
                        next[idx] = cand;
                    }
                }
            }
            cur = next;
        }

        final int[] out = IntCache.getIntCache(areaWidth * areaHeight);
        for (int i = 0; i < areaHeight; ++i) {
            System.arraycopy(cur, margin + (i + margin) * pw, out, i * areaWidth, areaWidth);
        }
        return out;
    }

    /**
     * 4 条轴里找「两侧 reach 格内都有山地」的那条；有 → 返回较近一侧的山地群系 id，没有 → -1。
     */
    private static int bridgeMountain(final int[] g, final int j, final int i, final int pw, final int reach) {
        for (int a = 0; a < 4; ++a) {
            final int dx = AX[a];
            final int dz = AZ[a];
            int posId = -1;
            int posD = 0;
            for (int k = 1; k <= reach; ++k) {
                final int v = g[(j + dx * k) + (i + dz * k) * pw];
                if (isMountain(v)) {
                    posId = v;
                    posD = k;
                    break;
                }
            }
            if (posId < 0) {
                continue;
            }
            int negId = -1;
            int negD = 0;
            for (int k = 1; k <= reach; ++k) {
                final int v = g[(j - dx * k) + (i - dz * k) * pw];
                if (isMountain(v)) {
                    negId = v;
                    negD = k;
                    break;
                }
            }
            if (negId < 0) {
                continue;
            }
            return posD <= negD ? posId : negId;
        }
        return -1;
    }

    private static boolean isMountain(final int biomeId) {
        Boolean cached = MOUNTAIN_CACHE.get(biomeId);
        if (cached == null) {
            final Biome biome = Biome.getBiome(biomeId);
            cached = biome != null && BiomeDictionary.hasType(biome, BiomeDictionary.Type.MOUNTAIN);
            MOUNTAIN_CACHE.put(biomeId, cached);
        }
        return cached;
    }

    /**
     * 把本层插进 root 的父链（0.6.0）：找到生物群系主链上的 {@link GenLayerSmooth}
     * （= 恰好接在 vanilla zoom 循环之后的那一层，biomePatternGeneratorChain 的链头），
     * 把它和它的 parent 之间插进本层。
     *
     * <p>0.5.15~0.5.17 是找「parent 是 GenLayerRareBiome」的位置（zoom 循环之前）——那里 1 格 = 512 格方块。
     * 0.5.16 修复了入口：root（= genBiomes，GenLayerRiverMix）不设 parent，要先从
     * biomePatternGeneratorChain 走。
     */
    public static boolean tryInsert(final GenLayer root, final long seed, final int percent,
                                    final int steps, final int reach) {
        if (percent <= 0) {
            return false;
        }
        try {
            GenLayer cur = biomeChainRoot(root);
            int guard = 0;
            while (cur != null && guard++ < 512) {
                final GenLayer p = cur.parent;
                if (p == null) {
                    break;
                }
                if (cur instanceof GenLayerSmooth) {
                    cur.parent = new GenLayerMountainLink(seed, p, percent, steps, reach);
                    root.initWorldGenSeed(seed);
                    return true;
                }
                cur = p;
            }
        } catch (final Exception | LinkageError t) {
            rtg.api.util.Logger.warn("[RTGP] mountain link: insert failed: {}", t.toString());
        }
        return false;
    }

    /**
     * 找到群系主链的入口（0.5.16 修复）：先顺着 parent 找到 RiverMix
     * （root 可能是 genBiomes 本身，也可能被外面的层包住），再返回它的 biomePatternGeneratorChain。
     */
    private static GenLayer biomeChainRoot(final GenLayer root) {
        GenLayer cur = root;
        int guard = 0;
        while (cur != null && guard++ < 512) {
            if (cur instanceof GenLayerRiverMix) {
                return ((GenLayerRiverMix) cur).biomePatternGeneratorChain;
            }
            cur = cur.parent;
        }
        return root;
    }
}
