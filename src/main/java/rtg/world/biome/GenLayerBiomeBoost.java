package rtg.world.biome;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.layer.GenLayer;
import net.minecraft.world.gen.layer.GenLayerRiverMix;
import net.minecraft.world.gen.layer.GenLayerSmooth;
import net.minecraft.world.gen.layer.IntCache;
import net.minecraftforge.common.BiomeDictionary;

/**
 * 0.6.2 分支（feature/beach-plains-boost，0.1）：只放大「沙滩 + 平原」两类群系（面积 ×3 → 线性 ×√3）。
 *
 * <p>为什么不用 zoom：GenLayer 的 zoom 层对整条链所有群系一视同仁（坐标统一缩放），
 * 没法只放大某几类群系。所以这里用「重采样」：
 * 每个输出格 (x,z) 先从 parent 正常取 base(x,z)；再按 1/s 的坐标取粗样本 coarse(⌊x/s⌋,⌊z/s⌋)；
 * 如果粗样本是沙滩/平原 → 用粗样本的值（= 把这类群系在原地放大 s 倍，面积 ×s²），
 * 其他群系仍然用 base → 不变。
 *
 * <p>位置：和 GenLayerMountainLink 一样插在 GenLayerSmooth 下面（zoom 循环之后）。
 * s = sqrt(rtg.highworld.boostArea)（默认 boostArea=3 → s≈1.732）。
 */
public class GenLayerBiomeBoost extends GenLayer {

    /** 线性放大倍数 s = √(面积倍数)。 */
    private final double scale;

    /** biome id → 是否目标（BEACH 或 PLAINS），懒加载缓存。 */
    private static final Map<Integer, Boolean> TARGET_CACHE = new HashMap<>();

    public GenLayerBiomeBoost(final long seed, final GenLayer parent, final double scale) {
        super(seed);
        this.parent = parent;
        this.scale = scale;
    }

    @Override
    public int[] getInts(int areaX, int areaY, int areaWidth, int areaHeight) {
        final int[] base = this.parent.getInts(areaX, areaY, areaWidth, areaHeight);

        final int cx0 = floorDiv(areaX, this.scale);
        final int cz0 = floorDiv(areaY, this.scale);
        final int cx1 = floorDiv(areaX + areaWidth - 1, this.scale);
        final int cz1 = floorDiv(areaY + areaHeight - 1, this.scale);
        final int cw = cx1 - cx0 + 1;
        final int ch = cz1 - cz0 + 1;
        final int[] coarse = this.parent.getInts(cx0, cz0, cw, ch);

        final int[] out = IntCache.getIntCache(areaWidth * areaHeight);
        for (int i = 0; i < areaHeight; ++i) {
            final int cz = floorDiv(areaY + i, this.scale) - cz0;
            for (int j = 0; j < areaWidth; ++j) {
                final int cx = floorDiv(areaX + j, this.scale) - cx0;
                final int v = coarse[cx + cz * cw];
                out[j + i * areaWidth] = isTarget(v) ? v : base[j + i * areaWidth];
            }
        }
        return out;
    }

    private static int floorDiv(final int v, final double s) {
        return (int) Math.floor(v / s);
    }

    /** 目标群系：沙滩（BiomeDictionary BEACH）或 平原（PLAINS）。 */
    private static boolean isTarget(final int biomeId) {
        Boolean cached = TARGET_CACHE.get(biomeId);
        if (cached == null) {
            final Biome biome = Biome.getBiome(biomeId);
            cached = biome != null && (BiomeDictionary.hasType(biome, BiomeDictionary.Type.BEACH)
                || BiomeDictionary.hasType(biome, BiomeDictionary.Type.PLAINS));
            TARGET_CACHE.put(biomeId, cached);
        }
        return cached;
    }

    /**
     * 和 GenLayerMountainLink 一样插在 GenLayerSmooth 下面（zoom 循环之后）。
     * （在 MountainLink 之后调用的话：Smooth → Boost → MountainLink → zoom 链）
     */
    public static boolean tryInsert(final GenLayer root, final long seed, final double scale) {
        if (scale <= 1.0D) {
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
                    cur.parent = new GenLayerBiomeBoost(seed, p, scale);
                    root.initWorldGenSeed(seed);
                    return true;
                }
                cur = p;
            }
        } catch (final Throwable t) {
            rtg.api.util.Logger.warn("[RTGP] biome boost: insert failed: {}", t.toString());
        }
        return false;
    }

    /** 找到生物群系主链的入口（同 GenLayerMountainLink.biomeChainRoot）。 */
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
