package com.jaymoskingdoms;

import java.lang.reflect.Field;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * Builders' work that leaves the water it replaces where it was. Flowing Fluids (LGPL-3.0, shipped unchanged) moves the
 * water a placed block replaces somewhere else, up its column first and then out to any air it can reach. When the pattern
 * books' Lost Castle beside Selcrest had its footing laid down into the sea (2026-12-23), the sea it pushed aside went up
 * into the castle: pooled against its walls, lying on its floors and running off its roofs, and the server stood 8 s.
 * Flowing Fluids skips that while it moves water itself ({@code FlowingFluids.isManeuveringFluids}, a public static flag);
 * it is held so while a seat is raised, so a block laid in water takes its place as in the game without the mod. Read by
 * reflection, so Kingdoms runs without the mod.
 */
final class StillWater {
	private static @Nullable Field flag;
	private static boolean looked;

	private StillWater() {
	}

	/** {@code work}'s answer, worked with Flowing Fluids' displacing held off. */
	static <T> T hold(Supplier<T> work) {
		Field f = flag();
		if (f == null) {
			return work.get();
		}
		boolean was = get(f);
		set(f, true);
		try {
			return work.get();
		} finally {
			set(f, was);
		}
	}

	/** {@link #hold(Supplier)} for work with no answer. */
	static void hold(Runnable work) {
		hold(() -> {
			work.run();
			return null;
		});
	}

	private static @Nullable Field flag() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("flowing_fluids")) {
				try {
					flag = Class.forName("traben.flowing_fluids.FlowingFluids").getField("isManeuveringFluids");
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Flowing Fluids' displacing flag wasn't found; water a seat is built into is pushed aside", e);
				}
			}
		}
		return flag;
	}

	private static boolean get(Field f) {
		try {
			return f.getBoolean(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static void set(Field f, boolean on) {
		try {
			f.setBoolean(null, on);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// left as it is
		}
	}
}
