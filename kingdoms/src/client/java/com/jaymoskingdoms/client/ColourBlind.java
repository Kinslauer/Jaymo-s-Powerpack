package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Kingdoms' colour cues under Powers' Colour-blind colours switch ({@code WoundColours.on}, the one switch for the wounds
 * panel and the fight; Andy's accessibility picks, 2026-12-19: one switch for every colour cue). With it on, the cues that
 * tell things apart by red, green and orange alone take Okabe and Ito's colours, which stay apart for every kind of colour
 * blindness:
 * <ul>
 * <li>A Stoneborn's Seismic Sense ({@code StoneSenseColorMixin}): hostile vermillion, the rest sky blue, players reddish
 * purple (ore keeps its gold).</li>
 * <li>Laid plans' ghosts ({@link PlanGhosts}): a missing block sky blue, a wrong one reddish purple, an extra one yellow.</li>
 * </ul>
 * Without Powers (no switch), the colours are as designed.
 */
public final class ColourBlind {
	private static final MethodHandle ON;

	static {
		MethodHandle on = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				on = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.wounds.WoundColours"), "on",
					MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				on = null;
			}
		}
		ON = on;
	}

	/** Okabe and Ito's vermillion, sky blue, reddish purple and yellow. */
	static final int VERMILLION = 0xD55E00, SKY = 0x56B4E9, PURPLE = 0xCC79A7, YELLOW = 0xF0E442;

	private ColourBlind() {
	}

	/** Whether the Colour-blind colours switch is on. */
	public static boolean on() {
		if (ON == null) {
			return false;
		}
		try {
			return (boolean)ON.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/** A Seismic Sense colour ({@code StoneSense}) as it shows (RGB). */
	public static int stone(int rgb) {
		if (!on()) {
			return rgb;
		}
		return switch (rgb & 0xFFFFFF) {
			case com.jaymoskingdoms.StoneSense.HOSTILE -> VERMILLION;
			case com.jaymoskingdoms.StoneSense.NEUTRAL -> SKY;
			case com.jaymoskingdoms.StoneSense.PLAYER -> PURPLE;
			default -> rgb;
		};
	}

	/** A plan ghost's tint (ARGB) as it shows: its alpha kept, its colour swapped. */
	public static int plan(int argb, int missing, int wrong, int extra) {
		if (!on()) {
			return argb;
		}
		int alpha = argb & 0xFF000000;
		if (argb == missing) {
			return alpha | SKY;
		}
		if (argb == wrong) {
			return alpha | PURPLE;
		}
		if (argb == extra) {
			return alpha | YELLOW;
		}
		return argb;
	}
}
