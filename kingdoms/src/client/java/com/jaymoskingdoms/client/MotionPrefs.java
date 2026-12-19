package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The player's own motion settings, kept by Jaymo's Powers (optional): Reduced motion ({@code MotionSettings.reduced}) and
 * the screen shake strength ({@code ScreenShake.intensity}, 0 to 2, from the Settings page's slider). Kingdoms' own camera
 * movers (earthquakes and the Last Bell's visions in {@link com.jaymoskingdoms.client.disasters.CalamitiesClient#shake},
 * the roll of a lean in {@code CameraLeanMixin}) follow them, so one switch stills every moving view in the pack (Andy's
 * accessibility picks, 2026-12-19). Without Powers: motion as designed.
 */
public final class MotionPrefs {
	private static final MethodHandle REDUCED, INTENSITY, FILM_ALLOWS, FILM_SKIPPED, FILM_CUT;

	static {
		MethodHandle reduced = null, intensity = null, allows = null, skipped = null, cut = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				reduced = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.MotionSettings"), "reduced",
					MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				reduced = null;
			}
			try {
				intensity = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.ScreenShake"), "intensity",
					MethodType.methodType(float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				intensity = null;
			}
			try {
				Class<?> films = Class.forName("com.jaymospowers.client.FilmPrefs");
				allows = MethodHandles.publicLookup().findStatic(films, "allows", MethodType.methodType(boolean.class, boolean.class));
				skipped = MethodHandles.publicLookup().findStatic(films, "skipped", MethodType.methodType(boolean.class));
				cut = MethodHandles.publicLookup().findStatic(films, "cut", MethodType.methodType(float.class, float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				allows = skipped = cut = null;
			}
		}
		REDUCED = reduced;
		INTENSITY = intensity;
		FILM_ALLOWS = allows;
		FILM_SKIPPED = skipped;
		FILM_CUT = cut;
	}

	private MotionPrefs() {
	}

	/** Whether the player has Reduced motion on. */
	public static boolean reduced() {
		if (REDUCED == null) {
			return false;
		}
		try {
			return (boolean)REDUCED.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/** What a shake of the view is multiplied by: 0 with Reduced motion on, else the player's shake strength (1 as designed). */
	public static float shake() {
		if (reduced()) {
			return 0.0F;
		}
		if (INTENSITY == null) {
			return 1.0F;
		}
		try {
			return Math.max(0.0F, (float)INTENSITY.invokeExact());
		} catch (Throwable e) {
			return 1.0F;
		}
	}

	/**
	 * Whether a film plays, by Powers' Films setting ({@code FilmPrefs}): {@code own} for one of something you did yourself,
	 * false for one you only witness. Without Powers, all play. (Andy's accessibility picks, 2026-12-19)
	 */
	public static boolean filmAllows(boolean own) {
		if (FILM_ALLOWS == null) {
			return true;
		}
		try {
			return (boolean)FILM_ALLOWS.invokeExact(own);
		} catch (Throwable e) {
			return true;
		}
	}

	/** Whether Powers' skip key (Skip Film) was pressed since last asked; every press waiting is taken. */
	public static boolean filmSkipped() {
		if (FILM_SKIPPED == null) {
			return false;
		}
		try {
			return (boolean)FILM_SKIPPED.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/** A moving shot's progress {@code t} (0 to 1): as it is, or with Reduced motion on, its start, then its end from halfway. */
	public static float filmCut(float t) {
		if (FILM_CUT == null) {
			return t;
		}
		try {
			return (float)FILM_CUT.invokeExact(t);
		} catch (Throwable e) {
			return t;
		}
	}
}
