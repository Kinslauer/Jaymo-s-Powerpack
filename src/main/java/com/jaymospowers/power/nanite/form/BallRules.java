package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NanoSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The ball: how it rolls and bounces. These rules run wherever the player's movement is worked out
 * (your own game, for your own player), through {@code LivingEntityMixin} and {@code EntityMixin}.
 *
 * It picks up speed quickly (to about 13 blocks a second), keeps it, steers well on the ground and a fair bit in the
 * air, and bounces off the ground and off walls. Hold jump as it lands and each bounce goes higher, up to about 22
 * blocks after four or five. Holding crouch is the brake: no bounces, and it won't roll off edges.
 */
public final class BallRules {
	private BallRules() {
	}

	/** Push from the keys on ordinary ground (blocks per tick, each tick). With {@link #rollKeep} it tops out near 13 blocks a second. */
	public static final double ROLL_PUSH = 0.065;
	/** Push from the keys in the air: enough to steer a long bounce where you want it to land. */
	public static final double AIR_PUSH = 0.02;
	/** Speed kept each tick in the air: a ball keeps flying the way it was going. */
	public static final double AIR_KEEP = 0.99;
	/** Up and down speed kept each tick in the air (a little more than a player keeps, so big bounces stay big). */
	public static final double AIR_FALL_KEEP = 0.99;
	/** How far the keys turn the way it's rolling each tick (radians): on the ground, and in the air. */
	public static final double TURN = 0.12;
	public static final double AIR_TURN = 0.05;
	/** Bounce off the ground: the share of the falling speed that comes back up. */
	public static final double BOUNCE = 0.7;
	/** Slower than this (blocks per tick) and it just lands: short drops don't set off a string of little hops. */
	public static final double BOUNCE_MIN = 0.25;
	/**
	 * Holding jump as it lands pushes off the ground too: the bounce comes back with all of its speed and this much more,
	 * so each one goes higher (about 4, 9, 16, 21 blocks), up to {@link #PUMP_TOP}.
	 */
	public static final double PUMP = 0.4;
	/** The fastest a pumped bounce leaves the ground (blocks per tick): about 22 blocks high. */
	public static final double PUMP_TOP = 2.0;
	/** Bounce off a wall, and how fast you have to hit it for that (slower and it just stops). */
	public static final double WALL_BOUNCE = 0.55;
	public static final double WALL_MIN = 0.18;
	/** Bounce off a ceiling. */
	public static final double CEILING_BOUNCE = 0.4;

	/** Is this player a ball right now (and not flying, riding or gliding)? */
	public static boolean rolling(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.BALL && state.feature(NanoFeatures.BALL) && !player.isSpectator() && !player.isPassenger()
			&& !player.getAbilities().flying && !player.isFallFlying();
	}

	/** How much of the keys' push the ground lets through: 1 on ordinary ground, much less on ice. */
	public static double grip(final float blockFriction) {
		return Mth.clamp(slip(blockFriction) / slip(0.6F), 0.15, 1.2);
	}

	/** Speed kept each tick rolling on this ground: most of it on ordinary ground, nearly all on ice. */
	public static double rollKeep(final float blockFriction) {
		return 1.0 - slip(blockFriction) * 0.2;
	}

	/**
	 * Steering: turns the way the ball is rolling ({@code motion}) toward where the keys point ({@code wishX}, {@code wishZ}:
	 * a direction in the world) by up to {@code most} radians, keeping its speed. Keys pointing back against the roll
	 * don't turn it (they brake, through the push).
	 */
	public static net.minecraft.world.phys.Vec3 steer(final net.minecraft.world.phys.Vec3 motion, final double wishX, final double wishZ, final double most) {
		final double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
		final double wish = Math.sqrt(wishX * wishX + wishZ * wishZ);
		if (speed < 0.02 || wish < 1.0E-3) {
			return motion;
		}
		final double from = Math.atan2(motion.z, motion.x);
		final double to = Math.atan2(wishZ, wishX);
		final double gap = Mth.wrapDegrees((to - from) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
		if (Math.abs(gap) > 1.75) {
			return motion;
		}
		final double turned = from + Mth.clamp(gap, -most, most);
		return new net.minecraft.world.phys.Vec3(Math.cos(turned) * speed, motion.y, Math.sin(turned) * speed);
	}

	private static double slip(final float blockFriction) {
		return 1.0 - blockFriction * 0.91;
	}

	/** Is jump held (pushing off as the ball lands)? */
	public static boolean pumping(final Player player) {
		return ClimbRules.input(player).jump();
	}

	/**
	 * The ball just bounced ({@code ground} and {@code wall}: how fast it hit, blocks per tick). Your own game plays
	 * the sound for you right away; everyone else hears the world's copy of ground bounces (see NanoServer).
	 */
	public static void bounced(final Player player, final double ground, final double wall) {
		if (!player.level().isClientSide()) {
			return;
		}
		final double hit = Math.max(ground, wall);
		final float volume = (float) Mth.clamp(hit * 0.9, 0.18, 0.9);
		final float pitch = (float) Mth.clamp(1.35 - hit * 0.45, 0.75, 1.3) + player.getRandom().nextFloat() * 0.08F;
		// played "except" this player: on your own game that means it plays only for you
		player.level().playSound(player, player.getX(), player.getY(), player.getZ(), NanoSounds.BOUNCE, SoundSource.PLAYERS, volume, pitch);
	}

	/** The world's copy of a ground bounce, for everyone near the ball except its player (who already heard it). */
	public static float landingVolume(final double fallDistance) {
		return (float) Mth.clamp(fallDistance / 5.0, 0.18, 0.9);
	}
}
