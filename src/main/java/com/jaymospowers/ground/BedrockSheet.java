package com.jaymospowers.ground;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * William Wythers' Overhauled Overworld seals the bottom of its land with a sheet of bedrock one block thick, and gets
 * it by dropping 60 discs of radius 8, all at one height, at random places in every chunk ({@code wythers:bedrock_seal}).
 * That is the same sheet laid some 46 times over: about 12,000 blocks set where 256 do, and a mark on the block above
 * each one for the server to look at again when the chunk first comes to life.
 * <p>
 * Every biome with that seal gets one laid by two discs instead ({@code jaymospowers:bedrock_sheet}), one on the chunk's
 * corner and one in its middle. With the neighbours' corners they reach every block, so the sheet has no holes, which
 * the random discs only made unlikely.
 */
public final class BedrockSheet {
	static final ResourceKey<PlacedFeature> SHEET = ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("bedrock_sheet"));
	private static final ResourceKey<PlacedFeature> SEAL = ResourceKey.create(Registries.PLACED_FEATURE, Identifier.fromNamespaceAndPath("wythers", "bedrock_seal"));

	private BedrockSheet() {
	}

	public static void init() {
		BiomeModifications.create(JaymosPowers.id("bedrock_sheet")).add(ModificationPhase.REPLACEMENTS, land -> land.hasPlacedFeature(SEAL), context -> {
			// asked only of lands that have the seal: taking out a feature no mod brought stops the game from starting
			context.getGenerationSettings().removeFeature(GenerationStep.Decoration.RAW_GENERATION, SEAL);
			context.getGenerationSettings().addFeature(GenerationStep.Decoration.RAW_GENERATION, SHEET);
		});
	}
}
