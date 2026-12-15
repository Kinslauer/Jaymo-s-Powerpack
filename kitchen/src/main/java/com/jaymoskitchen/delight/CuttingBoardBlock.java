package com.jaymoskitchen.delight;

import com.jaymoskitchen.BlockSfx;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * (Farmer's Delight's cutting board, MIT; its model and art, our own code.) Right-click it with something that can be
 * cut ({@link Chopping}) to lay it on the board, up to {@link #MOST} of the same thing (the whole stack in hand goes on,
 * as much as fits), then right-click with a knife ({@link Delight#KNIVES}: the primitive, bone and iron knives) to cut
 * them all up in one go, the pieces going into your pockets; an empty hand takes them back. Sneak-click it with an empty hand for the prep
 * board and the chopped dishes, as at Cooking for Blockheads' cutting board. A sturdy block (seared bricks) is laid
 * there the same way and split back into the bricks it was built from with a pickaxe ({@link Chopping#split}), so a
 * smeltery builder can take a wall apart again.
 */
public class CuttingBoardBlock extends BaseEntityBlock {
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 1, 15);
	/** Most of one thing that can lie on a board at once (Hands-On Delight's board, picked by Andy). */
	public static final int MOST = 16;

	public CuttingBoardBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HorizontalDirectionalBlock.FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CuttingBoardEntity(pos, state);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof CuttingBoardEntity board)) {
			return InteractionResult.PASS;
		}
		ItemStack lying = board.item();
		if (!lying.isEmpty() && lying.getCount() < MOST && ItemStack.isSameItemSameComponents(lying, held)) {
			// more of the same goes on with it
			if (!level.isClientSide()) {
				int more = Math.min(MOST - lying.getCount(), held.getCount());
				board.setItem(lying.copyWithCount(lying.getCount() + more));
				held.consume(more, player);
				level.playSound(null, pos, BlockSfx.place(SoundEvents.WOOD), SoundSource.BLOCKS, 0.8F, 1.1F);
			}
			return InteractionResult.SUCCESS;
		}
		if (!lying.isEmpty()) {
			boolean splits = !Chopping.split(lying).isEmpty();
			if (splits ? !held.is(ItemTags.PICKAXES) : !held.is(Delight.KNIVES)) {
				return InteractionResult.TRY_WITH_EMPTY_HAND;
			}
			if (level instanceof ServerLevel server) {
				cut(server, pos, board, player, hand, held);
			}
			return InteractionResult.SUCCESS;
		}
		if (held.is(Delight.KNIVES) || (Chopping.cut(held).isEmpty() && Chopping.split(held).isEmpty())) {
			if (!held.isEmpty() && !held.is(Delight.KNIVES) && !level.isClientSide()) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.board.cant_cut"));
			}
			return held.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			int count = Math.min(MOST, held.getCount());
			board.setItem(held.copyWithCount(count));
			held.consume(count, player);
			level.playSound(null, pos, BlockSfx.place(SoundEvents.WOOD), SoundSource.BLOCKS, 0.8F, 1.0F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof CuttingBoardEntity board)) {
			return InteractionResult.PASS;
		}
		if (board.item().isEmpty()) {
			ItemStack held = player.getMainHandItem();
			if (!level.isClientSide() && (held.isEmpty() || held.is(Delight.KNIVES))) {
				// an empty board: say what goes on it first
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.station.board_empty").withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			return InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			ItemStack taken = board.take();
			if (!player.getInventory().add(taken)) {
				Block.popResource(level, pos.above(), taken);
			}
		}
		return InteractionResult.SUCCESS;
	}

	private static void cut(ServerLevel level, BlockPos pos, CuttingBoardEntity board, Player player, InteractionHand hand, ItemStack tool) {
		ItemStack lying = board.item();
		ItemStack one = lying.copyWithCount(1);
		List<ItemStack> pieces = tool.is(ItemTags.PICKAXES) ? Chopping.split(one) : Chopping.cut(one);
		if (pieces.isEmpty()) {
			// (laid there before a recipe changed) hand it back
			Block.popResourceFromFace(level, pos, Direction.UP, board.take());
			return;
		}
		int count = lying.getCount();
		board.take();
		// every one on the board is cut in the one go, and the pieces go into the cook's pockets
		for (int i = 0; i < count; i++) {
			for (ItemStack piece : i == 0 ? pieces : (tool.is(ItemTags.PICKAXES) ? Chopping.split(one) : Chopping.cut(one))) {
				if (!player.getInventory().add(piece)) {
					Block.popResourceFromFace(level, pos, Direction.UP, piece);
				}
			}
		}
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, lying.getItem()), pos.getX() + 0.5, pos.getY() + 0.15, pos.getZ() + 0.5,
			8, 0.15, 0.05, 0.15, 0.05);
		level.playSound(null, pos, tool.is(ItemTags.PICKAXES) ? BlockSfx.breakOf(SoundEvents.STONE) : SoundEvents.AXE_STRIP.value(),
			SoundSource.BLOCKS, 0.7F, 1.4F);
		tool.hurtAndBreak(count, player, hand);
	}
}
