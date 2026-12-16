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
 *
 * <p><b>Limb thrusters</b> (Andy 2026-12-13: "starter swarms should be able to make just their feet and arms into propulsion
 * and fly, like they can as swarm just more vulnerable and unlocked earlier"): a new host who has the scout swarm but not the
 * thrusters yet lights them the same way, and their hands and feet come apart into streams of their own cubes that push them
 * along. Open from the start (the thrusters open tenth). They fly at the scout swarm's speeds, can't quite hold you up (let go
 * and you sink slowly), cost more energy, keep your whole body as a target (mobs can see and hit you, unlike the swarm), take
 * {@link #LIMBS_HURT} times the damage, and a hit of {@link #LIMBS_KNOCKOUT} or more scatters the streams and drops you. Once
 * the real thrusters open they take over.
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

	/** Limb thrusters: flying at the scout swarm's speeds (blocks per tick: 6.5 and 10 blocks a second) and climb. */
	public static final double LIMBS_CRUISE = SwarmRules.SPEED;
	public static final double LIMBS_BOOST = SwarmRules.FAST;
	public static final double LIMBS_CLIMB = SwarmRules.CLIMB;
	/** Limb thrusters: letting go, you sink this fast (blocks per tick: under a block a second). */
	public static final double LIMBS_SINK = 0.04;
	/** Limb thrusters: how much harder hits land while you fly on them. */
	public static final float LIMBS_HURT = 1.5F;
	/** Limb thrusters: a hit this big or bigger (health, after the extra) scatters the streams and you drop: two hearts. */
	public static final float LIMBS_KNOCKOUT = 4.0F;

	/** Is this player flying on thrusters right now (the real ones or the limb thrusters)? */
	public static boolean flying(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.THRUST && allowed(state) && !player.isSpectator() && !player.isPassenger();
	}

	/** May this state stay up on thrusters: the thrusters switched on, or (the limb thrusters) the scout swarm. */
	public static boolean allowed(final NanoState state) {
		return state.feature(NanoFeatures.THRUST) || state.feature(NanoFeatures.SWARM);
	}

	/** Flying on the limb thrusters (not the real ones): known to everyone who sees you, since every player's switches are. */
	public static boolean limbs(final NanoState state) {
		return state.form() == NanoForm.THRUST && !state.feature(NanoFeatures.THRUST);
	}

	/**
	 * Can this player light jets at all: the thrusters switched on, or the limb thrusters (the scout swarm on and the
	 * thrusters not open yet). Works in your own game too (which powers are open is sent to you).
	 */
	public static boolean usable(final Player player, final NanoState state) {
		return state.feature(NanoFeatures.THRUST) || state.feature(NanoFeatures.SWARM) && !NanoOpening.open(player, NanoFeatures.THRUST);
	}

	/** The cruising speed for this flight (what "1" means in {@link #power}). */
	public static double cruise(final NanoState state) {
		return limbs(state) ? LIMBS_CRUISE : CRUISE;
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
		final boolean limbs = limbs(NanoAttachments.get(player));
		// (Andy's nanite suit pick a4) "take me home": Tock flies you, until a movement key takes the controls back
		if (player.isLocalPlayer()) {
			final Vec3 pilot = com.jaymospowers.power.nanite.tock.TockPilot.want(player,
				input.forward() || input.backward() || input.left() || input.right() || input.jump() || input.shift(), limbs ? LIMBS_CRUISE : CRUISE);
			if (pilot != null) {
				return now.add(pilot.subtract(now).scale(FOLLOW));
			}
		}
		final boolean boost = input.sprint() && input.forward();
		Vec3 target = wish.scale(limbs ? (boost ? LIMBS_BOOST : LIMBS_CRUISE) : boost ? BOOST : CRUISE).add(0.0, up * (limbs ? LIMBS_CLIMB : CLIMB), 0.0);
		if (forward == 0.0 && sideways == 0.0 && up == 0.0) {
			// nothing held: hover, bobbing gently (the limb thrusters can't quite hold you up: you sink slowly)
			target = limbs ? new Vec3(0.0, -LIMBS_SINK, 0.0) : new Vec3(0.0, BOB * Mth.sin((float) (player.tickCount * Math.PI * 2.0 / BOB_TICKS)), 0.0);
		}
		return now.add(target.subtract(now).scale(FOLLOW));
	}

	/** How hard the jets are pushing, from how fast you're going: 0 hovering, 1 cruising, 2 on the boosters. */
	public static float power(final double blocksPerTick) {
		return (float) Mth.clamp(blocksPerTick / CRUISE, 0.0, 2.0);
	}

	/** The same for this player's flight: the limb thrusters cruise and boost slower, so their 1 and 2 come sooner. */
	public static float power(final Player player, final double blocksPerTick) {
		final NanoState state = NanoAttachments.get(player);
		if (!limbs(state)) {
			return power(blocksPerTick);
		}
		final double cruise = LIMBS_CRUISE, boost = LIMBS_BOOST;
		return (float) (blocksPerTick <= cruise ? Mth.clamp(blocksPerTick / cruise, 0.0, 1.0)
			: 1.0 + Mth.clamp((blocksPerTick - cruise) / (boost - cruise), 0.0, 1.0));
	}
}
