package com.jaymospowers.rig;

import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The Rig stand (Black Panther port, row E2; idea from the Black Panther Mod's armour gantry, Riley, CC0 1.0,
 * {@code licenses/black-panther-mod/}): a plate and a spine that hold a Rig and show it, standing, the way it faces. It
 * never builds or mends anything: the Forge does that. With a free hand:
 * <ul>
 * <li>an empty stand takes every Rig piece you wear and racks it;</li>
 * <li>a stand with a suit on it puts each piece on you whose place you have free, and keeps the rest;</li>
 * <li>Sneak: what you wear and what it holds trade places, piece for piece (a slot holding other armour is left alone).</li>
 * </ul>
 * Broken, it drops what it holds.
 */
public class RigStandBlock extends HorizontalDirectionalBlock implements EntityBlock {
	/** The plate it stands on, for walking into. */
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 3, 15);

	public RigStandBlock(Block.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	/** The suit on it faces whoever set it down. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RigStandEntity(pos, state);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof RigStandEntity stand) {
			work(server, stand, pos);
		}
		return InteractionResult.SUCCESS;
	}

	private static void work(ServerPlayer player, RigStandEntity stand, BlockPos pos) {
		boolean empty = stand.isEmpty();
		int moved = 0;
		String message;
		if (player.isShiftKeyDown()) {
			for (Rig.Piece piece : Rig.Piece.values()) {
				ItemStack worn = player.getItemBySlot(piece.slot);
				ItemStack racked = stand.get(piece);
				boolean wornRig = Rig.wears(player, piece);
				if (!worn.isEmpty() && !wornRig || worn.isEmpty() && racked.isEmpty()) {
					continue;
				}
				player.setItemSlot(piece.slot, racked);
				stand.set(piece, worn);
				moved++;
			}
			message = "message.jaymospowers.rig_stand.swapped";
		} else if (empty) {
			for (Rig.Piece piece : Rig.Piece.values()) {
				if (Rig.wears(player, piece)) {
					stand.set(piece, player.getItemBySlot(piece.slot));
					player.setItemSlot(piece.slot, ItemStack.EMPTY);
					moved++;
				}
			}
			message = moved == 0 ? "message.jaymospowers.rig_stand.none_worn" : "message.jaymospowers.rig_stand.racked";
		} else {
			for (Rig.Piece piece : Rig.Piece.values()) {
				ItemStack racked = stand.get(piece);
				if (!racked.isEmpty() && player.getItemBySlot(piece.slot).isEmpty()) {
					player.setItemSlot(piece.slot, racked);
					stand.set(piece, ItemStack.EMPTY);
					moved++;
				}
			}
			message = moved == 0 ? "message.jaymospowers.rig_stand.slots_full" : "message.jaymospowers.rig_stand.suited";
		}
		player.sendOverlayMessage(Component.translatable(message));
		if (moved == 0) {
			return;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.BLOCKS, 1.0F, 0.9F);
		level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.5F, 1.4F);
		MagicFx.ring(level, Vec3.atBottomCenterOf(pos).add(0.0, 0.2, 0.0), null, 0.7F, RigForgeBlock.FX_COLOR, 10);
	}
}
