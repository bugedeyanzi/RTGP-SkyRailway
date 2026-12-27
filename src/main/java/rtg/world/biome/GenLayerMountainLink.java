package rtg.world.biome;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.layer.GenLayer;
import net.minecraft.world.gen.layer.GenLayerRiverMix;
import net.minecraft.world.gen.layer.GenLayerSmooth;
import net.minecraft.world.gen.layer.IntCache;
import net.minecraftforge.common.BiomeDictionary;

/**
 * 山地群系「绵延」层（0.5.15 引入；0.5.16 修好插入；0.6.0 重做）。
 *
 * <p>0.6.0 起插在 vanilla 群系链的 <b>zoom 循环之后</b>（{@link GenLayerSmooth} 与其 parent 之间）、
 * {@link GenLayerRiverMix} 之前：这里 1 格 = 32 格方块。
 * （0.5.15~0.5.17 插在 zoom 循环之前，1 格 = 512 格方块 —— 一连上就是一大块方形，0.6.0 挪下来。）
 *
 * <p>规则：不是山地、但 8 邻里有山地群系（BiomeDictionary Type.MOUNTAIN）的格子，
 * 按 {@code rtg.highworld.mountainLink}%（默认 50）的概率变成「8 邻里出现最多的那个山地群系」；
 * 重复 {@code rtg.highworld.mountainLinkSteps} 步（默认 3）—— 每步可以再往外爬 1 格（32 格方块），
 * 最多 3 格 96 格 → 把近处的山连成绵延的山脉。
 */
public class GenLayerMountainLink extends GenLayer {

    private final int percent;
    private final int steps;

    /** biome id → 是否山地（BiomeDictionary Type.MOUNTAIN），懒加载缓存。 */
    private static final Map<Integer, Boolean> MOUNTAIN_CACHE = new HashMap<>();

    /** 8 邻偏移。 */
    private static final int[] NX = {-1, 0, 1, -1, 1, -1, 0, 1};
    private static final int[] NZ = {-1, -1, -1, 0, 0, 1, 1, 1};

    public GenLayerMountainLink(final long seed, final GenLayer parent, final int percent, final int steps) {
        super(seed);
        this.parent = parent;
        this.percent = percent;
        this.steps = Math.max(1, steps);
    }

    @Override
    public int[] getInts(int areaX, int areaY, int areaWidth, int areaHeight) {
        final int margin = this.steps + 1;
        final int pw = areaWidth + margin * 2;
        final int ph = areaHeight + margin * 2;
        final int[] src = this.parent.getInts(areaX - margin, areaY - margin, pw, ph);
        int[] cur = Arrays.copyOf(src, src.length);

        for (int step = 0; step < this.steps; ++step) {
            final int[] next = Arrays.copyOf(cur, cur.length);
            for (int i = 1; i < ph - 1; ++i) {
                for (int j = 1; j < pw - 1; ++j) {
                    final int idx = j + i * pw;
                    if (isMountain(cur[idx])) {
                        continue;
                    }
                    final int cand = pickMountainNeighbor(cur, j, i, pw);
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

    /** 8 邻里出现次数最多的山地群系 id；没有山地邻居 → -1。 */
    private static int pickMountainNeighbor(final int[] g, final int j, final int i, final int pw) {
        int best = -1;
        int bestCount = 0;
        for (int k = 0; k < 8; ++k) {
            final int v = g[j + NX[k] + (i + NZ[k]) * pw];
            if (!isMountain(v)) {
                continue;
            }
            int cnt = 0;
            for (int m = 0; m < 8; ++m) {
                if (g[j + NX[m] + (i + NZ[m]) * pw] == v) {
                    cnt++;
                }
            }
            if (cnt > bestCount) {
                bestCount = cnt;
                best = v;
            }
        }
        return best;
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
    public static boolean tryInsert(final GenLayer root, final long seed, final int percent, final int steps) {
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
                    cur.parent = new GenLayerMountainLink(seed, p, percent, steps);
                    root.initWorldGenSeed(seed);
                    return true;
                }
                cur = p;
            }
        } catch (final Throwable t) {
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
