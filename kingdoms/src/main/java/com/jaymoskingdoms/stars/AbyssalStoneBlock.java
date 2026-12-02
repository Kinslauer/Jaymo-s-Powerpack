package com.jaymoskingdoms.stars;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Abyssal stone, the Void Sovereign's island over the End's void ({@code worldgen/structure/void_island}): it cracks under a
 * player's feet, a crack at a time, and crumbles away ({@link CrumbledStoneBlock}), coming back a minute later. Those mining
 * the void essence in it have to keep moving. The Sovereign's collapse and its Unmaking crack it too
 * ({@link #crack}). Ported from Celestial Ascent's {@code AbyssalStoneBlock} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}).
 */
public class AbyssalStoneBlock extends Block {
	public static final IntegerProperty CRACK = IntegerProperty.create("crack", 0, 3);
	/** Ticks between cracks: high up, and lower down (the island hangs low over the void). */
	static final int HIGH_TICKS = 40, LOW_TICKS = 24;

	public AbyssalStoneBlock(Block.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(CRACK, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(CRACK);
	}

	static int crackTicks(int y) {
		return y > 64 ? HIGH_TICKS : LOW_TICKS;
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		if (!level.isClientSide() && entity instanceof Player p && !p.isCreative() && !p.isSpectator() && state.getValue(CRACK) == 0
			&& !level.getBlockTicks().hasScheduledTick(pos, this)) {
			level.scheduleTick(pos, this, crackTicks(pos.getY()));
		}
		super.stepOn(level, pos, state, entity);
	}

	/** Starts this block crumbling in {@code delay} ticks, if it is abyssal stone. */
	public static void crack(ServerLevel level, BlockPos pos, int delay) {
		if (level.getBlockState(pos).getBlock() instanceof AbyssalStoneBlock b && !level.getBlockTicks().hasScheduledTick(pos, b)) {
			level.scheduleTick(pos, b, Math.max(1, delay));
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int c = state.getValue(CRACK);
		if (c < 3) {
			level.setBlockAndUpdate(pos, state.setValue(CRACK, c + 1));
			level.playSound(null, pos, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 0.6F, 0.6F + c * 0.2F);
			level.scheduleTick(pos, this, crackTicks(pos.getY()));
			return;
		}
		level.setBlockAndUpdate(pos, Stars.CRUMBLED_ABYSSAL_STONE.defaultBlockState());
		level.scheduleTick(pos, Stars.CRUMBLED_ABYSSAL_STONE, CrumbledStoneBlock.REFORM_TICKS);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, this.defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.5,
			pos.getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.1);
		level.playSound(null, pos, SoundEvents.DEEPSLATE_BRICKS_BREAK, SoundSource.BLOCKS, 1.0F, 0.5F);
	}
}
