package com.jaymoskingdoms.bosses;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The steps of a summoning that wait a few ticks (the throne's, a sanctum altar's, the abyssal beacon's rite, a boss's
 * falling stone landing): run on the server tick once their time comes, in their level. Ported from Celestial Ascent's
 * {@code Scheduler} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}). Held in memory only: a rite cut
 * off by the server stopping is simply not finished (what it would have summoned isn't, and the offering is spent).
 */
public final class BossRites {
	private record Step(ServerLevel level, long at, Runnable run) {
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static boolean registered;

	private BossRites() {
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(BossRites::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STEPS.clear());
	}

	/** Runs {@code run} {@code delay} ticks from now in {@code level}. */
	public static void later(ServerLevel level, int delay, Runnable run) {
		STEPS.add(new Step(level, level.getGameTime() + Math.max(1, delay), run));
	}

	private static void tick(MinecraftServer server) {
		if (STEPS.isEmpty()) {
			return;
		}
		List<Step> due = new ArrayList<>();
		for (Iterator<Step> it = STEPS.iterator(); it.hasNext();) {
			Step s = it.next();
			if (s.level().getGameTime() >= s.at()) {
				it.remove();
				due.add(s);
			}
		}
		// (run after the sweep: a step may ask for another)
		for (Step s : due) {
			s.run().run();
		}
	}
}
