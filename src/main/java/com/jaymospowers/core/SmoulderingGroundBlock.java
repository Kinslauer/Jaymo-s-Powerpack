package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;

/**
 * Smouldering ground: rock a meteor's strike left glowing, the floor and lip of its crater (see {@link BurningGround}). It
 * burns the feet like magma, and a fire on it never burns out (it is in {@code #minecraft:infiniburn_overworld}, as magma
 * is), until it cools: each random tick it loses some heat ({@link #HEAT}), and with none left it is blackstone and its fire
 * goes out. A random tick comes about once a minute on average, so with {@link #COOL_STEPS} steps a patch burns about ten
 * minutes, a few sooner and a few later (Andy, 2026-12-06: "about 10 minutes"). Being a block, it keeps cooling after a
 * restart, so no fire is left burning for good. Mined, it gives blackstone.
 */
public final class SmoulderingGroundBlock extends MagmaBlock {
	// ---- tuning ----
	/** Random ticks a patch takes to cool (one a minute on average at the default random tick speed). */
	public static final int COOL_STEPS = 9;
	/** How brightly it glows. */
	public static final int LIGHT = 5;

	public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, COOL_STEPS - 1);
	public static Block SMOULDERING_GROUND;

	private SmoulderingGroundBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(HEAT, COOL_STEPS - 1));
	}

	public static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("smouldering_ground"));
		SMOULDERING_GROUND = Registry.register(BuiltInRegistries.BLOCK, key, new SmoulderingGroundBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.NETHER)
			.requiresCorrectToolForDrops()
			.strength(0.5F)
			.lightLevel(state -> LIGHT)
			.randomTicks()
			.isValidSpawn((state, level, pos, type) -> type.fireImmune())
			.sound(SoundType.NETHERRACK)
			.setId(key)));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HEAT);
	}

	/** It cools a step; cold, it is blackstone and the fire on it goes out. */
	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int heat = state.getValue(HEAT);
		if (heat > 0) {
			level.setBlock(pos, state.setValue(HEAT, heat - 1), Block.UPDATE_CLIENTS);
			return;
		}
		BlockPos above = pos.above();
		if (level.getBlockState(above).getBlock() instanceof BaseFireBlock) {
			level.removeBlock(above, false);
		}
		level.setBlock(pos, Blocks.BLACKSTONE.defaultBlockState(), Block.UPDATE_ALL);
	}
}
