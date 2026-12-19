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
	private static final MethodHandle REDUCED, INTENSITY;

	static {
		MethodHandle reduced = null, intensity = null;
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
		}
		REDUCED = reduced;
		INTENSITY = intensity;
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
}
