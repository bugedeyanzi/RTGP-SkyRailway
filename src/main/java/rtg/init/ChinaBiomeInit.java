package rtg.init;

import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.BiomeManager;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import rtg.api.RTGAPI;
import rtg.api.util.Logger;
import rtg.world.biome.BiomeChinaHengduan;
import rtg.world.biome.realistic.china.RealisticBiomeChinaHengduan;


/**
 * 中国地理（feature/china-terrain 分支）：新群系的注册入口。
 *
 * <p><b>只在 REID（Roughly Enough IDs，modid {@code jeid}）加载时注册新群系</b>——
 * REID 把 Forge 的群系 id 上限从 255 放开（{@code GameData} 的 modifier），并把 Chunk 的群系数组
 * 换成 int[]；没装 REID 时群系 id 超过 255 会崩，所以这里直接跳过、什么都不注册。
 *
 * <p>调用点：{@code RTG.initPre} 里 {@code BiomeInit.preInit()} 之后（注册 Biome / BiomeManager / BiomeDictionary）；
 * {@code RTG.initPost} 里 {@code BiomeInit.init()} 之后（注册 RTG 的 RealisticBiome 包装）。
 */
public final class ChinaBiomeInit {

    public static final String REID_MODID = "jeid";

    /** T01 横断山脉（REID 未加载时为 null）。 */
    public static Biome HENGDUAN;

    private ChinaBiomeInit() {
    }

    public static boolean enabled() {
        return Loader.isModLoaded(REID_MODID);
    }

    /** preInit：注册新群系本体。没装 REID 就直接跳过。 */
    public static void preInit() {

        if (!enabled()) {
            Logger.info("[RTGP] china terrain: REID (jeid) not loaded - new biome registration skipped.");
            return;
        }

        HENGDUAN = new BiomeChinaHengduan();
        ForgeRegistries.BIOMES.register(HENGDUAN);

        // 进 GenLayerBiome 的抽签池（Outlands 的 GenLayerBiome 读 BiomeManager.getBiomes(type)）
        BiomeManager.addBiome(BiomeManager.BiomeType.COOL, new BiomeManager.BiomeEntry(HENGDUAN, 8));

        // BiomeAnalyzer 的 flag 系统（LAND 等）按 BiomeDictionary 类型判断
        BiomeDictionary.addTypes(HENGDUAN,
            BiomeDictionary.Type.MOUNTAIN,
            BiomeDictionary.Type.HILLS,
            BiomeDictionary.Type.COLD);

        Logger.info("[RTGP] china terrain: registered rtg:hengduan_mountains (id={})",
            Biome.getIdForBiome(HENGDUAN));
    }

    /** postInit：注册 RTG 的 RealisticBiome 包装（要在 BiomeInit.init() 之后调）。 */
    public static void init() {
        if (HENGDUAN != null) {
            RTGAPI.addRTGBiomes(new RealisticBiomeChinaHengduan());
        }
    }
}
