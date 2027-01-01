package com.jaymoskingdoms.player.skills;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The grave altar (RPG classes patch 6, row K0): the dark altar a fallen Paladin kneels at to take the grave knight's road
 * ({@link GraveKnight#kneel}). There was no Necropolis altar to use (the lich's crypt has a soul urn and a cairn, {@link Necropolis}),
 * so it is a block of its own, made at a crafting table. Used with an empty hand.
 */
public final class GraveAltarBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);

	public GraveAltarBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
			GraveKnight.kneel(sp, server, Vec3.atCenterOf(pos).add(0.0, 0.25, 0.0));
		}
		return InteractionResult.SUCCESS;
	}
}
