package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/**
 * The red sky under an {@link Incursion}: from when the falling world starts closing in, the sky and the far haze of the
 * world it falls on go redder until the two meet, and in the last seconds paler. Only what's seen changes, not the light mobs go by.
 * And everywhere, for good, the stars are fainter for every world that's gone ({@link Pace#dark()}).
 */
public final class FallingSky {
	/** The sky's red and the haze's, and how much of each there is as the worlds touch (0-1). */
	private static final int RED = 0x7A1E16, HAZE = 0xA8482C, WHITE = 0xFFF0DC;
	private static final float MOST_SKY = 0.8F, MOST_HAZE = 0.55F, MOST_WHITE = 0.45F, MOST_WHITE_HAZE = 0.25F;

	private FallingSky() {
	}

	/** How red {@code level}'s sky is now (0-1). */
	private static float red(Level level) {
		if (!level.isClientSide()) {
			return 0.0F;
		}
		Incursion.State state = Incursion.seen(level);
		if (!state.closing()) {
			return 0.0F;
		}
		return (float) Mth.clamp(1.0 - state.gap() / Incursion.CLOSING, 0.0, 1.0);
	}

	/** How white it is, over the last ten seconds as the skies meet (0-1). In low-end mode this is all that's seen of it. */
	private static float white(Level level) {
		Incursion.State state = level.isClientSide() ? Incursion.seen(level) : Incursion.State.QUIET;
		return Scorch.met(state) ? (float) Mth.clamp(1.0 - state.gap() / (Incursion.PACE * Scorch.LASTS), 0.0, 1.0) : 0.0F;
	}

	/** Whether {@code level} is the world {@code target}. */
	static boolean on(Level level, int target) {
		if (target == SpaceFlight.HOME) {
			return level.dimension() == Level.OVERWORLD;
		}
		return target >= 0 && target < ZFighterSpace.DESTS.length && ZFighterSpace.DESTS[target].level() == level.dimension();
	}

	/** (From the environment's own layers, for every level as it's made.) */
	public static void addLayers(EnvironmentAttributeSystem.Builder builder, Level level) {
		if (!level.isClientSide()) {
			return;
		}
		builder.addTimeBasedLayer(EnvironmentAttributes.STAR_BRIGHTNESS, (stars, tick) -> stars * (1.0F - Pace.dark()));
		Vector3f red = ARGB.vector3fFromRGB24(RED), haze = ARGB.vector3fFromRGB24(HAZE), white = ARGB.vector3fFromRGB24(WHITE);
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (sky, tick) -> {
			float r = red(level) * MOST_SKY;
			return r <= 0.0F ? sky : ARGB.srgbLerp(white(level) * MOST_WHITE, ARGB.srgbLerp(r, sky, red), white);
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (fog, tick) -> {
			float r = red(level) * MOST_HAZE;
			return r <= 0.0F ? fog : ARGB.srgbLerp(white(level) * MOST_WHITE_HAZE, ARGB.srgbLerp(r, fog, haze), white);
		});
	}
}
