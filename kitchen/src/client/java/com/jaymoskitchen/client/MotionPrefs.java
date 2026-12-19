package com.jaymoskitchen.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The player's own motion settings, for Kitchen's own camera movers (the cold shiver, {@code ShiverView}): Reduced motion and
 * the screen shake strength. With Jaymo's Powers (Reason) they're Powers' ({@code MotionSettings}, {@code ScreenShake}), the
 * switches on its Settings page; alone (Vanilla+) they're Kitchen's own copies in the pw package (Reduced motion in Video
 * Settings). Andy's accessibility picks, 2026-12-19.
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
			return com.jaymoskitchen.pw.client.MotionSettings.reduced();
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
			return Math.max(0.0F, com.jaymoskitchen.pw.client.ScreenShake.intensity());
		}
		try {
			return Math.max(0.0F, (float)INTENSITY.invokeExact());
		} catch (Throwable e) {
			return 1.0F;
		}
	}
}
