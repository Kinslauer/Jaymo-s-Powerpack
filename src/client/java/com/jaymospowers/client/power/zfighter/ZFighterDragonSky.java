package com.jaymospowers.client.power.zfighter;

import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The sky while the Eternal Dragon is up (Z Fighter beat sheet W4, {@code ZFighterScenes#SKY}): on your own screen the sky
 * fades to a dark green over {@link #FADE} ticks, the stars dim and the dusk glow goes, and it fades back when the dragon
 * leaves (or its time runs out). Only what the sky draws changes ({@code ZFighterRiteSkyMixin}).
 */
public final class ZFighterDragonSky {
	/** The green it goes to, how much of it at most, and the ticks it takes to come and go. */
	private static final Vector3f GREEN = new Vector3f(0.05F, 0.2F, 0.09F);
	static final float DEPTH = 0.9F;
	static final int FADE = 40;

	/** Ticks left (0 = none), and how far in it is (0 to 1, eased each tick). */
	private static int left;
	private static float k, kO;

	private ZFighterDragonSky() {
	}

	static void start(int ticks) {
		left = Math.max(0, ticks);
	}

	static void stop() {
		left = 0;
		k = 0.0F;
		kO = 0.0F;
	}

	static void tick() {
		kO = k;
		if (left > 0) {
			left--;
			k = Math.min(1.0F, k + 1.0F / FADE);
		} else {
			k = Math.max(0.0F, k - 1.0F / FADE);
		}
	}

	/** (From {@code ZFighterRiteSkyMixin}) The green over this frame's sky. */
	public static void apply(float partialTick, SkyRenderState state) {
		float now = kO + (k - kO) * partialTick;
		if (now <= 0.0F) {
			return;
		}
		float eased = now * now * (3.0F - 2.0F * now) * DEPTH;
		state.skyColor = new Vector3f(state.skyColor).lerp(GREEN, eased);
		state.starBrightness *= 1.0F - eased * 0.7F;
		Vector4f glow = new Vector4f(state.sunriseAndSunsetColor);
		glow.w *= 1.0F - eased;
		state.sunriseAndSunsetColor = glow;
	}
}
