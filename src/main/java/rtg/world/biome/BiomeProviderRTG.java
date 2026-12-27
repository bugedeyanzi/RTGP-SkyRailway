package rtg.world.biome;

import org.apache.logging.log4j.Level;

import net.minecraft.world.biome.BiomeProvider;
import net.minecraft.world.gen.ChunkGeneratorSettings;
import net.minecraft.world.gen.layer.GenLayer;
import net.minecraft.world.gen.layer.GenLayerRiverMix;
import net.minecraft.world.gen.layer.GenLayerVoronoiZoom;
import net.minecraft.world.gen.layer.GenLayerZoom;
import rtg.api.RTGAPI;
import rtg.api.util.Logger;
import rtg.api.world.RTGWorld;
import rtg.api.world.gen.RTGChunkGenSettings;
import rtg.world.gen.SkyRailwaySupport;
import rtg.compat.ModCompat.Mods;


public class BiomeProviderRTG extends BiomeProvider {
  private final RTGWorld rtgWorld;
  private final RTGChunkGenSettings generatorSettings;

    public BiomeProviderRTG(RTGWorld rtgWorld) {

        super(rtgWorld.world().getWorldInfo());
        

      this.rtgWorld = rtgWorld; //new RTGWorld(world)
      this.generatorSettings = rtgWorld.getGeneratorSettings();
      // Access

      GenLayer[] agenlayer = GenLayer.initializeAllBiomeGenerators(rtgWorld.seed(), rtgWorld.world().getWorldType(), ChunkGeneratorSettings.Factory.jsonToFactory(rtgWorld.world().getWorldInfo().getGeneratorOptions()).build());
      
      this.genBiomes = agenlayer[0]; //maybe this will be needed
      this.biomeIndexLayer = agenlayer[1];
      
      maybeRemoveRivers();
      
      agenlayer = getModdedBiomeGenerators(rtgWorld.world().getWorldType(), rtgWorld.seed(), agenlayer);
      
      this.genBiomes = agenlayer[0]; //maybe this will be needed
      this.biomeIndexLayer = agenlayer[1];

      // 0.5.15：山地群系「绵延」。0.6.1 起该层只在两座山之间搭桥（不再吃掉旁边的其他群系）。
      if (SkyRailwaySupport.MOUNTAIN_LINK_PERCENT > 0) {
          final boolean inserted = GenLayerMountainLink.tryInsert(this.genBiomes, rtgWorld.seed(),
              SkyRailwaySupport.MOUNTAIN_LINK_PERCENT, SkyRailwaySupport.MOUNTAIN_LINK_STEPS,
              SkyRailwaySupport.MOUNTAIN_LINK_REACH);
          Logger.info("[RTGP] mountain link: percent={} steps={} reach={} inserted={}",
              SkyRailwaySupport.MOUNTAIN_LINK_PERCENT, SkyRailwaySupport.MOUNTAIN_LINK_STEPS,
              SkyRailwaySupport.MOUNTAIN_LINK_REACH, inserted);
      }

      // 0.6.2 分支（feature/beach-plains-boost）：单独放大沙滩 + 平原（面积 ×3 → 线性 ×√3），其他群系不动。
      if (SkyRailwaySupport.BOOST_AREA > 1f) {
          final double boostScale = Math.sqrt(SkyRailwaySupport.BOOST_AREA);
          final boolean boostInserted = GenLayerBiomeBoost.tryInsert(this.genBiomes, rtgWorld.seed(), boostScale);
          Logger.info("[RTGP] biome boost: area x{} (linear x{}) beach+plains inserted={}",
              SkyRailwaySupport.BOOST_AREA, (float) boostScale, boostInserted);
      }

      // 0.5.16：Outlands 0.13.2 的 GenLayer.initializeAllBiomeGenerators 里没有 Forge 的
      // getModdedBiomeSize(worldType, i) 调用（Outlands 的 GenLayer patch 只保留了方法定义），
      // 所以 WorldTypeEvent.BiomeSize 永远不发 → 0.5.10~0.5.15 的 biomeZoom 实际从未生效。
      // 这里自己给 GenLayer 链补 zoom：在 genBiomes（RiverMix）外面再包 N 层 GenLayerZoom
      // （每层线性 ×2），再把 biomeIndexLayer（VoronoiZoom）的父链接到新链上。
      if (SkyRailwaySupport.BIOME_EXTRA_ZOOMS > 0) {
          GenLayer zoomed = this.genBiomes;
          for (int k = 0; k < SkyRailwaySupport.BIOME_EXTRA_ZOOMS; k++) {
              zoomed = new GenLayerZoom(2000L + k, zoomed);
          }
          this.genBiomes = zoomed;
          if (this.biomeIndexLayer instanceof GenLayerVoronoiZoom) {
              this.biomeIndexLayer.parent = zoomed;
          } else {
              this.biomeIndexLayer = new GenLayerVoronoiZoom(10L, zoomed);
          }
          this.biomeIndexLayer.initWorldGenSeed(rtgWorld.seed());
          final int lin = 1 << SkyRailwaySupport.BIOME_EXTRA_ZOOMS;
          Logger.info("[RTGP] biomeZoom: +{} zoom layers wrapped around genBiomes (linear x{}, area x{})",
              SkyRailwaySupport.BIOME_EXTRA_ZOOMS, lin, lin * lin);
      }
    }

    private void maybeRemoveRivers() {
        /*
         * If the river layer is an instance of GenLayerRiverRTG (ie: no mods have altered the GenLayers from WorldTypeEvent$InitBiomeGens)
         * then leave the layers alone since it will handle rivers, otherwise the layers have been altered by another mod, so we need to remove the river layer.
         */
    	if (Mods.geographicraft.isLoaded()) return;// Geographicraft has *always* removed vanilla rivers for RTG.
        GenLayer layer = this.genBiomes;
        boolean fixed = false;
        while (layer != null) {
            Logger.warn("Trying layer with name: {}", layer.getClass().getName());
            if (layer instanceof GenLayerRiverMix) {
                // Overwrite the river layer with the biome layer to kill vanilla rivers.
                Logger.debug("Removing vanilla river layer");
                ((GenLayerRiverMix)layer).riverPatternGeneratorChain = ((GenLayerRiverMix)layer).biomePatternGeneratorChain;
                fixed = true;
                break;
            } 
            layer = layer.parent;
        }
        if (!fixed) {
            Logger.error("Failed to remove the vanilla river layer; Wrong GenLayer type: {}", genBiomes.getClass().getName());
        }
    }

}
