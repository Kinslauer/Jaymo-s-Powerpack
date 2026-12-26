package com.jaymoskingdoms.sailing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A hatch with an escape pod behind it (Andy's pick: "When the Wayfarer is lost, run for a pod and get out with what you're
 * carrying"). Used out in deep space it throws whoever used it clear in a pod that flies itself to the nearest world. One pod to a
 * hatch: a block of iron puts another in.
 */
public final class EscapeHatchBlock extends Block implements DeckUse {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** Whether its pod has gone. */
	public static final BooleanProperty SPENT = BooleanProperty.create("spent");

	public EscapeHatchBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SPENT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SPENT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!state.getValue(SPENT) || !stack.is(Items.IRON_BLOCK)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server) {
			stack.consume(1, player);
			server.setBlockAndUpdate(pos, state.setValue(SPENT, false));
			server.playSound(null, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			server.sendOverlayMessage(Component.translatable(state.getValue(SPENT) ? "ship.jaymoskingdoms.star.hatch_spent" : "ship.jaymoskingdoms.star.hatch_ready"));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void usedAboard(Ship ship, int piece, BlockState state, ServerPlayer player) {
		if (state.getValue(SPENT)) {
			ItemStack held = player.getMainHandItem();
			if (held.is(Items.IRON_BLOCK)) {
				held.consume(1, player);
				ship.setPiece(piece, state.setValue(SPENT, false));
				ship.level().playSound(null, player.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
			} else {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.hatch_spent"));
			}
			return;
		}
		if (!StarShips.deep(ship.level())) {
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.hatch_ready"));
			return;
		}
		StarShips.letGo(player);
		if (Boolean.TRUE.equals(StarShips.powers("pod.Wayfarers", "bail", new Class<?>[] {ServerPlayer.class, Entity.class}, false, player, ship))) {
			ship.setPiece(piece, state.setValue(SPENT, true));
		}
	}
}
