package com.jaymoskingdoms.bomd;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Things to do some ticks from now: a boss's own (each boss ticks its own on the server) or a level's (blocks that wake a
 * boss a while after they're touched, a death pillar that keeps rising after its boss is gone). After Bosses of Mass
 * Destruction's {@code EventScheduler}, {@code TimedEvent} and its world event scheduler component (LGPL-3.0, miyo6032),
 * rewritten for 26.3 without Cardinal Components: a level's run from Fabric's level tick and are dropped with the server.
 */
public final class Events {
	private static final Map<ResourceKey<Level>, Events> LEVELS = new HashMap<>();
	private static final BooleanSupplier NEVER = () -> false;

	private final List<Timed> events = new ArrayList<>();
	private final List<Timed> added = new ArrayList<>();

	static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			Events events = LEVELS.get(level.dimension());
			if (events != null) {
				events.tick();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LEVELS.clear());
	}

	/** The things {@code level} has to do (not saved: a world closed mid-way forgets them). */
	public static Events of(ServerLevel level) {
		return LEVELS.computeIfAbsent(level.dimension(), k -> new Events());
	}

	/** Runs {@code run} once, {@code delay} ticks from now. */
	public void add(int delay, Runnable run) {
		this.add(delay, 1, run, NEVER);
	}

	/** Runs {@code run} once, {@code delay} ticks from now, unless {@code cancel} says otherwise by then. */
	public void add(int delay, Runnable run, BooleanSupplier cancel) {
		this.add(delay, 1, run, cancel);
	}

	/** Runs {@code run} each tick for {@code duration} ticks, starting {@code delay} ticks from now, while {@code cancel} is false. */
	public void add(int delay, int duration, Runnable run, BooleanSupplier cancel) {
		this.added.add(new Timed(Math.max(0, delay), Math.max(1, duration), run, cancel));
	}

	/** Runs {@code run} each tick until {@code until} is true. */
	public void until(BooleanSupplier until, Runnable run) {
		this.added.add(new Timed(0, Integer.MAX_VALUE, run, until));
	}

	public void clear() {
		this.events.clear();
		this.added.clear();
	}

	public boolean isEmpty() {
		return this.events.isEmpty() && this.added.isEmpty();
	}

	public void tick() {
		this.events.addAll(this.added);
		this.added.clear();
		Iterator<Timed> it = this.events.iterator();
		while (it.hasNext()) {
			Timed t = it.next();
			if (t.cancel.getAsBoolean()) {
				it.remove();
				continue;
			}
			if (t.age >= t.delay) {
				t.run.run();
			}
			t.age++;
			if (t.duration != Integer.MAX_VALUE && t.age >= t.delay + t.duration) {
				it.remove();
			}
		}
	}

	private static final class Timed {
		final int delay, duration;
		final Runnable run;
		final BooleanSupplier cancel;
		int age;

		Timed(int delay, int duration, Runnable run, BooleanSupplier cancel) {
			this.delay = delay;
			this.duration = duration;
			this.run = run;
			this.cancel = cancel;
		}
	}
}
