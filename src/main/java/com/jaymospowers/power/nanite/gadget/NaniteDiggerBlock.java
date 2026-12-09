package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The Nanite Digger: placed facing the way you look (the way it will dig), filled with Seed Nanites (each one digs a
 * tunnel three wide and three tall three blocks further), then started with an empty hand or a redstone signal. Its
 * nanites pour into the blocks ahead, nearest first, like a wave: each block turns into nanites, then dissolves into the
 * air and drops what it's made of (see NaniteDiggerBlockEntity).
 */
public class NaniteDiggerBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
	/** Digging now (its face glows). */
	public static final BooleanProperty RUNNING = BooleanProperty.create("running");
	/** Powered last time it looked (so a redstone signal starts it once, when it comes on). */
	public static final BooleanProperty TRIGGERED = BlockStateProperties.TRIGGERED;

	public NaniteDiggerBlock(final Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(RUNNING, false).setValue(TRIGGERED, false));
	}

	@Override
	protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, RUNNING, TRIGGERED);
	}

	/** It faces the way you look: that's the way it digs. */
	@Override
	public BlockState getStateForPlacement(final BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getNearestLookingDirection());
	}

	@Override
	protected BlockState rotate(final BlockState state, final Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(final BlockState state, final Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
		return new NaniteDiggerBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(final Level level, final BlockState state, final BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, Gadgets.NANITE_DIGGER_ENTITY, NaniteDiggerBlockEntity::serverTick);
	}

	@Override
	public void setPlacedBy(final Level level, final BlockPos pos, final BlockState state, final @Nullable LivingEntity placer, final ItemStack stack) {
		if (placer instanceof Player player && level.getBlockEntity(pos) instanceof NaniteDiggerBlockEntity digger) {
			digger.setOwner(player.getUUID());
		}
	}

	/** Seed Nanites go in (one at a time, or all that fit if you crouch). */
	@Override
	protected InteractionResult useItemOn(final ItemStack stack, final BlockState state, final Level level, final BlockPos pos, final Player player,
		final InteractionHand hand, final BlockHitResult hit) {
		if (!stack.is(NanoItems.SEED_NANITES)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof NaniteDiggerBlockEntity digger) {
			digger.fill(server, player, stack, hand);
		}
		return InteractionResult.SUCCESS;
	}

	/** An empty hand starts it. */
	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		// (only a really empty hand: holding a block, you're placing it next to the digger)
		if (!player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof NaniteDiggerBlockEntity digger) {
			digger.start(server, player);
		}
		return InteractionResult.SUCCESS;
	}

	/** A redstone signal coming on starts it too. */
	@Override
	protected void neighborChanged(final BlockState state, final Level level, final BlockPos pos, final Block block, final @Nullable Orientation orientation,
		final boolean movedByPiston) {
		final boolean powered = level.hasNeighborSignal(pos);
		if (powered == state.getValue(TRIGGERED)) {
			return;
		}
		level.setBlock(pos, state.setValue(TRIGGERED, powered), Block.UPDATE_CLIENTS);
		if (powered && level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof NaniteDiggerBlockEntity digger) {
			digger.start(server, null);
		}
	}
}
