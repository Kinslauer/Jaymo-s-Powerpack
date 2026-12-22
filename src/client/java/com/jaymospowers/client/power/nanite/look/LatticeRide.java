package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.power.nanite.form.LatticeRideRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Riding the Lattice, on your own game: as the scout swarm, jump touching Lattice and (once the world says yes) you
 * stream into it and along it, block centre to block centre, up to 30 blocks a second; at each block the way on nearest
 * where you look; at the end of a line, out past it; crouch, out (above you, if there's room). See LatticeRideRules.
 */
public final class LatticeRide {
	private LatticeRide() {
	}

	/** How quickly it gets up to speed (the share of the gap closed each tick). */
	private static final double EASE = 0.25;
	/** The swarm's box is 0.6 high: its feet sit this far under a block's middle. */
	private static final double HALF = 0.3;

	private static final class Ride {
		BlockPos at;
		Direction going;
		/** How far along from {@code at}'s middle toward the next block's (0 to 1). */
		double t;
		double speed = 0.3;

		Ride(final BlockPos at, final Direction going) {
			this.at = at;
			this.going = going;
		}
	}

	private static @Nullable Ride ride;
	/** Asked the world to get on (when, in your ticks), waiting for its yes. */
	private static boolean asked;
	private static int askedAt;
	/** Just got off: the world's "riding" is still on its way back to us; don't get straight back on. */
	private static boolean leaving;
	private static boolean jumpWas = true;

	/** Riding now? */
	public static boolean riding() {
		return ride != null;
	}

	private static Vec3 middle(final BlockPos pos) {
		return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5 - HALF, pos.getZ() + 0.5);
	}

	private static Vec3 look(final Player player) {
		return player.getLookAngle();
	}

	/** The way on from this block nearest where you look, not back the way you came; null: the end of the line. */
	private static @Nullable Direction next(final Level level, final BlockPos at, final @Nullable Direction from, final Vec3 look) {
		Direction best = null;
		double bestDot = -2.0;
		for (Direction d : Direction.values()) {
			if (from != null && d == from.getOpposite() || !LatticeRideRules.lattice(level, at.relative(d))) {
				continue;
			}
			final double dot = look.x * d.getStepX() + look.y * d.getStepY() + look.z * d.getStepZ() + (d == from ? 0.05 : 0.0);
			if (dot > bestDot) {
				bestDot = dot;
				best = d;
			}
		}
		return best;
	}

	/** Each tick of a swarm's flying, on your own game: true when this moved you (riding). */
	public static boolean travel(final Player p) {
		if (!(p instanceof LocalPlayer player)) {
			return false;
		}
		final boolean yes = NanoAttachments.latticeRiding(player);
		if (leaving && !yes) {
			leaving = false;
		}
		final net.minecraft.world.entity.player.Input keys = player.input.keyPresses;
		final boolean jumpNow = keys.jump() && !jumpWas;
		jumpWas = keys.jump();
		if (ride == null) {
			if (yes && !leaving) {
				start(player);
				asked = false;
				return ride != null;
			}
			if (asked && player.tickCount - askedAt > 20) {
				asked = false; // (no yes: not enough energy, say)
			}
			if (jumpNow && !asked && !leaving && LatticeRideRules.mayRide(player) && LatticeRideRules.touching(player, 0.25) != null) {
				asked = true;
				askedAt = player.tickCount;
				NanoInput.send(new NanoPayloads.Action(NanoPayloads.Action.LATTICE_RIDE));
			}
			return false;
		}
		if (!yes) {
			// the world ended it (out of energy, the Lattice broken under you)
			ride = null;
			return false;
		}
		final Ride r = ride;
		if (keys.shift()) {
			leave(player, r, true);
			return true;
		}
		r.speed += (LatticeRideRules.SPEED - r.speed) * EASE;
		double left = r.speed;
		while (left > 0.0) {
			final double toNext = 1.0 - r.t;
			if (left < toNext) {
				r.t += left;
				break;
			}
			left -= toNext;
			final BlockPos reached = r.at.relative(r.going);
			if (!LatticeRideRules.lattice(player.level(), reached)) {
				// (broken in front of us, or not loaded): the end here
				r.t = 0.0;
				leave(player, r, false);
				return true;
			}
			r.at = reached;
			r.t = 0.0;
			final Direction on = next(player.level(), r.at, r.going, look(player));
			if (on == null) {
				leave(player, r, false);
				return true;
			}
			r.going = on;
		}
		final Vec3 to = middle(r.at).add(r.going.getStepX() * r.t, r.going.getStepY() * r.t, r.going.getStepZ() * r.t);
		final Vec3 by = to.subtract(player.position());
		player.setDeltaMovement(by);
		player.setPos(to);
		return true;
	}

	/** The world said yes: into the Lattice block you touch, headed the way nearest your look. */
	private static void start(final LocalPlayer player) {
		final BlockPos at = LatticeRideRules.touching(player, 1.0);
		if (at == null) {
			NanoInput.send(new NanoPayloads.Action(NanoPayloads.Action.LATTICE_OFF));
			leaving = true;
			return;
		}
		final Direction going = next(player.level(), at, null, look(player));
		ride = new Ride(at, going != null ? going : Direction.UP);
		player.setPos(middle(at));
		player.setDeltaMovement(Vec3.ZERO);
		if (going == null) {
			// a lone block: in and straight out again
			leave(player, ride, true);
		}
	}

	/** Off: out to the first free spot (past the end, or above you if you crouched), then tell the world. */
	private static void leave(final LocalPlayer player, final Ride r, final boolean crouched) {
		final Level level = player.level();
		final Vec3 look = look(player);
		final java.util.List<Direction> ways = new java.util.ArrayList<>(java.util.List.of(Direction.values()));
		ways.sort(java.util.Comparator.comparingDouble(d -> -(look.x * d.getStepX() + look.y * d.getStepY() + look.z * d.getStepZ())));
		ways.remove(r.going);
		ways.add(0, crouched ? Direction.UP : r.going);
		if (crouched) {
			ways.remove(Direction.UP);
			ways.add(0, Direction.UP);
		}
		Vec3 out = null;
		for (Direction d : ways) {
			final BlockPos spot = r.at.relative(d);
			if (LatticeRideRules.lattice(level, spot)) {
				continue;
			}
			final Vec3 feet = new Vec3(spot.getX() + 0.5, spot.getY() + (d == Direction.DOWN ? 0.4 : 0.05), spot.getZ() + 0.5);
			final AABB box = player.getDimensions(player.getPose()).makeBoundingBox(feet);
			if (level.noCollision(player, box) && !level.containsAnyLiquid(box)) {
				out = feet;
				break;
			}
		}
		if (out != null) {
			player.setPos(out);
			player.setDeltaMovement(new Vec3(r.going.getStepX(), r.going.getStepY(), r.going.getStepZ()).scale(crouched ? 0.0 : 0.35));
		} else {
			player.setDeltaMovement(Vec3.ZERO);
		}
		ride = null;
		leaving = true;
		NanoInput.send(new NanoPayloads.Action(NanoPayloads.Action.LATTICE_OFF));
	}
}
