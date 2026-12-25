package com.jaymostinkering.world;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.world.TinkerWorld;

import java.util.function.Predicate;

/**
 * Adds Tinkers' ore, geodes and slimes to other biomes. NeoForge read these from biome modifier files; Fabric takes them
 * in code. Sky and ender slimes only spawn on slimy ground, whatever their weight (see
 * {@code TinkerWorld#registerSpawnPlacement}); terracubes come up wherever it is dark, as other monsters do.
 */
public final class WorldAdditions {
  /**
   * Weight of the sky slime among Overworld monsters. Tinkers' has 100, as much as a zombie, but a pick that finds no slimy
   * ground is a lost spawn, so that left fewer monsters everywhere. Sky islands have their own spawns and don't use this.
   */
  private static final int SKY_SLIME_WEIGHT = 10;

  private WorldAdditions() {}

  /** Called once the items and mobs are registered */
  public static void init() {
    Predicate<BiomeSelectionContext> overworld = BiomeSelectors.tag(BiomeTags.IS_OVERWORLD);
    Predicate<BiomeSelectionContext> nether = BiomeSelectors.tag(BiomeTags.IS_NETHER);
    Predicate<BiomeSelectionContext> end = BiomeSelectors.tag(BiomeTags.IS_END);
    Predicate<BiomeSelectionContext> water = BiomeSelectors.tag(BiomeTags.IS_OCEAN).or(BiomeSelectors.tag(BiomeTags.IS_DEEP_OCEAN))
      .or(BiomeSelectors.tag(BiomeTags.IS_BEACH)).or(BiomeSelectors.tag(BiomeTags.IS_RIVER));

    // ore
    BiomeModifications.addFeature(nether, Decoration.UNDERGROUND_DECORATION, TinkerWorld.placedSmallCobaltOre);
    BiomeModifications.addFeature(nether, Decoration.UNDERGROUND_DECORATION, TinkerWorld.placedLargeCobaltOre);
    BiomeModifications.addFeature(nether, Decoration.UNDERGROUND_DECORATION, TinkerWorld.placedSmallArditeOre);
    BiomeModifications.addFeature(nether, Decoration.UNDERGROUND_DECORATION, TinkerWorld.placedLargeArditeOre);
    // geodes
    BiomeModifications.addFeature(overworld, Decoration.LOCAL_MODIFICATIONS, TinkerWorld.placedEarthGeode);
    BiomeModifications.addFeature(overworld.and(water.negate()), Decoration.LOCAL_MODIFICATIONS, TinkerWorld.placedSkyGeode);
    BiomeModifications.addFeature(nether, Decoration.LOCAL_MODIFICATIONS, TinkerWorld.placedIchorGeode);
    BiomeModifications.addFeature(end.and(BiomeSelectors.excludeByKey(Biomes.THE_END)), Decoration.LOCAL_MODIFICATIONS, TinkerWorld.placedEnderGeode);
    // spawns
    BiomeModifications.addSpawn(overworld, MobCategory.MONSTER, TinkerWorld.skySlimeEntity.get(), SKY_SLIME_WEIGHT, 2, 4);
    BiomeModifications.addSpawn(overworld.and(BiomeSelectors.tag(TinkerTags.Biomes.NO_DEFAULT_MONSTERS).negate()), MobCategory.MONSTER, TinkerWorld.terracubeEntity.get(), 10, 2, 4);
    BiomeModifications.addSpawn(end, MobCategory.MONSTER, TinkerWorld.enderSlimeEntity.get(), 10, 2, 4);
  }
}
