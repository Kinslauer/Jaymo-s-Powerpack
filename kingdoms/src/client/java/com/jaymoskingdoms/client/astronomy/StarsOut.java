package com.jaymoskingdoms.client.astronomy;

import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * The stars that have gone out (Andy's pick, 2026-12-28: "stars go out"): some of them for every world lost to an incursion, or
 * broken with people on it (Jaymo's Powers' {@code incursion.Pace#dark}). They go in an order of their own, always the same, each
 * fading as its turn comes. The stars the constellations are drawn with stay to the last and are never taken, so there's always
 * something left to find, and at the worst nothing but them.
 */
final class StarsOut {
	/** A star's fade is this much of all of them going; the share that goes in a tick while somebody watches. */
	private static final float FADE = 0.02F, PER_TICK = 0.0005F;
	/** Joining, the sky is as it is already for this long (ticks), not seen to go. */
	private static final int SETTLES = 200;

	/** By a star's place in the catalog: when it goes (0-1), or past 1 for never. */
	private static float @Nullable [] turns;
	private static float dark;
	private static int here;

	private static @Nullable MethodHandle asked;
	private static boolean looked;

	private StarsOut() {
	}

	/** Each tick there's a sky over the player. */
	static void tick() {
		float to = said();
		dark = here++ < SETTLES || to < dark ? to : Math.min(to, dark + PER_TICK);
	}

	static void clear() {
		dark = 0.0F;
		here = 0;
	}

	/** How much of star {@code index}'s light is left (0-1). */
	static float left(int index) {
		if (dark <= 0.0F) {
			return 1.0F;
		}
		return left(turns()[index], dark);
	}

	static float left(float turn, float dark) {
		return Math.clamp((turn - dark) / FADE + 1.0F, 0.0F, 1.0F);
	}

	private static float[] turns() {
		float[] made = turns;
		if (made == null) {
			List<Star> stars = StarCatalog.stars();
			made = new float[stars.size()];
			for (int i = 0; i < made.length; i++) {
				// (its number well stirred, so neighbours in the catalog don't go together)
				int h = stars.get(i).hip() * 0x9E3779B9;
				h ^= h >>> 15;
				h *= 0x85EBCA6B;
				made[i] = FADE + ((h ^ h >>> 13) >>> 8) / (float)(1 << 24);
			}
			for (Constellation figure : Constellations.all()) {
				for (int[] segment : figure.segments()) {
					made[segment[0]] = made[segment[1]] = 2.0F;
				}
			}
			turns = made;
		}
		return made;
	}

	private static float said() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					asked = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.incursion.Pace"), "dark", MethodType.methodType(float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers doesn't say which stars are out (older Powers?)", e);
				}
			}
		}
		if (asked == null) {
			return 0.0F;
		}
		try {
			return (float)asked.invokeExact();
		} catch (Throwable e) {
			return 0.0F;
		}
	}
}
