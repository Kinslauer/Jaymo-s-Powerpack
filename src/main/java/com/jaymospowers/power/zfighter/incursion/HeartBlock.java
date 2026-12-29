package com.jaymospowers.power.zfighter.incursion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The heart of a falling world, over its broken city's square ({@link Landing}). While its champions live it is sealed and
 * nothing breaks it. Open, it can be broken, which breaks its world, or stilled, by hand and slowly, which sends its world back
 * with its people on it.
 */
final class HeartBlock extends Block {
	static final BooleanProperty SEALED = BooleanProperty.create("sealed");

	HeartBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(SEALED, true));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SEALED);
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return state.getValue(SEALED) ? 0.0F : super.getDestroyProgress(state, player, level, pos);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.is(WorldBomb.ITEM)) {
			if (player instanceof ServerPlayer user) {
				return WorldBomb.tryUse(user, stack) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
			}
			return InteractionResult.SUCCESS;
		}
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer hand) {
			Landing.touched(hand, state.getValue(SEALED));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		for (int i = 0; i < (state.getValue(SEALED) ? 1 : 4); i++) {
			level.addParticle(random.nextBoolean() ? ParticleTypes.FLAME : ParticleTypes.LAVA, pos.getX() + random.nextDouble() * 1.4 - 0.2,
				pos.getY() + random.nextDouble() * 1.4 - 0.2, pos.getZ() + random.nextDouble() * 1.4 - 0.2, 0.0, 0.02, 0.0);
		}
	}
}
