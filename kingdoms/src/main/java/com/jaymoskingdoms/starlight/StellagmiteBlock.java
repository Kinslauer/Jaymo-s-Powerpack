package com.jaymoskingdoms.starlight;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Upstream's stellagmite, the pale stone of the caves' spires, and its slab, stairs and wall: each turns molten (glowing, and
 * hot to stand on) beside lava or when lit (with flint and steel, a fire charge, blaze rod or powder or a thermal springstone
 * ingot), and cools again beside water. Each kind is paired with its molten kind by {@link #pair}.
 */
public class StellagmiteBlock extends Block {
	private static final Map<Block, Block> MOLTEN = new HashMap<>(), COOLED = new HashMap<>();
	/** What a molten stellagmite does to one standing on it (as a magma block). */
	static final float BURN = 1.0F;

	public StellagmiteBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	/** Pairs a stellagmite block with its molten kind. */
	static void pair(Block cool, Block molten) {
		MOLTEN.put(cool, molten);
		COOLED.put(molten, cool);
	}

	private static boolean beside(BlockState state, LevelReader level, BlockPos pos, TagKey<Fluid> fluid) {
		if (state.getFluidState().is(fluid)) {
			return true;
		}
		for (Direction d : Direction.values()) {
			if (level.getFluidState(pos.relative(d)).is(fluid)) {
				return true;
			}
		}
		return false;
	}

	/** Molten beside lava, cooled beside water, else as it is. */
	static BlockState settle(BlockState state, LevelReader level, BlockPos pos) {
		if (state == null) {
			return null;
		}
		Block to = beside(state, level, pos, FluidTags.LAVA) ? MOLTEN.get(state.getBlock())
			: beside(state, level, pos, FluidTags.WATER) ? COOLED.get(state.getBlock()) : null;
		return to == null ? state : to.withPropertiesOf(state);
	}

	static InteractionResult light(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
		Block molten = MOLTEN.get(state.getBlock());
		if (molten == null || !held.is(Starlight.STELLAGMITE_IGNITERS)
			|| beside(state, level, pos, FluidTags.WATER) && !beside(state, level, pos, FluidTags.LAVA)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		level.playSound(player, pos, held.isDamageableItem() ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS,
			1.0F, 0.8F + level.getRandom().nextFloat() * 0.4F);
		if (level instanceof ServerLevel) {
			if (held.isDamageableItem()) {
				held.hurtAndBreak(1, player, hand);
			} else {
				held.consume(1, player);
			}
			level.setBlockAndUpdate(pos, molten.withPropertiesOf(state));
		}
		return InteractionResult.SUCCESS;
	}

	static void scorch(Level level, Block block, Entity entity) {
		if (level instanceof ServerLevel server && COOLED.containsKey(block) && !entity.isSteppingCarefully() && entity instanceof LivingEntity) {
			entity.hurtServer(server, server.damageSources().hotFloor(), BURN);
		}
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return settle(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		return settle(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		return light(held, state, level, pos, player, hand);
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		scorch(level, this, entity);
		super.stepOn(level, pos, state, entity);
	}

	/** The stellagmite slab. */
	public static class Slab extends SlabBlock {
		public Slab(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return settle(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighbor, RandomSource random) {
			return settle(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			return light(held, state, level, pos, player, hand);
		}

		@Override
		public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
			scorch(level, this, entity);
			super.stepOn(level, pos, state, entity);
		}
	}

	/** The stellagmite stairs. */
	public static class Stairs extends StairBlock {
		public Stairs(BlockState base, BlockBehaviour.Properties properties) {
			super(base, properties);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return settle(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighbor, RandomSource random) {
			return settle(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			return light(held, state, level, pos, player, hand);
		}

		@Override
		public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
			scorch(level, this, entity);
			super.stepOn(level, pos, state, entity);
		}
	}

	/** The stellagmite wall. */
	public static class Wall extends WallBlock {
		public Wall(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return settle(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighbor, RandomSource random) {
			return settle(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			return light(held, state, level, pos, player, hand);
		}

		@Override
		public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
			scorch(level, this, entity);
			super.stepOn(level, pos, state, entity);
		}
	}
}
