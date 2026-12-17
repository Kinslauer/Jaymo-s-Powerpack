package com.jaymospowers.compat;

import com.jaymospowers.core.FlowingFluidsPreset;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Keeps Flowing Fluids' water moving only near players ({@link FlowingFluidsPreset#REACH}, Andy's picks 2026-12-10:
 * "auto performance on, water only moves within 64 blocks of a player"; cut to 32 on 2026-12-11 for server time). Its auto performance sets that distance itself
 * as the server's load changes: each step resets it to "everywhere" (its lower qualities then set 80 or 160, still
 * further than ours). So at the start of every tick, before any water ticks, a distance of "everywhere" or further than
 * ours is brought back to ours (once every 5 seconds left each step's water ticking everywhere until the next look).
 * Its config is reached by reflection ({@code FlowingFluids.config}, a public static field it may swap for a new
 * object), so Powers builds and runs without it.
 */
public final class FlowingFluidsCompat {
	private static Field config, reach;

	private FlowingFluidsCompat() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("flowing_fluids")) {
			return;
		}
		com.jaymospowers.water.VillageFountains.init();
		try {
			config = Class.forName("traben.flowing_fluids.FlowingFluids").getField("config");
			reach = config.getType().getField("playerBlockDistanceForFlowing");
		} catch (ReflectiveOperationException | LinkageError e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Flowing Fluids' config wasn't found; its water moves as far as it likes", e);
			return;
		}
		// its auto performance changes the distance at the end of a tick; this runs before the next one's water ticks
		ServerTickEvents.START_SERVER_TICK.register(server -> keepNear());
	}

	private static void keepNear() {
		try {
			Object now = config.get(null);
			if (now != null) {
				int distance = reach.getInt(now);
				if (distance == 0 || distance > FlowingFluidsPreset.REACH) {
					reach.setInt(now, FlowingFluidsPreset.REACH);
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// left as it is
		}
	}
}
