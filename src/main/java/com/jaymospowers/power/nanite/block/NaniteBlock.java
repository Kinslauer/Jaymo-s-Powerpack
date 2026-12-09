package com.jaymospowers.power.nanite.block;

import com.jaymospowers.power.nanite.server.NanoServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The solid part of a nanite shield wall (and, later, a bridge): an invisible block that things bump into.
 * What you see is the player's own cubes, drawn by the cube cloud. The world places these and takes them
 * away again; each one checks now and then that a player is still holding it up, and goes away if not
 * (so none are ever left behind, even after a crash).
 */
public class NaniteBlock extends Block {
	/** How often each block checks it's still held up (ticks). */
	private static final int CHECK = 10;

	public NaniteBlock(final Properties properties) {
		super(properties);
	}

	@Override
	protected RenderShape getRenderShape(final BlockState state) {
		return RenderShape.INVISIBLE;
	}

	/** Nothing to aim at: no outline, and clicks go to whatever is behind. */
	@Override
	protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		return Shapes.empty();
	}

	/** But solid: mobs, players and arrows stop at it. */
	@Override
	protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		return Shapes.block();
	}

	@Override
	protected boolean propagatesSkylightDown(final BlockState state) {
		return true;
	}

	@Override
	protected float getShadeBrightness(final BlockState state, final BlockGetter level, final BlockPos pos) {
		return 1.0F;
	}

	/** A shot that hits a shield wall soaks into its owner's kinetic charge. */
	@Override
	protected void onProjectileHit(final Level level, final BlockState state, final net.minecraft.world.phys.BlockHitResult hit,
		final net.minecraft.world.entity.projectile.Projectile projectile) {
		if (level instanceof ServerLevel server) {
			NanoServer.wallShot(server, hit.getBlockPos(), projectile);
		}
	}

	@Override
	protected void onPlace(final BlockState state, final Level level, final BlockPos pos, final BlockState oldState, final boolean movedByPiston) {
		level.scheduleTick(pos, this, CHECK);
	}

	@Override
	protected void tick(final BlockState state, final ServerLevel level, final BlockPos pos, final RandomSource random) {
		if (NanoServer.holdsUp(level, pos)) {
			level.scheduleTick(pos, this, CHECK);
		} else {
			level.removeBlock(pos, false);
		}
	}
}
