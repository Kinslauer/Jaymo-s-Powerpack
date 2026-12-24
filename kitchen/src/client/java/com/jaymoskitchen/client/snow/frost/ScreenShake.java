package com.jaymoskitchen.client.snow.frost;

import com.jaymoskitchen.snow.Snow;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Snow's shakes, all sent to the pack's one shake system: Jaymo's Powers' when it's installed (by reflection), else
 * Kitchen's own port of it. Both already follow the player's shake strength and Reduced motion.
 */
public final class ScreenShake {
	/** His shakes swung further than ours are tuned for. */
	private static final float SHARE = 0.6F;
	private static final @Nullable MethodHandle POWERS = powers();

	private ScreenShake() {
	}

	private static @Nullable MethodHandle powers() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.ScreenShake"), "add",
				MethodType.methodType(void.class, float.class, int.class, Vec3.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			Snow.LOGGER.warn("Jaymo's Powers' screen shake not found: snow won't shake the view", e);
			return null;
		}
	}

	/** Shakes the view by up to {@code degrees} over {@code millis}. */
	public static void shake(float degrees, long millis) {
		int ticks = Math.max(1, Math.round(millis / 50.0F));
		if (POWERS != null) {
			try {
				POWERS.invokeExact(degrees * SHARE, ticks, (Vec3) null);
			} catch (Throwable e) {
				Snow.LOGGER.debug("Snow shake failed", e);
			}
		} else if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			com.jaymoskitchen.pw.client.ScreenShake.add(degrees * SHARE, ticks, null);
		}
	}

	/** A low rumble, asked for again each tick it lasts. */
	public static void setRumble(float degrees) {
		if (degrees > 0.0F) {
			shake(degrees, 150L);
		}
	}
}
