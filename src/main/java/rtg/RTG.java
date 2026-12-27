package rtg;

import net.minecraft.client.Minecraft;
import net.minecraft.world.DimensionType;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.*;
import rtg.RTGConfig.RTGGuiConfigFactory;
import rtg.api.RTGAPI;
import rtg.api.util.PlateauUtil;
import rtg.event.EventHandlerCommon;
import rtg.init.BiomeInit;
import rtg.init.ChinaBiomeInit;
import rtg.server.RTGCommandTree;
import rtg.compat.LoaderGate;
import rtg.compat.ModCompat;
import rtg.world.WorldTypeRTG;

import java.nio.file.Paths;


@SuppressWarnings({"unused", "WeakerAccess"})
@Mod(
        modid = RTG.MOD_ID,
        name = RTG.MOD_NAME,
        version = RTG.VERSION,
        dependencies = "required-after:forge@[14.23.5.2847,);required-after:cavebiomesapi;after:biomesoplenty@[7.0.1.2441,);after:traverse@[1.6.0,2.0.0)",
        guiFactory = RTGGuiConfigFactory.LOCATION,
        acceptableRemoteVersions = "*"
)
public final class RTG {

    public static final String MOD_ID = RTGAPI.RTG_MOD_ID;
    /** 模组名：RTGP-SkyRailway。中文名 RTGP-天路，简称 RTGP-SR。 */
    public static final String MOD_NAME = "RTGP-SkyRailway";
    public static final String MOD_NAME_CN = "RTGP-天路";
    public static final String MOD_NAME_SHORT = "RTGP-SR";
    public static final String VERSION = "0.6.5-china-terrain-0.2";
    private static final RTG instance = new RTG();

    private static boolean DISABLE_DECORATIONS;
    private static boolean DISABLE_SURFACES;
    @SidedProxy
    private static RTGProxy proxy;

    private RTG() {
    }

    @Mod.InstanceFactory
    public static RTG getInstance() {
        return instance;
    }

    public static RTGProxy getProxy() {
        return proxy;
    }

    public static boolean decorationsDisable() {
        return DISABLE_DECORATIONS;
    }

    public static boolean surfacesDisabled() {
        return DISABLE_SURFACES;
    }

    @Mod.EventHandler
    public void initPre(FMLPreInitializationEvent event) {

        DISABLE_DECORATIONS = System.getProperties().containsKey("rtg.disableDecorations");
        DISABLE_SURFACES = System.getProperties().containsKey("rtg.disableSurfaces");

        RTGAPI.setConfigPath(Paths.get(event.getModConfigurationDirectory().getPath(), RTG.MOD_ID.toUpperCase()));

        if (!LoaderGate.isSupported()) {
            // Cleanroom 0.7.0 及以后（以及比 2026-11-11 更早的 Outlands）：无法启用此 mod。
            // 只打 4 行说明 —— 不注册世界类型、不读配置、不订阅事件，游戏照常跑，不崩。
            LoaderGate.logUnsupported();
            return;
        }

        RTGConfig.init(event);

        RTGAPI.addAllowedDimensionType(DimensionType.OVERWORLD);

        WorldTypeRTG.init();
        ModCompat.init();

        BiomeInit.preInit();// initialise river and beach biomes
        ChinaBiomeInit.preInit();// 0.6.5: 中国地理新群系注册（仅 REID 下）
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (!LoaderGate.isSupported()) {
            return;
        }
        EventHandlerCommon.init();// TERRAIN_GEN_BUS, ORE_GEN_BUS
    }

    @Mod.EventHandler
    public void initPost(FMLPostInitializationEvent event) {
        if (!LoaderGate.isSupported()) {
            return;
        }
        BiomeInit.init();// initialise all biomes supported internally
        ChinaBiomeInit.init();// 0.6.5: 中国地理新群系的 RealisticBiome 包装
        ModCompat.doBiomeCheck();
        ModCompat.registerSaplings();
        PlateauUtil.init();
    }

    @Mod.EventHandler
    public void loadComplete(FMLLoadCompleteEvent event) {
        if (!LoaderGate.isSupported()) {
            return;
        }
        RTGAPI.lockRtgBiomes();// We don't want the biome map to change after this point, so we lock it.
    }

    @Mod.EventHandler
    public void serverStarting(final FMLServerStartingEvent event) {
        if (!LoaderGate.isSupported()) {
            return;
        }
        event.registerServerCommand(new RTGCommandTree());
    }
    
    @Mod.EventHandler
    public void serverStopping(final FMLServerStoppingEvent event) {
        if (!LoaderGate.isSupported()) {
            return;
        }
        RTGAPI.clearBiomeIDs();
    }

    public interface RTGProxy {
        void displayCustomizeWorldScreen(net.minecraft.client.gui.GuiCreateWorld guiCreateWorld);
    }

    public static final class ClientProxy implements RTGProxy {
        @Override
        public void displayCustomizeWorldScreen(net.minecraft.client.gui.GuiCreateWorld guiCreateWorld) {
            Minecraft.getMinecraft().displayGuiScreen(new rtg.client.GuiCustomizeWorldScreenRTG(guiCreateWorld, guiCreateWorld.chunkProviderSettingsJson));
        }
    }

    public static class ServerProxy implements RTGProxy {
        @Override
        public void displayCustomizeWorldScreen(net.minecraft.client.gui.GuiCreateWorld guiCreateWorld) {
        }
    }
}
