package com.jaymoskingdoms.player.skills;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The carving stone (RPG classes patch 6, rows K2 and K11): a grave knight with a sword or axe (or a piece of grave plate) in hand
 * and their path's runes in the other hand uses it, and the runes are fused in ({@link GraveArms#carve}). Anything else in hand
 * goes on as the block would without it.
 */
public final class CarvingStoneBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 10, 15);

	public CarvingStoneBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !GraveArms.carvable(held) || GraveArms.runePath(player.getOffhandItem()) == null) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
			GraveArms.carve(sp, server, pos);
		}
		return InteractionResult.SUCCESS;
	}
}
