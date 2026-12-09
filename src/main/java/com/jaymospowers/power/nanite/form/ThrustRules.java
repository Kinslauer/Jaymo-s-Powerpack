package com.jaymospowers.power.nanite.form;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Thrusters: jets of light from your palms and the soles of your feet, and you fly. These rules run
 * wherever the player's movement is worked out (your own game, for your own player), through
 * {@code PlayerMixin}.
 *
 * Forward flies where you look (up and down too), back drifts backward, left and right strafe, jump
 * climbs, crouch sinks, and sprint fires the boosters. Let go of everything and you hover where you are,
 * bobbing a little. It never falls. Speed builds and fades over a second or so, so it feels like
 * something with weight being pushed around, not a camera gliding.
 */
public final class ThrustRules {
	private ThrustRules() {
	}

	/** Cruising speed and boosted speed (blocks per tick): 12 and 24 blocks a second. */
	public static final double CRUISE = 0.6;
	public static final double BOOST = 1.2;
	/** Straight up or down with jump or crouch (blocks per tick): 7 blocks a second. */
	public static final double CLIMB = 0.35;
	/** Going backward is slower: this share of the forward speed. */
	private static final double BACK = 0.5;
	/** How quickly the speed follows the keys: the share of the difference made up each tick. */
	public static final double FOLLOW = 0.085;
	/** Hovering: a gentle bob (blocks per tick at its fastest), and how long one bob takes (ticks). */
	private static final double BOB = 0.012;
	private static final double BOB_TICKS = 44.0;

	/** Is this player flying on thrusters right now? */
	public static boolean flying(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.THRUST && state.feature(NanoFeatures.THRUST) && !player.isSpectator() && !player.isPassenger();
	}

	/** One tick of flight: the speed the keys ask for, eased toward from the speed it has ({@code now}). */
	public static Vec3 motion(final Player player, final Input input, final Vec3 now) {
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final float pitch = player.getXRot() * Mth.DEG_TO_RAD;
		final Vec3 look = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		final Vec3 left = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		final double forward = (input.forward() ? 1.0 : 0.0) - (input.backward() ? BACK : 0.0);
		final double sideways = ((input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0)) * 0.75;
		final double up = (input.jump() ? 1.0 : 0.0) - (input.shift() ? 1.0 : 0.0);
		Vec3 wish = look.scale(forward).add(left.scale(sideways));
		if (wish.lengthSqr() > 1.0) {
			wish = wish.normalize();
		}
		Vec3 target = wish.scale(input.sprint() && input.forward() ? BOOST : CRUISE).add(0.0, up * CLIMB, 0.0);
		if (forward == 0.0 && sideways == 0.0 && up == 0.0) {
			// nothing held: hover, bobbing gently
			target = new Vec3(0.0, BOB * Mth.sin((float) (player.tickCount * Math.PI * 2.0 / BOB_TICKS)), 0.0);
		}
		return now.add(target.subtract(now).scale(FOLLOW));
	}

	/** How hard the jets are pushing, from how fast you're going: 0 hovering, 1 cruising, 2 on the boosters. */
	public static float power(final double blocksPerTick) {
		return (float) Mth.clamp(blocksPerTick / CRUISE, 0.0, 2.0);
	}
}
