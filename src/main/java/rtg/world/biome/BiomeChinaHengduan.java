package rtg.world.biome;

import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.biome.Biome;

/**
 * 中国地理 T01「横断山脉」群系本体（feature/china-terrain 分支）。
 *
 * <p>只在 REID（Roughly Enough IDs，modid {@code jeid}）加载时由 {@link rtg.init.ChinaBiomeInit} 注册
 * （REID 把 Forge 的群系 id 上限从 255 放开，群系 id 会超过 255）。没装 REID 时不注册。
 */
public class BiomeChinaHengduan extends Biome {

    public BiomeChinaHengduan() {
        super(new Biome.BiomeProperties("Hengduan Mountains")
            .setTemperature(0.15F)
            .setRainfall(0.4F)
            .setBaseHeight(1.3F)
            .setHeightVariation(0.5F));

        this.setRegistryName(new ResourceLocation("rtg", "hengduan_mountains"));

        this.topBlock = Blocks.GRASS.getDefaultState();
        this.fillerBlock = Blocks.DIRT.getDefaultState();

        this.decorator.treesPerChunk = 0;
        this.decorator.flowersPerChunk = 0;
        this.decorator.grassPerChunk = 0;
        this.decorator.deadBushPerChunk = 0;
        this.decorator.cactiPerChunk = 0;
        this.spawnableCreatureList.clear();
    }
}
