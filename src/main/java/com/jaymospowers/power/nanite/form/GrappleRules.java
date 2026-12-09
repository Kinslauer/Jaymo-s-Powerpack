package com.jaymospowers.power.nanite.form;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The grapple arm: right-click a far block with an empty hand and your arm shoots out as a strand of
 * cubes, grabs the spot, and reels you in. These rules run wherever the player's movement is worked out
 * (your own game, for your own player), through {@code PlayerMixin}.
 *
 * Where it pulls you depends on what it grabbed:
 *  - the top of a block: onto that spot
 *  - the side of a block with open space above it (a ledge, the top of a cliff): up and over the edge, onto the top
 *  - the side of a block in the middle of a wall: up against the wall, hands at the spot (and the wall
 *    climber takes over, if it's on)
 *  - the underside of a block: up under it (then you drop)
 *
 * The pull is quick (20 blocks a second at most) and slows down for the last couple of blocks, so you
 * arrive instead of slamming in. You can't fall while it pulls, so there's no fall damage from it.
 */
public final class GrappleRules {
	private GrappleRules() {
	}

	/** How far the arm reaches (blocks). */
	public static final double RANGE = 32.0;
	/** How long the arm takes to reach out and grab (ticks) before it starts to pull. */
	public static final int SHOOT = 3;
	/** Top pulling speed (blocks per tick): 20 blocks a second. */
	public static final double REEL = 1.0;
	/** How quickly the speed follows the pull: the share of the difference made up each tick. */
	private static final double FOLLOW = 0.3;
	/** It lets go on its own after this long (ticks), in case something got in the way. */
	public static final int TIMEOUT = 80;
	/** Close enough to where it was pulling you (blocks): you've arrived. */
	public static final double ARRIVE = 0.7;

	/**
	 * Your own game's side (your own player only): the hold you've just let go of, so the pull stops at once
	 * instead of a moment later when the world answers, and the hold you've arrived at a wall with, so you
	 * hang there until the world says what happens next.
	 */
	public static long releasedStart = Long.MIN_VALUE;
	public static long hangingStart = Long.MIN_VALUE;

	/** Where this player's grapple arm has hold, if it has hold of anything right now. */
	public static @Nullable GrappleHold hold(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		if (state.form() != NanoForm.GRAPPLE || !state.feature(NanoFeatures.GRAPPLE) || player.isSpectator() || player.isPassenger()) {
			return null;
		}
		return state.grapple().orElse(null);
	}

	/** Is this player being reeled in (or reaching out to grab) right now? */
	public static boolean grappling(final Player player) {
		return hold(player) != null;
	}

	/** How long ago the arm was fired (ticks, the world's clock). */
	public static long elapsed(final Player player, final GrappleHold hold) {
		return player.level().getGameTime() - hold.start();
	}

	/** Can you stand in this block (nothing to bump into)? */
	private static boolean open(final Level level, final BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** Did it grab the side of a block with room to stand on top (a ledge, the top of a cliff)? */
	public static boolean ledge(final Level level, final GrappleHold hold) {
		return hold.face().getAxis().isHorizontal() && open(level, hold.block().above()) && open(level, hold.block().above(2));
	}

	/** Did it grab a wall (the side of a block with more wall above it)? */
	public static boolean wall(final Level level, final GrappleHold hold) {
		return hold.face().getAxis().isHorizontal() && !ledge(level, hold);
	}

	/** Where your feet are being pulled to. */
	public static Vec3 target(final Level level, final GrappleHold hold) {
		final Vec3 p = hold.point();
		final Direction face = hold.face();
		if (face == Direction.UP) {
			return p.add(0.0, 0.02, 0.0);
		}
		if (face == Direction.DOWN) {
			return p.add(0.0, -1.95, 0.0);
		}
		final double nx = face.getStepX();
		final double nz = face.getStepZ();
		if (ledge(level, hold)) {
			// up and over the edge: feet onto the top of the block, a little way in
			return new Vec3(p.x - nx * 0.55, hold.block().getY() + 1.02, p.z - nz * 0.55);
		}
		// up against the wall, hands at the spot it grabbed (aimed a little into the wall, so you end up touching it)
		return new Vec3(p.x + nx * 0.2, p.y - 1.3, p.z + nz * 0.2);
	}

	/** How far you still are from where you're being pulled (blocks). */
	public static double distance(final Player player, final GrappleHold hold) {
		return target(player.level(), hold).distanceTo(player.position());
	}

	/** One tick of the pull: toward the target, slowing down over the last couple of blocks, eased from the speed you have ({@code now}). */
	public static Vec3 pull(final Player player, final GrappleHold hold, final Vec3 now) {
		final Vec3 toward = target(player.level(), hold).subtract(player.position());
		final double distance = toward.length();
		if (distance < 1.0E-4) {
			return now.scale(1.0 - FOLLOW);
		}
		final double speed = Math.min(REEL, 0.18 + distance * 0.3);
		final Vec3 want = toward.scale(speed / distance);
		return now.add(want.subtract(now).scale(FOLLOW));
	}

	/**
	 * This tick's movement while grappling (for {@code PlayerMixin}), or null to move the normal way: nothing
	 * has hold, the arm is still reaching out, or (in your own game) you've already let go.
	 */
	public static @Nullable Vec3 travel(final Player player) {
		final GrappleHold hold = hold(player);
		if (hold == null) {
			return null;
		}
		if (player.level().isClientSide()) {
			if (releasedStart == hold.start()) {
				return null;
			}
			if (hangingStart == hold.start()) {
				return Vec3.ZERO;
			}
		}
		if (elapsed(player, hold) < SHOOT) {
			return null;
		}
		return pull(player, hold, player.getDeltaMovement());
	}

	/** Have you got there (close enough, or standing on the top it pulled you onto, or up against the wall or ceiling)? */
	public static boolean arrived(final Player player, final GrappleHold hold) {
		final Level level = player.level();
		final Vec3 target = target(level, hold);
		final double distance = target.distanceTo(player.position());
		if (wall(level, hold)) {
			// only once you're touching the wall (so the wall climber can take hold)
			return player.horizontalCollision && distance < 1.6 || distance < 0.3;
		}
		if (hold.face() == Direction.UP || ledge(level, hold)) {
			// onto the top: not there until your feet are up level with it (in leaves, which you can slip into, being
			// close isn't being on top yet: let go there, and you'd sink into them)
			if (player.getY() < target.y - 0.3) {
				return false;
			}
			final double flat = Math.hypot(target.x - player.getX(), target.z - player.getZ());
			return distance < ARRIVE || player.onGround() && flat < 1.2;
		}
		if (distance < ARRIVE) {
			return true;
		}
		if (hold.face() == Direction.DOWN) {
			return player.verticalCollision && player.getDeltaMovement().y >= 0.0 && distance < 1.6;
		}
		return player.horizontalCollision && distance < 1.6;
	}
}
