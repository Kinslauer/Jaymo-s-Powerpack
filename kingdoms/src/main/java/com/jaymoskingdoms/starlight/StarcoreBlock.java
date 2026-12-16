package com.jaymoskingdoms.starlight;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * A block of starcore, as upstream: like a sponge for lava, it drinks the lava around it (up to {@link #DRINK} blocks of
 * it, {@link #REACH} blocks away) and turns to a blazing starcore block. A blazing block put out by water goes back to
 * starcore; struck with a pickaxe it breaks open into a starcore light ({@link Blazing}).
 */
public class StarcoreBlock extends Block {
	/** How far the lava it drinks may be, and how much it drinks, as a sponge's water. */
	static final int REACH = 6, DRINK = 64;

	public StarcoreBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!old.is(state.getBlock())) {
			this.drink(level, pos);
		}
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
		this.drink(level, pos);
		super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
	}

	private void drink(Level level, BlockPos pos) {
		if (level.isClientSide()) {
			return;
		}
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		open.add(pos);
		seen.add(pos);
		int drunk = 0;
		while (!open.isEmpty() && drunk < DRINK) {
			BlockPos at = open.poll();
			for (Direction side : Direction.values()) {
				BlockPos next = at.relative(side);
				if (next.distManhattan(pos) > REACH || !seen.add(next) || !level.getFluidState(next).is(FluidTags.LAVA)) {
					continue;
				}
				if (level.getBlockState(next).getBlock() instanceof LiquidBlock) {
					level.setBlock(next, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
				drunk++;
				open.add(next);
			}
		}
		if (drunk > 0) {
			level.setBlock(pos, Starlight.BLAZING_STARCORE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** A blazing starcore block: water beside it puts it out (back to starcore); a pickaxe breaks it open into a starcore light. */
	public static final class Blazing extends Block {
		public Blazing(Properties properties) {
			super(properties);
		}

		@Override
		public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
			BlockState state = super.getStateForPlacement(context);
			return state != null && wet(context.getLevel(), context.getClickedPos()) ? Starlight.STARCORE_BLOCK.defaultBlockState() : state;
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
			BlockState next = super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
			return wet(level, pos) ? Starlight.STARCORE_BLOCK.defaultBlockState() : next;
		}

		private static boolean wet(BlockGetter level, BlockPos pos) {
			for (Direction side : Direction.values()) {
				if (level.getFluidState(pos.relative(side)).is(FluidTags.WATER)) {
					return true;
				}
			}
			return false;
		}

		@Override
		protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			if (!stack.is(ItemTags.PICKAXES)) {
				return InteractionResult.TRY_WITH_EMPTY_HAND;
			}
			if (!level.isClientSide()) {
				level.destroyBlock(pos, false);
				level.setBlockAndUpdate(pos, Starlight.STARCORE_LIGHT.defaultBlockState());
				stack.hurtAndBreak(1, player, hand);
			}
			return InteractionResult.SUCCESS;
		}
	}
}
