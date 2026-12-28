package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * The Gatekeeper's gate on the joined land: one of his portal ruins, put up where Jaymo's Powers says
 * ({@code incursion.Orchestrator}), so he can be found after the worlds have met. He wakes there as at any other.
 */
public final class GatekeeperGate {
	private GatekeeperGate() {
	}

	/** (Called by Powers) a ruin like its surroundings' stands with its middle at {@code ground}; false if it couldn't be. */
	public static boolean raise(ServerLevel level, BlockPos ground) {
		Identifier id = JaymosKingdoms.id("starlight/portal_ruins/" + kind(level.getBiome(ground)));
		StructureTemplate template = level.getServer().getStructureTemplateManager().get(id).orElse(null);
		if (template == null || template.getSize().getX() == 0) {
			JaymosKingdoms.LOGGER.warn("The Gatekeeper's gate can't be put up: no build {}", id);
			return false;
		}
		BlockPos origin = ground.offset(-template.getSize().getX() / 2, 0, -template.getSize().getZ() / 2);
		return template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);
	}

	private static String kind(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_JUNGLE) ? "jungle" : biome.is(BiomeTags.HAS_DESERT_PYRAMID) ? "desert" : biome.value().getBaseTemperature() < 0.3F ? "cold"
			: biome.is(BiomeTags.IS_FOREST) ? "forest" : "common";
	}
}
