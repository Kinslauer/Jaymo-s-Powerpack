package com.jaymospowers.power.nanite.form;

import com.jaymospowers.core.TeamTime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Suit to suit (Andy's nanite picks t1 and t2): the rules for playing with friends, the same on both sides (your game uses them to know what
 * the crouch and suit keys will do, the world to do it).
 *
 * <p>Sharing energy: crouch and press the suit key with empty hands, looking at someone with nanites in them within 8
 * blocks, and a stream of your cubes flows across to them: 10 energy a second out of your bar, 8 into theirs (a fifth is
 * lost on the way, so passing energy back and forth only ever loses some). It stops when you press it again, move more
 * than 8 blocks apart or out of sight, their bar is full, or yours is down to 10. While you give, your own bar doesn't
 * refill. Where powers are free (creative, or a world with costs
 * switched off) there's nothing to share.
 *
 * <p>Flying together: on thrusters or as the swarm, within 6 blocks of a friend who's flying too (thrusters, the
 * swarm, the glider or an elytra), the flying costs a quarter less, the way birds save their strength flying in a V.
 */
public final class ShareRules {
	private ShareRules() {
	}

	/** How far away the one you share with can be (blocks, eyes to their body). */
	public static final double RANGE = 8.0;
	/** Out of your bar each tick while you share (10 a second)... */
	public static final float OUT = 10.0F / 20.0F;
	/** ...and into theirs (8 a second). */
	public static final float IN = 8.0F / 20.0F;
	/** You stop giving when your own bar is down to this. */
	public static final float KEEP = 10.0F;
	/** How long the two of you can be out of each other's sight before it stops (ticks): a moment behind a tree is fine. */
	public static final int OUT_OF_SIGHT = 30;

	/** How near a flying friend has to be (blocks) to fly together. */
	public static final double FLOCK = 6.0;
	/** What the thrusters and the swarm cost flying together (of the usual). */
	public static final float FLOCK_SHARE = 0.75F;

	/**
	 * The player with nanites in them that {@code from} is looking at, within RANGE and in sight (null: nobody), out of
	 * these. The nearest along the look, a little forgiving round the edges (half a block wider), as long as no block is
	 * in the way.
	 */
	public static @Nullable Player target(final Player from, final Iterable<? extends Player> players) {
		final Vec3 eye = from.getEyePosition();
		final Vec3 end = eye.add(from.getViewVector(1.0F).scale(RANGE));
		Player best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Player other : players) {
			if (!takes(from, other) || other.distanceToSqr(from) > (RANGE + 3.0) * (RANGE + 3.0)) {
				continue;
			}
			final AABB box = other.getBoundingBox().inflate(0.35);
			final Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
			if (hit == null) {
				continue;
			}
			final double distance = eye.distanceToSqr(hit);
			if (distance < bestDistance && clear(from, eye, hit)) {
				best = other;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** Could {@code to} take energy from {@code from} at all: someone else, alive, in the world, with nanites in them? */
	public static boolean takes(final Player from, final Player to) {
		return to != from && to.isAlive() && !to.isSpectator() && to.level() == from.level() && NanoAttachments.get(to).absorbed();
	}

	/** No block in the way from your eyes to this point. */
	private static boolean clear(final Player from, final Vec3 eye, final Vec3 to) {
		return from.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS;
	}

	/** Can the two still see each other (eyes to eyes, or eyes to the middle of the other)? */
	public static boolean inSight(final Player from, final Player to) {
		final Vec3 eye = from.getEyePosition();
		return clear(from, eye, to.getEyePosition()) || clear(from, eye, to.getBoundingBox().getCenter());
	}

	/** Still near enough (a little more than RANGE once it's going, so it doesn't flicker at the edge). */
	public static boolean near(final Player from, final Player to) {
		return from.getEyePosition().distanceTo(to.getBoundingBox().getCenter()) <= RANGE + 1.0;
	}

	/** Friends: one Kingdoms party or one team, or two people who are on nobody's team at all. */
	private static boolean friends(final Player a, final Player b) {
		return a instanceof ServerPlayer mine && b instanceof ServerPlayer theirs && TeamTime.allied(mine, theirs) || a.getTeam() == null && b.getTeam() == null;
	}

	/** Flying: on thrusters, as the swarm, on the glider, or on an elytra. */
	public static boolean flying(final Player player) {
		if (player.isFallFlying()) {
			return true;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && (state.form() == NanoForm.THRUST || state.form() == NanoForm.SWARM || state.form() == NanoForm.GLIDER);
	}

	/** On thrusters or as the swarm, with a friend flying within FLOCK: flying together (out of these players). */
	public static boolean flocking(final Player player, final Iterable<? extends Player> players) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || state.form() != NanoForm.THRUST && state.form() != NanoForm.SWARM) {
			return false;
		}
		for (Player other : players) {
			if (other != player && other.isAlive() && !other.isSpectator() && other.level() == player.level()
				&& other.distanceToSqr(player) <= FLOCK * FLOCK && friends(player, other) && flying(other)) {
				return true;
			}
		}
		return false;
	}
}
