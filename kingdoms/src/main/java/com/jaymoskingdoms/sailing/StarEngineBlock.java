package com.jaymoskingdoms.sailing;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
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
	/** Whether a Waydial drive of Jaymo's Powers' is wired into it ({@link StarShips#dial}): used on it to fit, sneak with an empty hand to take it out. */
	public static final BooleanProperty DIAL = BooleanProperty.create("dial");
	private static final Identifier DRIVE = Identifier.fromNamespaceAndPath("jaymospowers", "pod_module_waydial_drive");

	public StarEngineBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FUEL, 0).setValue(DIAL, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, FUEL, DIAL);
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
		if (drive(stack)) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer by) {
				BlockState wired = wire(stack, state, by);
				if (wired != null) {
					server.setBlockAndUpdate(pos, wired);
				}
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
			if (loosens(state, server)) {
				level.setBlockAndUpdate(pos, state.setValue(DIAL, false));
				unwire(server);
			} else {
				told(server, state);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void usedAboard(Ship ship, int piece, BlockState state, ServerPlayer player) {
		if (drive(player.getMainHandItem())) {
			BlockState wired = wire(player.getMainHandItem(), state, player);
			if (wired != null) {
				ship.setPiece(piece, wired);
			}
			return;
		}
		if (loosens(state, player)) {
			ship.setPiece(piece, state.setValue(DIAL, false));
			unwire(player);
			return;
		}
		BlockState filled = StarShips.worth(player.getMainHandItem()) > 0 ? fill(player.getMainHandItem(), state, player) : null;
		if (filled != null) {
			ship.setPiece(piece, filled);
			ship.level().playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6F, 0.7F);
		}
		told(player, filled == null ? state : filled);
	}

	private static boolean drive(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(DRIVE);
	}

	/** A Waydial drive out of {@code stack} is wired in: the engine with it, or null when it has one. */
	private static @Nullable BlockState wire(ItemStack stack, BlockState state, ServerPlayer player) {
		if (state.getValue(DIAL)) {
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.dial_has"));
			return null;
		}
		stack.consume(1, player);
		player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.5F, 1.3F);
		player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.dial_in"));
		return state.setValue(DIAL, true);
	}

	private static boolean loosens(BlockState state, ServerPlayer player) {
		return state.getValue(DIAL) && player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
	}

	/** The drive that was in it goes to {@code player}. */
	private static void unwire(ServerPlayer player) {
		BuiltInRegistries.ITEM.getOptional(DRIVE).ifPresent(item -> player.getInventory().placeItemBackInInventory(new ItemStack(item), Prediction.SERVER_ONLY));
		player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.5F, 0.8F);
		player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.dial_out"));
	}

	/** Broken, the drive in it comes out beside it. */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		List<ItemStack> drops = super.getDrops(state, params);
		if (state.getValue(DIAL) && !drops.isEmpty()) {
			drops = new ArrayList<>(drops);
			drops.add(new ItemStack(BuiltInRegistries.ITEM.getOptional(DRIVE).orElse(Items.AIR)));
		}
		return drops;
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
