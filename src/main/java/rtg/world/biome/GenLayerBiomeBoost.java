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
 * 0.6.2 分支（feature/beach-plains-boost，0.2）：单独放大「沙滩」和「平原」两类群系。
 *
 * <p>为什么不用 zoom：GenLayer 的 zoom 层对整条链所有群系一视同仁（坐标统一缩放），
 * 没法只放大某几类群系。所以这里用「重采样」：对每个输出格 (x,z) 先从 parent 正常取 base(x,z)；
 * 再按 1/s 的坐标取粗样本 coarse(⌊x/s⌋,⌊z/s⌋)；如果粗样本是目标群系 → 用粗样本的值
 * （= 把这类群系在原地放大 s 倍，面积 ×s²），否则用 base。
 *
 * <p>0.2 起沙滩和平原用**两套独立的 s**（s = √(最终面积倍数) / 2^biomeZoom，由 BiomeProviderRTG 算好传入）：
 * 沙滩默认面积 ×24（s≈2.449）、平原默认面积 ×6（s≈1.2247）（biomeZoom=1 时）。
 *
 * <p>位置：和 GenLayerMountainLink 一样插在 GenLayerSmooth 下面（zoom 循环之后）。
 */
public class GenLayerBiomeBoost extends GenLayer {

    /** 沙滩的线性放大倍数；≤1 = 不放大。 */
    private final double beachScale;
    /** 平原的线性放大倍数；≤1 = 不放大。 */
    private final double plainsScale;

    /** biome id → 位标志（1 = BEACH，2 = PLAINS），懒加载缓存。 */
    private static final Map<Integer, Integer> TYPE_CACHE = new HashMap<>();

    public GenLayerBiomeBoost(final long seed, final GenLayer parent,
                              final double beachScale, final double plainsScale) {
        super(seed);
        this.parent = parent;
        this.beachScale = beachScale;
        this.plainsScale = plainsScale;
    }

    @Override
    public int[] getInts(int areaX, int areaY, int areaWidth, int areaHeight) {
        final int[] base = this.parent.getInts(areaX, areaY, areaWidth, areaHeight);

        final boolean useB = this.beachScale > 1.0D;
        final boolean useP = this.plainsScale > 1.0D;

        final int[] out = IntCache.getIntCache(areaWidth * areaHeight);
        if (!useB && !useP) {
            System.arraycopy(base, 0, out, 0, areaWidth * areaHeight);
            return out;
        }

        final int bCx0 = useB ? floorDiv(areaX, this.beachScale) : 0;
        final int bCz0 = useB ? floorDiv(areaY, this.beachScale) : 0;
        final int bCw = useB ? floorDiv(areaX + areaWidth - 1, this.beachScale) - bCx0 + 1 : 0;
        final int bCh = useB ? floorDiv(areaY + areaHeight - 1, this.beachScale) - bCz0 + 1 : 0;
        final int[] bCoarse = useB ? this.parent.getInts(bCx0, bCz0, bCw, bCh) : null;

        final int pCx0 = useP ? floorDiv(areaX, this.plainsScale) : 0;
        final int pCz0 = useP ? floorDiv(areaY, this.plainsScale) : 0;
        final int pCw = useP ? floorDiv(areaX + areaWidth - 1, this.plainsScale) - pCx0 + 1 : 0;
        final int pCh = useP ? floorDiv(areaY + areaHeight - 1, this.plainsScale) - pCz0 + 1 : 0;
        final int[] pCoarse = useP ? this.parent.getInts(pCx0, pCz0, pCw, pCh) : null;

        for (int i = 0; i < areaHeight; ++i) {
            final int bCz = useB ? floorDiv(areaY + i, this.beachScale) - bCz0 : 0;
            final int pCz = useP ? floorDiv(areaY + i, this.plainsScale) - pCz0 : 0;
            for (int j = 0; j < areaWidth; ++j) {
                final int idx = j + i * areaWidth;
                int v = base[idx];
                boolean set = false;
                if (useB) {
                    final int cx = floorDiv(areaX + j, this.beachScale) - bCx0;
                    final int cv = bCoarse[cx + bCz * bCw];
                    if ((typeOf(cv) & 1) != 0) {
                        v = cv;
                        set = true;
                    }
                }
                if (!set && useP) {
                    final int cx = floorDiv(areaX + j, this.plainsScale) - pCx0;
                    final int cv = pCoarse[cx + pCz * pCw];
                    if ((typeOf(cv) & 2) != 0) {
                        v = cv;
                    }
                }
                out[idx] = v;
            }
        }
        return out;
    }

    private static int floorDiv(final int v, final double s) {
        return (int) Math.floor(v / s);
    }

    /** biome id → 1 = 沙滩（BiomeDictionary BEACH），2 = 平原（PLAINS）。 */
    private static int typeOf(final int biomeId) {
        Integer cached = TYPE_CACHE.get(biomeId);
        if (cached == null) {
            final Biome biome = Biome.getBiome(biomeId);
            int m = 0;
            if (biome != null) {
                if (BiomeDictionary.hasType(biome, BiomeDictionary.Type.BEACH)) {
                    m |= 1;
                }
                if (BiomeDictionary.hasType(biome, BiomeDictionary.Type.PLAINS)) {
                    m |= 2;
                }
            }
            cached = m;
            TYPE_CACHE.put(biomeId, cached);
        }
        return cached;
    }

    /**
     * 和 GenLayerMountainLink 一样插在 GenLayerSmooth 下面（zoom 循环之后）。
     * （在 MountainLink 之后调用的话：Smooth → Boost → MountainLink → zoom 链）
     */
    public static boolean tryInsert(final GenLayer root, final long seed,
                                    final double beachScale, final double plainsScale) {
        if (beachScale <= 1.0D && plainsScale <= 1.0D) {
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
                    cur.parent = new GenLayerBiomeBoost(seed, p, beachScale, plainsScale);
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
