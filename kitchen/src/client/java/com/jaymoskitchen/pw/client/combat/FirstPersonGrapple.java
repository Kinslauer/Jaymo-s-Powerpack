package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.combat.Seize;
import com.jaymoskitchen.pw.core.finisher.ExecutionLock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;

/**
 * Your own bare hands in first person through the grapple ({@link Seize}), as Reason's (Andy, Vanilla+ executions picks
 * 2026-12-11, g1 "Both"):
 * <ul>
 * <li>Grabbing: both hands draw back low to the edges of the view while F + attack is held, swing out wide and sweep in
 * from the edges (one for a small foe), hold on once caught, or clap past each other on air.</li>
 * <li>Blows from the hold ({@link Seize#BLOW}): the jab snaps the main fist out from the grip, the punch drives it through
 * with the shoulder behind it (and plays out after the foe is let go), the slam heaves both hands up and drives them
 * down.</li>
 * <li>Held yourself, in a player's grapple or locked under an execution ({@link ExecutionLock#locked}): the hands shove and
 * strain against the hold, each press of Sneak a hard shove out.</li>
 * </ul>
 * The poses are Reason's (FirstPersonArms' grapple: in, up, forward in blocks; raised, turned in, tipped in in degrees,
 * about the shoulder), drawn from vanilla's own bare arm, with the off hand rising in from below. Render thread only.
 */
public final class FirstPersonGrapple {
	static final int X = 0, Y = 1, Z = 2, PITCH = 3, YAW = 4, ROLL = 5, SLOTS = 6;
	/** The shoulder each arm turns about, for the right arm (mirrored for the left). */
	static final float SHOULDER_X = 0.75F, SHOULDER_Y = -0.85F, SHOULDER_Z = 0.0F;
	/** How far below the view the off hand starts (vanilla draws no empty off hand). */
	static final float ENTRY_DROP = 0.6F;

	/** Reason's grapple: hands out on the foe, the punch's fist drawn back, both heaved up for a throw or slam. */
	static final float[] REACH = {0.3F, 0.12F, 0.38F, 22.0F, 14.0F, 10.0F};
	static final float[] COCK = {0.05F, -0.05F, -0.22F, 2.0F, 0.0F, 0.0F};
	static final float[] HEAVE = {0.15F, 0.5F, 0.15F, 62.0F, 6.0F, 4.0F};
	/** The grab's hands drawn back (low, out at the edges), swung out wide, and clapped past each other on a miss. */
	static final float[] READY = {-0.25F, -0.12F, -0.05F, 6.0F, -18.0F, -10.0F};
	static final float[] WIDE = {-0.35F, 0.08F, 0.15F, 20.0F, -30.0F, -12.0F};
	static final float[] CLAP = {0.46F, 0.1F, 0.42F, 20.0F, 26.0F, 14.0F};
	/** The share of the reach spent swinging out wide before sweeping in. */
	static final float OPEN = 0.3F;
	/** The grip's strain (degrees and beats a tick). */
	static final float STRAIN = 1.2F, STRAIN_BEAT = 1.7F;

	/** The blows: the jab's fist out from the grip, the punch driven through, the slam's hands driven down past the foe. */
	static final float[] JAB = {0.34F, 0.16F, 0.68F, 18.0F, 16.0F, 6.0F};
	static final float[] PUNCH = {0.4F, 0.18F, 0.82F, 20.0F, 26.0F, 12.0F};
	static final float[] PUNCH_GUARD = {0.22F, 0.2F, 0.12F, 24.0F, 12.0F, 8.0F};
	static final float[] SLAM_DOWN = {0.2F, -0.25F, 0.45F, -18.0F, 10.0F, 6.0F};
	/** Share of a blow spent going out (the rest coming back). */
	static final float BLOW_OUT = 0.35F;
	/** Share of the slam spent driving down from overhead. */
	static final float SLAM_DRIVE = 0.2F;

	/** Held yourself: the hands braced on the holder, a shove out, and how fast the shoves alternate (radians a tick). */
	static final float[] BRACE = {0.18F, 0.02F, 0.2F, 14.0F, 8.0F, 6.0F};
	static final float[] SHOVE = {0.26F, 0.1F, 0.5F, 24.0F, 14.0F, 10.0F};
	static final float STRAIN_SHOVE = 0.35F, STRUGGLE_BEAT = 0.55F;
	/** A Sneak heave's hard shove: how long it lasts (seconds). */
	static final float HEAVE_TIME = 0.3F;

	/** How fast the hands come into and leave these poses (per second). */
	static final float FADE = 18.0F;

	private static final float[] WEIGHT = new float[2];
	private static final float[][] LAST = new float[2][SLOTS];
	private static long fadeNanos;
	private static long heavedNanos;

	private FirstPersonGrapple() {
	}

	/** A Sneak heave against a hold was just sent (GrappleClient, FinisherClient): the next frames show the hard shove. */
	public static void heaved() {
		heavedNanos = System.nanoTime();
	}

	/** Whether any of this is showing on the main hand, so vanilla's own swing is left out. */
	public static boolean showing(LocalPlayer player) {
		return WEIGHT[0] > 0.002F || wanted(player, true, 0.0F) != null;
	}

	/**
	 * Poses {@code hand}'s bare arm for the grapple, if it shows on it; returns whether it did (the caller then draws the
	 * arm, with no vanilla swing).
	 */
	public static boolean pose(LocalPlayer player, InteractionHand hand, float side, PoseStack pose, float partialTicks) {
		boolean main = hand == InteractionHand.MAIN_HAND;
		int slot = main ? 0 : 1;
		float[] want = wanted(player, main, partialTicks);
		if (main) {
			// (the main hand is asked first each frame: one clock for both)
			long now = System.nanoTime();
			float dt = fadeNanos == 0L ? 0.016F : Math.min(0.1F, (now - fadeNanos) / 1.0E9F);
			fadeNanos = now;
			float k = 1.0F - (float) Math.exp(-FADE * dt);
			WEIGHT[0] += ((want != null ? 1.0F : 0.0F) - WEIGHT[0]) * k;
			float[] off = wanted(player, false, partialTicks);
			WEIGHT[1] += ((off != null ? 1.0F : 0.0F) - WEIGHT[1]) * k;
			for (int i = 0; i < 2; i++) {
				if (WEIGHT[i] < 0.002F) {
					WEIGHT[i] = 0.0F;
				}
			}
		}
		float w = WEIGHT[slot];
		if (w <= 0.0F) {
			return false;
		}
		if (want != null) {
			LAST[slot] = want;
		}
		float[] v = LAST[slot];
		float y = v[Y] * w - (main ? 0.0F : (1.0F - w) * ENTRY_DROP);
		pose.translate(-side * v[X] * w, y, -v[Z] * w);
		pose.translate(side * SHOULDER_X, SHOULDER_Y, SHOULDER_Z);
		pose.rotateDegrees(Axis.XP, v[PITCH] * w);
		pose.rotateDegrees(Axis.YP, side * v[YAW] * w);
		pose.rotateDegrees(Axis.ZP, side * v[ROLL] * w);
		pose.translate(-side * SHOULDER_X, -SHOULDER_Y, -SHOULDER_Z);
		return true;
	}

	/** The pose this hand wants just now, or null when the grapple isn't on it. */
	private static float[] wanted(LocalPlayer player, boolean main, float partial) {
		if (player.deathTime > 0 || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) {
			return null;
		}
		float now = player.level().getGameTime() + partial;
		float age = player.tickCount + partial;
		float strainSide = main ? 0.0F : 1.3F;
		if (GrappleClient.pinned() || ExecutionLock.locked(player)) {
			// held: the hands shove and strain against the hold, alternating; a Sneak press shoves both out hard
			float beat = Mth.sin(age * STRUGGLE_BEAT + (main ? 0.0F : Mth.PI));
			float[] p = lerp(Math.max(0.0F, beat) * STRAIN_SHOVE, BRACE, SHOVE);
			float since = (System.nanoTime() - heavedNanos) / 1.0E9F;
			if (heavedNanos != 0L && since < HEAVE_TIME) {
				p = lerp(Mth.sin(since / HEAVE_TIME * Mth.PI), p, SHOVE);
			}
			p[PITCH] += Mth.sin(age * STRAIN_BEAT * 2.0F + strainSide) * STRAIN * 2.0F;
			return p;
		}
		Seize.Blow blow = player.getAttached(Seize.BLOW);
		float bt = blow == null ? -1.0F : blow.progress(now);
		Seize.Grab grab = player.getAttached(Seize.GRAB);
		boolean holding = grab != null && (grab.phase() == Seize.HOLD || grab.phase() == Seize.SLAM);
		if (grab == null && bt < 0.0F) {
			return null;
		}
		if (grab != null && !main && !grab.both() && grab.phase() != Seize.READY && grab.phase() != Seize.MISS) {
			return null;
		}
		float[] p;
		if (grab == null) {
			// let go (a punch or slam that threw them off): the blow plays out from the hold's reach
			p = REACH.clone();
		} else if (grab.phase() == Seize.READY) {
			p = READY.clone();
			p[PITCH] += Mth.sin(age * STRAIN_BEAT * 0.5F + strainSide) * STRAIN * 0.5F;
			return p;
		} else if (grab.phase() == Seize.MISS) {
			return CLAP.clone();
		} else {
			float t = grab.phase() == Seize.CHARGE ? KMth.clamp((now - grab.since()) / Seize.CHARGE_TICKS, 0.0F, 1.0F) : 1.0F;
			float open = easeOut(t / OPEN);
			float reach = t <= OPEN ? 0.0F : easeOut((t - OPEN) / (1.0F - OPEN));
			p = lerp(reach, lerp(open, new float[SLOTS], WIDE), REACH);
			float wound = grab.wind() == Seize.WIND_NONE ? 0.0F : KMth.clamp((now - grab.windSince()) / Seize.WIND_TICKS, 0.0F, 1.0F);
			if (grab.phase() == Seize.SLAM) {
				p = lerp(easeOut((now - grab.since()) / Seize.SLAM_LIFT_TICKS), p, HEAVE);
			} else if (grab.wind() == Seize.WIND_THROW) {
				p = lerp(wound * 0.8F, p, HEAVE);
			} else if (grab.wind() == Seize.WIND_ATTACK && main) {
				p = lerp(Math.min(1.0F, wound * 1.5F), p, COCK);
			}
			p[PITCH] += Mth.sin(age * STRAIN_BEAT + strainSide) * STRAIN * reach;
		}
		if (bt >= 0.0F) {
			float out = bt < BLOW_OUT ? easeOut(bt / BLOW_OUT) : 1.0F - smooth((bt - BLOW_OUT) / (1.0F - BLOW_OUT));
			switch (blow.kind()) {
				case Seize.BLOW_JAB -> {
					if (main && holding) {
						p = lerp(out, p, JAB);
					}
				}
				case Seize.BLOW_PUNCH -> p = lerp(out, p, main ? PUNCH : PUNCH_GUARD);
				default -> {
					// the slam: up over the head on the way in, then driven down past the foe
					float up = bt < BLOW_OUT ? easeOut(bt / BLOW_OUT) : 1.0F - smooth((bt - BLOW_OUT) / SLAM_DRIVE);
					float down = bt < BLOW_OUT ? 0.0F
						: easeOut((bt - BLOW_OUT) / SLAM_DRIVE) * (1.0F - smooth((bt - BLOW_OUT - SLAM_DRIVE) / (1.0F - BLOW_OUT - SLAM_DRIVE)));
					p = lerp(up, p, HEAVE);
					p = lerp(down, p, SLAM_DOWN);
				}
			}
		}
		return p;
	}

	private static float[] lerp(float t, float[] a, float[] b) {
		float[] out = new float[SLOTS];
		for (int i = 0; i < SLOTS; i++) {
			out[i] = Mth.lerp(t, a[i], b[i]);
		}
		return out;
	}

	private static float easeOut(float x) {
		x = KMth.clamp(x, 0.0F, 1.0F);
		return 1.0F - (1.0F - x) * (1.0F - x);
	}

	private static float smooth(float x) {
		x = KMth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
