// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.platform;

import net.minecraft.tags.BiomeTags;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public class BiomeModifications {

    public static void addMobSpawn(
            TagKey<Biome> tag,
            MobCategory spawnGroup,
            EntityType<?> entityType,
            int weight,
            int minGroupSize,
            int maxGroupSize
    ) {
        net.fabricmc.fabric.api.biome.v1.BiomeModifications.addSpawn(biomeSelector -> biomeSelector.hasTag(tag) && biomeSelector.hasTag(BiomeTags.IS_OVERWORLD), spawnGroup, entityType, weight, minGroupSize, maxGroupSize);
    }

    public static void addPlacedFeature(
            TagKey<Biome> tag,
            GenerationStep.Decoration step,
            ResourceKey<PlacedFeature> featureKey
    ) {
        net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(biomeSelector -> biomeSelector.hasTag(tag), step, featureKey);
    }

}
