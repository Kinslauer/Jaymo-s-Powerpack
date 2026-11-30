package com.jaymoskingdoms;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;

/**
 * A log burnt to coal (Andy, 2026-11-30: burning trees "can burn on the ground and instead of disappearing they should
 * turn to coal"): black as a block of coal, burns no more, and gives one coal. It's one of the game's logs, so a fallen
 * tree of it ({@link FallingTree}, {@link SettledTrees}) is chopped, shoved and settled as one of wood is.
 */
public final class CharredLog {
	public static Block BLOCK;

	private CharredLog() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("charred_log"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new RotatedPillarBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_BLACK)
			.strength(1.5F)
			.sound(SoundType.WOOD)
			.setId(key)));
	}

	/** What {@code log} burns to: charred, its grain the same way. */
	static BlockState of(BlockState log) {
		BlockState charred = BLOCK.defaultBlockState();
		return log.hasProperty(BlockStateProperties.AXIS)
			? charred.setValue(BlockStateProperties.AXIS, log.getValue(BlockStateProperties.AXIS)) : charred;
	}
}
