package com.jaymoskingdoms;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Country Roads lays stone buttons flat on the ground as pebbles, along its roads and round its milestones (Andy,
 * 2026-12-03: "The buttons placed on the ground naturally, should be able to be picked up as rocks"). These are the loose
 * stone rocks of Jaymo's Powers that stand in for them (mixin/countryroads PebbleRocksMixin and PropPebbleRocksMixin).
 */
public final class RoadPebbles {
	private static final Identifier STONE_ROCK = Identifier.fromNamespaceAndPath("jaymospowers", "stone_rock");

	private RoadPebbles() {
	}

	/** One or two loose stone rocks (by {@code seed}), or null if Jaymo's Powers' rock isn't there. */
	public static BlockState rock(int seed) {
		Block block = BuiltInRegistries.BLOCK.getValue(STONE_ROCK);
		if (block == Blocks.AIR) {
			return null;
		}
		BlockState state = block.defaultBlockState();
		Property<?> rocks = block.getStateDefinition().getProperty("rocks");
		if (rocks instanceof IntegerProperty count) {
			state = state.setValue(count, 1 + ((seed >>> 2) & 1));
		}
		return state;
	}

	/** A stone button laid flat on the ground becomes a loose rock; anything else stays as it is. */
	public static BlockState swap(BlockState state, int seed) {
		if (state.is(Blocks.STONE_BUTTON) && state.getValue(ButtonBlock.FACE) == AttachFace.FLOOR) {
			BlockState rock = rock(seed);
			return rock != null ? rock : state;
		}
		return state;
	}
}
