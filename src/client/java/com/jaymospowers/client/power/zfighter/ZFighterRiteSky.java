package com.jaymospowers.client.power.zfighter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.util.EasingType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The night of the Unlocked Potential rite (Z Fighter beat sheet L7) on your own screen ({@code ZFighterScenes#NIGHT}): over
 * the rite's ticks the sky runs from the real hour on to just before sunrise, the stars and moon wheeling over and down, the
 * stars fading and the east paling; at the end the dawn holds {@link #HOLD} ticks, then the real sky is given back under
 * a breath of black. The world's time is never touched: only what the sky draws ({@code ZFighterRiteSkyMixin}).
 * <p>
 * The sky's own day (the overworld timeline) is followed: the sun, moon and stars turn with the same easing it uses, the
 * stars fade on its keyframes, and the dawn colour comes in on its sunrise keyframes. The sky colour is a plain dawn blue
 * brought up as the timeline brings it up (the biome's own sky colour isn't known while it's dark).
 */
public final class ZFighterRiteSky {
	/** The hour the rite ends on (the east bright, the sun just under it), and how long the dawn holds. */
	static final long DAWN = 23600L;
	static final int HOLD = 80;
	/** The day timeline's turn of the sun, moon and stars (its cubic bezier). */
	private static final EasingType TURN = EasingType.cubicBezier(0.362F, 0.241F, 0.638F, 0.759F);
	/** The dawn sky, before it's at full light. */
	private static final Vector3f DAWN_SKY = new Vector3f(0.47F, 0.65F, 1.0F);
	/** The stars' brightness through the end of the night: (tick of the day, brightness). */
	private static final float[][] STARS = {{13228, 0.5F}, {22772, 0.5F}, {23032, 0.364F}, {23356, 0.225F}, {23758, 0.101F}, {24092, 0.037F}};
	/** The sky's light through the end of the night: (tick, share). */
	private static final float[][] LIGHT = {{13670, 0.0F}, {22330, 0.0F}, {24133, 1.0F}};
	/** The sunrise colour through the end of the night: (tick, ARGB). */
	private static final long[][] SUNRISE = {{21807, 0x00B23333L}, {22112, 0x1FBB3533L}, {22225, 0x36BE3733L}, {22748, 0xC1CC4733L},
		{22965, 0xECD25133L}, {23159, 0xFED75C33L}, {23272, 0xFEDA6333L}, {23488, 0xE9E07233L}, {23642, 0xCCE47E33L}, {23757, 0xB1E78733L},
		{24071, 0x5FEFA333L}};

	/** Ticks in (-1 = none), how long the night runs, and the hour (tick of the day) it began on. */
	private static int in = -1, ticks;
	private static long from;

	private ZFighterRiteSky() {
	}

	static void start(Minecraft minecraft, int length) {
		if (length <= 0 || minecraft.level == null) {
			stop();
			return;
		}
		ticks = length;
		in = 0;
		from = minecraft.level.getOverworldClockTime() % 24000L;
	}

	static void stop() {
		in = -1;
	}

	/** A tick of it. True on the tick the held dawn ends (the real sky comes back). */
	static boolean tick(Minecraft minecraft) {
		if (in < 0) {
			return false;
		}
		if (minecraft.level == null) {
			in = -1;
			return false;
		}
		if (++in >= ticks + HOLD) {
			in = -1;
			return true;
		}
		return false;
	}

	/** (From {@code ZFighterRiteSkyMixin}) The sky as the rite's night has it this frame. */
	public static void apply(ClientLevel level, float partialTick, SkyRenderState state) {
		if (in < 0) {
			return;
		}
		long target = from <= DAWN ? DAWN : DAWN + 24000L;
		float k = Mth.clamp((in + partialTick) / ticks, 0.0F, 1.0F);
		// eased in and out, as a night seen sped up
		float eased = k * k * (3.0F - 2.0F * k);
		double hour = from + (target - from) * eased;
		double real = level.getOverworldClockTime() % 24000L + partialTick;
		float turn = angle(hour) - angle(real);
		turn = ((turn % 360.0F) + 360.0F) % 360.0F;
		float radians = turn * Mth.DEG_TO_RAD;
		state.sunAngle += radians;
		state.moonAngle += radians;
		state.starAngle += radians;
		double day = hour % 24000.0;
		if (day < 12000.0) {
			day += 24000.0;
		}
		state.starBrightness = (float)along(STARS, day);
		float light = (float)along(LIGHT, day);
		state.skyColor = new Vector3f(state.skyColor).lerp(new Vector3f(DAWN_SKY).mul(light), Math.min(1.0F, k * 4.0F));
		state.sunriseAndSunsetColor = sunrise(day);
	}

	/** The sun's angle (degrees) at {@code hour} of the day, as the day timeline turns it. */
	private static float angle(double hour) {
		double share = ((hour - 6000.0) % 24000.0 + 24000.0) % 24000.0 / 24000.0;
		return 360.0F * TURN.apply((float)share);
	}

	/** A keyframe track's value at {@code day}, straight between keyframes, held past the ends. */
	private static double along(float[][] track, double day) {
		if (day <= track[0][0]) {
			return track[0][1];
		}
		for (int i = 1; i < track.length; i++) {
			if (day <= track[i][0]) {
				double f = (day - track[i - 1][0]) / (track[i][0] - track[i - 1][0]);
				return Mth.lerp(f, track[i - 1][1], track[i][1]);
			}
		}
		return track[track.length - 1][1];
	}

	private static Vector4f sunrise(double day) {
		int i = 1;
		while (i < SUNRISE.length - 1 && day > SUNRISE[i][0]) {
			i++;
		}
		double f = Mth.clamp((day - SUNRISE[i - 1][0]) / (double)(SUNRISE[i][0] - SUNRISE[i - 1][0]), 0.0, 1.0);
		Vector4f a = argb(SUNRISE[i - 1][1]), b = argb(SUNRISE[i][1]);
		return a.lerp(b, (float)f);
	}

	private static Vector4f argb(long c) {
		return new Vector4f((c >> 16 & 0xFF) / 255.0F, (c >> 8 & 0xFF) / 255.0F, (c & 0xFF) / 255.0F, (c >> 24 & 0xFF) / 255.0F);
	}
}
