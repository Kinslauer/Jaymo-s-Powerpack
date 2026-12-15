package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;

import com.jaymoskitchen.pw.client.ScreenShake;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * (2026-12-12) How a blow meeting a guard feels in first person, after Andy's Kingdom Come: Deliverance clip: the one who
 * blocks has their weapon shoved across and down and the view jolted ({@link #guard}); the one whose blow was turned has
 * theirs flung out and up, then works it back to guard over the rebound ({@link #rebound}, {@code Bind#REBOUND_TICKS}).
 * Added to the held weapon's first-person pose ({@code FirstPersonCombatStance}) and to the camera's shake.
 */
public final class BlockJolt {
	/** How long the blocker's jolt lasts (ticks), and the rebound's; the rebound's fling out takes this share of it. */
	static final int GUARD_TICKS = 7, REBOUND_TICKS = 14;
	static final float FLING_SHARE = 0.15F;
	/** The view's kick (degrees) for a light and a heavy blow on the guard, and for a blow turned. */
	static final float GUARD_SHAKE_LEAST = 1.2F, GUARD_SHAKE_MOST = 3.0F, REBOUND_SHAKE = 2.5F;
	/** A blow this hard (damage before the guard) jolts the guard most. */
	static final float HARD_BLOW = 8.0F;

	private static long guardAt = Long.MIN_VALUE, reboundAt = Long.MIN_VALUE;
	private static float guardStrength;

	private BlockJolt() {
	}

	/** A blow of {@code damage} met your guard. */
	static void guard(float damage) {
		guardAt = now();
		guardStrength = KMth.clamp(damage / HARD_BLOW, 0.35F, 1.0F);
		ScreenShake.add(Mth.lerp(guardStrength, GUARD_SHAKE_LEAST, GUARD_SHAKE_MOST), GUARD_TICKS, null);
	}

	/** Your blow was turned by a guard. */
	static void rebound() {
		reboundAt = now();
		ScreenShake.add(REBOUND_SHAKE, REBOUND_TICKS / 2, null);
	}

	/** What the jolts add to the held weapon's first-person pose just now: x, y, z, pitch, yaw, roll (x and yaw, roll outward). */
	static float[] offsets(float partialTicks) {
		float[] out = new float[6];
		long now = now();
		if (now == Long.MIN_VALUE) {
			return out;
		}
		float guard = (now - guardAt + partialTicks) / GUARD_TICKS;
		if (guardAt != Long.MIN_VALUE && guard >= 0.0F && guard < 1.0F) {
			// shoved across and down at once, easing back
			float push = (1.0F - guard) * (1.0F - guard) * guardStrength;
			out[0] -= 0.08F * push;
			out[1] -= 0.05F * push;
			out[2] += 0.06F * push;
			out[4] += 18.0F * push;
			out[5] -= 14.0F * push;
		}
		float rebound = (now - reboundAt + partialTicks) / REBOUND_TICKS;
		if (reboundAt != Long.MIN_VALUE && rebound >= 0.0F && rebound < 1.0F) {
			// flung out and up in the first moments, then worked back to guard
			float a = rebound < FLING_SHARE ? rebound / FLING_SHARE : 1.0F - (rebound - FLING_SHARE) / (1.0F - FLING_SHARE);
			a = a * a * (3.0F - 2.0F * a);
			out[0] += 0.14F * a;
			out[1] += 0.10F * a;
			out[2] += 0.16F * a;
			out[3] += 38.0F * a;
			out[4] -= 20.0F * a;
			out[5] -= 26.0F * a;
		}
		return out;
	}

	private static long now() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level == null ? Long.MIN_VALUE : minecraft.level.getGameTime();
	}
}
