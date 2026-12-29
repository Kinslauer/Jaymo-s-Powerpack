package com.jaymoskingdoms.starlight.boss;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A boss's moves, one at a time: our rewrite of Eternal Starlight's {@code BehaviorManager} (MIT, LeoMinecraftModding).
 * With no move running it picks one that can start, from the most urgent (lowest priority number) that has any, at
 * random among those; a running move ticks until it can't go on or its time is up, then stops (and may lead into
 * another). Each move rests for its cooldown once started.
 */
public final class Behaviors<T extends StarlightBoss> {
	private final T boss;
	private final List<Phase<T>> all;
	private final TreeMap<Integer, List<Phase<T>>> byPriority = new TreeMap<>();
	private final Map<Integer, Integer> cooldowns = new HashMap<>();

	@SafeVarargs
	public Behaviors(T boss, Phase<T>... phases) {
		this.boss = boss;
		this.all = List.of(phases);
		for (Phase<T> p : phases) {
			this.byPriority.computeIfAbsent(p.priority, k -> new ArrayList<>()).add(p);
		}
	}

	public void tick() {
		int state = this.boss.behaviorState();
		if (state == 0) {
			for (List<Phase<T>> phases : this.byPriority.values()) {
				List<Phase<T>> ready = phases.stream().filter(p -> p.canStart(this.boss, this.ready(p.id))).toList();
				if (!ready.isEmpty()) {
					this.start(ready.get(this.boss.getRandom().nextInt(ready.size())));
					break;
				}
			}
		} else {
			Phase<T> active = this.get(state);
			if (active == null) {
				this.boss.setBehaviorState(0);
			} else if (!active.canContinue(this.boss) || this.boss.behaviorTicks() > active.duration) {
				this.stop(active);
			} else {
				active.tick(this.boss);
				this.boss.setBehaviorTicks(this.boss.behaviorTicks() + 1);
			}
		}
		this.rest();
	}

	/** Every move a tick nearer to rested: called beside {@link #tick}, they rest half as long. */
	public void rest() {
		this.cooldowns.replaceAll((id, left) -> Math.max(0, left - 1));
	}

	/** Whether a move has rested. */
	public boolean ready(int id) {
		return this.cooldowns.getOrDefault(id, 0) <= 0;
	}

	public Phase<T> get(int id) {
		for (Phase<T> p : this.all) {
			if (p.id == id) {
				return p;
			}
		}
		return null;
	}

	/** Starts a move by its id, if it has one. */
	public void start(int id) {
		Phase<T> p = this.get(id);
		if (p != null) {
			this.start(p);
		}
	}

	/** Goes straight from the running move into another, whether or not that one has rested. */
	public void follow(int id) {
		Phase<T> active = this.get(this.boss.behaviorState());
		if (active != null) {
			active.onStop(this.boss);
		}
		this.start(id);
	}

	/** Starts a move by its id if it has rested; else it stands idle. */
	public void startIfReady(int id) {
		if (id != 0 && this.ready(id)) {
			this.start(id);
		}
	}

	private void start(Phase<T> p) {
		this.boss.setBehaviorState(p.id);
		this.boss.setBehaviorTicks(0);
		p.onStart(this.boss);
		this.cooldowns.put(p.id, p.cooldown);
	}

	private void stop(Phase<T> p) {
		this.boss.setBehaviorState(0);
		this.boss.setBehaviorTicks(0);
		int next = p.next(this.boss, this);
		p.onStop(this.boss);
		if (next < 0) {
			return;
		}
		if (p.forced) {
			this.start(next);
		} else {
			this.startIfReady(next);
		}
	}

	/** One move: its id (synced, for the model), priority, length and rest (ticks). */
	public abstract static class Phase<T extends StarlightBoss> {
		final int id, priority, duration, cooldown;
		/** Whether the move it leads into starts even if that one hasn't rested. */
		boolean forced;

		protected Phase(int id, int priority, int duration, int cooldown) {
			this.id = id;
			this.priority = priority;
			this.duration = duration;
			this.cooldown = cooldown;
		}

		/** Leads into its next move whether or not that one has rested. */
		protected Phase<T> forced() {
			this.forced = true;
			return this;
		}

		public abstract boolean canStart(T boss, boolean rested);

		public void onStart(T boss) {
		}

		public abstract void tick(T boss);

		public boolean canContinue(T boss) {
			return true;
		}

		public void onStop(T boss) {
		}

		/** The move this one leads into when it stops (-1 or 0: none). */
		public int next(T boss, Behaviors<T> behaviors) {
			return -1;
		}
	}
}
