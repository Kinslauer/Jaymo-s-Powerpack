package com.jaymospowers.power.nanite.form;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The scout swarm: how it flies. These rules run wherever the player's movement is worked out (your own
 * game, for your own player), through {@code PlayerMixin}.
 *
 * Forward flies where you look (up and down too), left and right strafe, jump rises, crouch sinks, and
 * sprint flies faster. Let go of the keys and it slows to a hover. It never falls.
 */
public final class SwarmRules {
	private SwarmRules() {
	}

	/**
	 * Set by the client: your own game moving you along the Lattice this tick (see LatticeRideRules and the client's
	 * LatticeRide). True when it moved you (the swarm's own flying is skipped then).
	 */
	public static java.util.function.Predicate<Player> clientLatticeRide = player -> false;

	/** Flying speed (blocks per tick): about 6.5 blocks a second, 10 with sprint held. */
	public static final double SPEED = 0.33;
	public static final double FAST = 0.5;
	/** Rising and sinking speed (blocks per tick). */
	public static final double CLIMB = 0.26;
	/** How quickly it changes speed: the share of the difference made up each tick. */
	public static final double FOLLOW = 0.14;

	/** Is this player flying as a swarm right now? */
	public static boolean flying(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.SWARM && state.feature(NanoFeatures.SWARM) && !player.isSpectator() && !player.isPassenger();
	}

	/** One tick of flight: the speed the keys ask for, eased toward from the speed it has ({@code now}). */
	public static Vec3 motion(final Player player, final Input input, final Vec3 now) {
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final float pitch = player.getXRot() * Mth.DEG_TO_RAD;
		final Vec3 look = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		final Vec3 left = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		final double forward = (input.forward() ? 1.0 : 0.0) - (input.backward() ? 1.0 : 0.0);
		final double sideways = (input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0);
		final double up = (input.jump() ? 1.0 : 0.0) - (input.shift() ? 1.0 : 0.0);
		Vec3 wish = look.scale(forward).add(left.scale(sideways));
		if (wish.lengthSqr() > 1.0) {
			wish = wish.normalize();
		}
		final Vec3 target = wish.scale(input.sprint() ? FAST : SPEED).add(0.0, up * CLIMB, 0.0);
		return now.add(target.subtract(now).scale(FOLLOW));
	}
}
