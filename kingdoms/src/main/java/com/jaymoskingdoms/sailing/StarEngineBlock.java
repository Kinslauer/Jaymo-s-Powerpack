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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * A star engine of the Tinkerer's (Andy's pick: "Build your own hull round a star engine"): any hull with one built into it
 * lifts off the ground and flies ({@link Ship}'s star flight), up through the top of the sky and out into deep space, where
 * Jaymo's Powers flies her ({@code pod.Wayfarers}). Its tank ({@link #FUEL}) takes whatever a pod's does; only the boost and the
 * jump out there burn any.
 */
public final class StarEngineBlock extends Block implements DeckUse {
	/** What its tank holds. */
	public static final int TANK = 15;
	public static final IntegerProperty FUEL = IntegerProperty.create("fuel", 0, TANK);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

	public StarEngineBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FUEL, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, FUEL);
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
		if (stack.is(Sailing.WAYFARER_PLANS)) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer by) {
				StarDesigns.raise(server, pos, by);
			}
			return InteractionResult.SUCCESS;
		}
		if (StarShips.worth(stack) <= 0) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server) {
			BlockState filled = fill(stack, state, player);
			if (filled != null) {
				server.setBlockAndUpdate(pos, filled);
				server.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6F, 0.7F);
			}
			told((ServerPlayer)player, filled == null ? state : filled);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			told(server, state);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void usedAboard(Ship ship, int piece, BlockState state, ServerPlayer player) {
		BlockState filled = StarShips.worth(player.getMainHandItem()) > 0 ? fill(player.getMainHandItem(), state, player) : null;
		if (filled != null) {
			ship.setPiece(piece, filled);
			ship.level().playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6F, 0.7F);
		}
		told(player, filled == null ? state : filled);
	}

	/** One of {@code stack} into the tank: the engine with it in, or null when there is no room for it. */
	private static @Nullable BlockState fill(ItemStack stack, BlockState state, Player player) {
		int now = state.getValue(FUEL);
		if (now >= TANK) {
			return null;
		}
		int next = Math.min(TANK, now + StarShips.worth(stack));
		stack.consume(1, player);
		return state.setValue(FUEL, next);
	}

	private static void told(ServerPlayer player, BlockState state) {
		int fuel = state.getValue(FUEL);
		player.sendOverlayMessage(Component.translatable(fuel >= TANK ? "ship.jaymoskingdoms.star.full" : "ship.jaymoskingdoms.star.tank", fuel, TANK));
	}
}
