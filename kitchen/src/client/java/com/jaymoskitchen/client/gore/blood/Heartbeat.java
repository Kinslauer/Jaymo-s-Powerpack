/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/Blood.java (the bleeding wounds: Blood#bleed,
 * Blood#wound, Blood#tickBleeds).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: the beats come from the server (com.jaymoskitchen.blood.Tear#BEAT, timed by the body's own bleeding) instead
 * of this client's clock; the drops fly as Kitchen's own (client.splat, StainApi#drop) instead of Limb by Limb's splatters; a
 * wound's place is read from the body's box, not its model; a stump whose bleeding has closed stops at once.
 */
package com.jaymoskitchen.client.gore.blood;

import com.jaymoskitchen.blood.Tear;
import com.jaymoskitchen.client.corpse.StreamerSafe;
import com.jaymoskitchen.client.splat.StainApi;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;

/**
 * Stumps still bleeding, as this client sees them (Andy's pick, 2026-12-21: "A stump spurts with each heartbeat, then drips"):
 * each heartbeat the server sends ({@link Tear#BEAT}) throws a spurt out of the stump, weaker as the beats weaken; after the
 * last beat it drips, slower and slower, for {@link TearTuning#DRIP_TICKS}. The beats' clock is the server's: Jaymo's Powers
 * beats a stump from its own bleeding (a heavy bleed till it's stemmed), Vanilla+ for a few seconds
 * ({@link Tear#SPURT_TICKS}). A stump whose bleeding has closed (scabbed, seared, bound, crusted: {@link #bleeding}) stops at
 * once. The drops are Kitchen's own and stain where they land.
 *
 * <p>Cost: at most {@link TearTuning#MOST_BLEEDS} stumps, each a few sums a tick; drops only while blood is shown.
 */
public final class Heartbeat {
	/** A stump bleeding: its body, which part, its blood, when it was torn and when it last beat (this client's ticks). */
	static final class Bleed {
		final LivingEntity body;
		final int part;
		int color;
		final long torn;
		long beat;
		/** When it stopped bleeding (-1 while it bleeds). */
		long closed = -1;

		Bleed(LivingEntity body, int part, int color, long torn) {
			this.body = body;
			this.part = part;
			this.color = color;
			this.torn = torn;
			this.beat = torn;
		}
	}

	private static final List<Bleed> BLEEDS = new ArrayList<>();
	private static final RandomSource RANDOM = RandomSource.create();
	/** Wound place and way out, reused: x, y, z, then the way it opens. */
	private static final double[] WOUND = new double[6];
	/**
	 * Whether {@code body}'s stump {@code part} still bleeds. Kitchen alone (Vanilla+): while the body lives without it (the
	 * beats and drips run their course). Jaymo's Powers sets its own ({@link TearBridge#bleeding}): from its bleeding, synced to
	 * everyone, so a scabbed, seared, bound or crusted stump stops.
	 */
	static BiPredicate<Entity, Integer> bleeding = (body, part) -> body instanceof LivingEntity living && living.isAlive()
		&& (!com.jaymoskitchen.blood.Splatter.ON || (com.jaymoskitchen.pw.core.Dismember.missing(living) & part) != 0);
	private static long now;

	private Heartbeat() {
	}

	/** Jaymo's Powers' low-end mode ({@code client.LowEndMode.on()}, by name), or null without Powers. */
	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle lowEnd;
	private static boolean lookedLowEnd;

	/**
	 * Whether the lighter version runs: Kitchen's own (picked, a shader pack, Fast graphics: {@link StainApi#reduced}), or
	 * Powers' low-end mode: fewer drops a beat and fewer bits of flesh.
	 */
	public static boolean thin() {
		if (StainApi.reduced()) {
			return true;
		}
		if (!lookedLowEnd) {
			lookedLowEnd = true;
			try {
				lowEnd = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.LowEndMode"), "on",
					java.lang.invoke.MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				lowEnd = null;
			}
		}
		if (lowEnd != null) {
			try {
				return (boolean) lowEnd.invokeExact();
			} catch (Throwable e) {
				lowEnd = null;
			}
		}
		return false;
	}

	/** Whether blood is shown to this player now (on, painting, not streamer safe, gore not switched off). */
	static boolean shown() {
		return StainApi.painting() && !StreamerSafe.on();
	}

	static void clear() {
		BLEEDS.clear();
	}

	static long now() {
		return now;
	}

	/** {@code body}'s stump {@code part} has just been torn and will bleed, in {@code color} (RGB). */
	static void start(LivingEntity body, int part, int color) {
		Bleed had = find(body, part);
		if (had != null) {
			BLEEDS.remove(had);
		}
		if (BLEEDS.size() >= TearTuning.MOST_BLEEDS) {
			BLEEDS.remove(0);
		}
		BLEEDS.add(new Bleed(body, part, color, now));
	}

	/** The server's heartbeat for {@code body}'s stumps {@code parts}: each spurts, {@code strength} (0 to 1) hard. */
	static void beat(LivingEntity body, int parts, int color, float strength) {
		boolean shown = shown();
		for (int part = 1; part <= Tear.LEFT_LEG; part <<= 1) {
			if ((parts & part) == 0) {
				continue;
			}
			Bleed bleed = find(body, part);
			if (bleed == null) {
				// (a body that came in sight after its tear, or a stump still beating hard)
				if (BLEEDS.size() >= TearTuning.MOST_BLEEDS) {
					BLEEDS.remove(0);
				}
				bleed = new Bleed(body, part, color, now - TearTuning.RUN_GROW_TICKS);
				BLEEDS.add(bleed);
			}
			bleed.beat = now;
			bleed.color = color;
			bleed.closed = -1;
			if (!shown) {
				continue;
			}
			wound(body, part, 1.0F, WOUND);
			int drops = Math.max(1, Math.round(TearTuning.SPURT_DROPS * strength * Math.min(1.5F, StainApi.amount())
				* (thin() ? 0.5F : 1.0F)));
			double moveX = body.getX() - body.xo, moveY = body.getY() - body.yo, moveZ = body.getZ() - body.zo;
			for (int i = 0; i < drops; i++) {
				double speed = TearTuning.SPURT_SPEED * (0.5 + strength) * (0.6 + 0.4 * RANDOM.nextDouble());
				double dx = WOUND[3] + RANDOM.nextGaussian() * TearTuning.SPURT_CONE * 0.6;
				double dy = WOUND[4] + RANDOM.nextGaussian() * TearTuning.SPURT_CONE * 0.6;
				double dz = WOUND[5] + RANDOM.nextGaussian() * TearTuning.SPURT_CONE * 0.6;
				double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (len < 1.0E-4) {
					continue;
				}
				StainApi.drop(WOUND[0], WOUND[1], WOUND[2], dx / len * speed + moveX, dy / len * speed + moveY, dz / len * speed + moveZ, color,
					Mth.lerp(RANDOM.nextFloat(), TearTuning.DROP_MIN, TearTuning.DROP_MAX));
			}
			if (now - bleed.torn < Tear.HEARTBEAT_TICKS * 3L) {
				// the first beats are heard: a wet pulse
				body.level().playLocalSound(WOUND[0], WOUND[1], WOUND[2], SoundEvents.HONEY_BLOCK_STEP, body.getSoundSource(),
					0.5F * strength + 0.2F, 1.3F + RANDOM.nextFloat() * 0.2F, false);
			}
		}
	}

	/** The arms ({@link Tear#RIGHT_ARM}, {@link Tear#LEFT_ARM}) of {@code body} bleeding now, for the run down its side. */
	public static int bleedingArms(LivingEntity body) {
		int arms = 0;
		for (Bleed bleed : BLEEDS) {
			if (bleed.body == body && bleed.closed < 0 && (bleed.part == Tear.RIGHT_ARM || bleed.part == Tear.LEFT_ARM)
				&& now - bleed.beat <= TearTuning.DRIP_TICKS) {
				arms |= bleed.part;
			}
		}
		return arms;
	}

	/** {@code body}'s bleed from {@code part}, or null. */
	static Bleed find(LivingEntity body, int part) {
		for (Bleed bleed : BLEEDS) {
			if (bleed.body == body && bleed.part == part) {
				return bleed;
			}
		}
		return null;
	}

	static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			BLEEDS.clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		now++;
		if (BLEEDS.isEmpty()) {
			return;
		}
		boolean shown = shown();
		float amount = Math.min(1.5F, StainApi.amount()) * (thin() ? 0.5F : 1.0F);
		for (int i = BLEEDS.size() - 1; i >= 0; i--) {
			Bleed bleed = BLEEDS.get(i);
			LivingEntity body = bleed.body;
			if (body.isRemoved() || level.getEntity(body.getId()) != body) {
				BLEEDS.remove(i);
				continue;
			}
			if (bleed.closed < 0 && !open(body, bleed.part)) {
				bleed.closed = now;
			}
			if (bleed.closed >= 0) {
				// (kept a moment for the run to fade)
				if (now - bleed.closed > TearTuning.RUN_FADE_TICKS) {
					BLEEDS.remove(i);
				}
				continue;
			}
			long since = now - bleed.beat;
			if (since > TearTuning.DRIP_TICKS + TearTuning.RUN_FADE_TICKS) {
				BLEEDS.remove(i);
				continue;
			}
			if (!shown || since > TearTuning.DRIP_TICKS || now - bleed.torn < Tear.HEARTBEAT_TICKS) {
				continue;
			}
			// slower and slower after the last beat
			float dripping = 1.0F - (float) since / TearTuning.DRIP_TICKS;
			if (RANDOM.nextFloat() < TearTuning.DRIP_CHANCE * dripping * dripping * amount) {
				wound(body, bleed.part, 1.0F, WOUND);
				StainApi.drop(WOUND[0], WOUND[1], WOUND[2], (RANDOM.nextDouble() - 0.5) * 0.02 + (body.getX() - body.xo), -0.02 + (body.getY() - body.yo),
					(RANDOM.nextDouble() - 0.5) * 0.02 + (body.getZ() - body.zo), bleed.color, Mth.lerp(RANDOM.nextFloat(), TearTuning.DROP_MIN,
						TearTuning.DROP_MAX * 0.8F));
			}
		}
	}

	private static boolean open(LivingEntity body, int part) {
		try {
			return bleeding.test(body, part);
		} catch (RuntimeException e) {
			return body.isAlive();
		}
	}

	/**
	 * Where {@code body}'s stump {@code part} is in the world at {@code partial}, and which way it opens: outwards and a little
	 * up for an arm (an artery's spurt arcs), outwards and down for a leg, up for the neck; low on the ground for a body that
	 * lies. Into {@code out}: x, y, z, then the way (a unit vector).
	 */
	static void wound(LivingEntity body, int part, float partial, double[] out) {
		double x = Mth.lerp(partial, body.xo, body.getX()), y = Mth.lerp(partial, body.yo, body.getY()), z = Mth.lerp(partial, body.zo, body.getZ());
		float yaw = Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot) * Mth.DEG_TO_RAD;
		wound(x, y, z, yaw, body.getBbHeight(), body.getBbWidth(), part, lying(body), out);
	}

	/** The same from a body's place, turn (radians), height and width: for a body this client no longer has. */
	static void wound(double x, double y, double z, float yaw, float height, float width, int part, boolean lying, double[] out) {
		// the body's right, facing the way it's turned
		double rightX = -Mth.cos(yaw), rightZ = -Mth.sin(yaw);
		double side = part == Tear.RIGHT_ARM || part == Tear.RIGHT_LEG ? 1.0 : part == Tear.HEAD ? 0.0 : -1.0;
		boolean arm = part == Tear.RIGHT_ARM || part == Tear.LEFT_ARM, leg = part == Tear.RIGHT_LEG || part == Tear.LEFT_LEG;
		double reach = width * (arm ? 0.6 : 0.25);
		double up;
		if (lying) {
			up = Math.min(0.3, height * 0.2);
		} else {
			up = height * (part == Tear.HEAD ? 0.78 : arm ? 0.72 : 0.38);
		}
		out[0] = x + rightX * reach * side;
		out[1] = y + up;
		out[2] = z + rightZ * reach * side;
		double wx, wy, wz;
		if (part == Tear.HEAD) {
			wx = 0.0;
			wy = 1.0;
			wz = 0.0;
		} else if (lying) {
			wx = rightX * side;
			wy = 0.6;
			wz = rightZ * side;
		} else if (leg) {
			wx = rightX * side * 0.35;
			wy = -0.6;
			wz = rightZ * side * 0.35;
		} else {
			wx = rightX * side * 0.85;
			wy = 0.3;
			wz = rightZ * side * 0.85;
		}
		double len = Math.sqrt(wx * wx + wy * wy + wz * wz);
		out[3] = wx / len;
		out[4] = wy / len;
		out[5] = wz / len;
	}

	/** Whether {@code body} lies on the ground (dying, crawling, swimming, sleeping, downed). */
	static boolean lying(LivingEntity body) {
		Pose pose = body.getPose();
		return body.isDeadOrDying() || pose != Pose.STANDING && pose != Pose.CROUCHING;
	}
}
