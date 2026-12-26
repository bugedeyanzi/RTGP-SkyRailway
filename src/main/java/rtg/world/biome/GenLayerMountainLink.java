package rtg.world.biome;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.layer.GenLayer;
import net.minecraft.world.gen.layer.GenLayerRareBiome;
import net.minecraft.world.gen.layer.GenLayerRiverMix;
import net.minecraft.world.gen.layer.IntCache;
import net.minecraftforge.common.BiomeDictionary;

/**
 * 0.5.15（feature/biome-expand-mountains 分支实验）：山地群系「绵延」。
 *
 * <p>插在 vanilla 群系链的 {@link GenLayerRareBiome} 之后、zoom 循环之前：
 * 每个和山地群系（BiomeDictionary Type.MOUNTAIN）相邻的格子，按
 * {@code rtg.highworld.mountainLink}%（默认 20）的概率改成相邻的那个山地群系。
 *
 * <p>为什么插在这个位置：后面还有整条 zoom 链（biomeZoom 层，默认 5 → ×32），
 * 这里 1 格最后会被放大成 2^biomeZoom 格 → 山地会往外伸出大块，和附近的
 * 山地连成绵延的山脉（而不是一座座孤岛）。
 */
public class GenLayerMountainLink extends GenLayer {

    private final int percent;

    /** biome id → 是否山地（BiomeDictionary Type.MOUNTAIN），懒加载缓存。 */
    private static final Map<Integer, Boolean> MOUNTAIN_CACHE = new HashMap<>();

    public GenLayerMountainLink(final long seed, final GenLayer parent, final int percent) {
        super(seed);
        this.parent = parent;
        this.percent = percent;
    }

    @Override
    public int[] getInts(int areaX, int areaY, int areaWidth, int areaHeight) {
        final int pw = areaWidth + 2;
        final int[] src = this.parent.getInts(areaX - 1, areaY - 1, pw, areaHeight + 2);
        final int[] out = IntCache.getIntCache(areaWidth * areaHeight);

        for (int i = 0; i < areaHeight; ++i) {
            for (int j = 0; j < areaWidth; ++j) {
                final int cur = src[j + 1 + (i + 1) * pw];
                int res = cur;
                if (!isMountain(cur)) {
                    final int north = src[j + 1 + i * pw];
                    final int south = src[j + 1 + (i + 2) * pw];
                    final int west = src[j + (i + 1) * pw];
                    final int east = src[j + 2 + (i + 1) * pw];
                    final int cand = isMountain(north) ? north
                        : isMountain(south) ? south
                        : isMountain(west) ? west
                        : isMountain(east) ? east : -1;
                    if (cand != -1) {
                        this.initChunkSeed((long) (areaX + j), (long) (areaY + i));
                        if (this.nextInt(100) < this.percent) {
                            res = cand;
                        }
                    }
                }
                out[j + i * areaWidth] = res;
            }
        }
        return out;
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
     * 把本层插进 root 的父链：找到「父节点是 {@link GenLayerRareBiome}」的那一环，把它的
     * parent 换成我们的层（= 插在 RareBiome 之后、zoom 循环之前）。
     * 找不到（别的 mod 改过链）或任何异常 → 返回 false，由调用方记日志。
     */
    public static boolean tryInsert(final GenLayer root, final long seed, final int percent) {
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
                if (p instanceof GenLayerRareBiome) {
                    cur.parent = new GenLayerMountainLink(seed, p, percent);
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
     * 找到群系主链的入口（0.5.16 修复）。
     *
     * <p>0.5.15 原本直接从 root（= {@code genBiomes}，也就是 GenLayerRiverMix）沿 {@code .parent} 走，
     * 但 vanilla 的 {@code GenLayerRiverMix} 并不设置 {@code parent}：它的两条子链存在
     * {@code biomePatternGeneratorChain} / {@code riverPatternGeneratorChain} 字段里，
     * {@code .parent} 一直是 null —— walk 第一步就 break，插入永远返回 false。
     * 现在先顺着 parent 找到 RiverMix（root 可能已经被 0.5.16 的 zoom 层包住），
     * 再从它的 biomePatternGeneratorChain 往下走。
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
