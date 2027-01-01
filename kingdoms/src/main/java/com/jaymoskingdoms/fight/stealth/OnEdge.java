package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.GuardWatch;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.entity.Mob;

/**
 * Andy's stealth pick m3 (2026-12-17, from the Assassin's Creed AI video): after a search that found no one, a person who
 * fights ({@link GuardWatch#person}) stays on edge for {@link #FOR}. Meanwhile they see a quarter further ({@link #SIGHT},
 * {@link Senses#sight}), make up their mind about what they see faster ({@link #NOTICE}, {@link ThinkFirst}), look up twice
 * as often ({@link #LOOK_UPS}, {@link LookUps}), and a second disturbance sends them straight to look: a faint sound that
 * would only make them stop and listen ({@link Senses#hear}), or a glimpse that would only make them stop and stare
 * ({@link GuardWatch#HEED}). Not saved: a restart calms everyone.
 */
public final class OnEdge {
	/** How long (ticks) they stay on edge. */
	static final long FOR = 20L * 60 * 3;
	/** Sight reach, time to notice and how often they look up, while on edge. */
	static final double SIGHT = 1.25, NOTICE = 0.75, LOOK_UPS = 2.0;

	private static final Map<Mob, Long> UNTIL = new WeakHashMap<>();

	private OnEdge() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> UNTIL.clear());
	}

	/** {@code mob} looked and found no one: on edge from now. */
	static void start(Mob mob) {
		if (GuardWatch.person(mob)) {
			UNTIL.put(mob, mob.level().getGameTime() + FOR);
		}
	}

	/** Whether {@code mob} is on edge just now. */
	public static boolean on(Mob mob) {
		Long until = UNTIL.get(mob);
		return until != null && mob.level().getGameTime() < until;
	}

	static double sight(Mob mob) {
		return on(mob) ? SIGHT : 1.0;
	}

	static double notice(Mob mob) {
		return on(mob) ? NOTICE : 1.0;
	}

	static double lookUps(Mob mob) {
		return on(mob) ? LOOK_UPS : 1.0;
	}
}
