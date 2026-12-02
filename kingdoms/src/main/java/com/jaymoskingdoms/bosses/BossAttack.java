package com.jaymoskingdoms.bosses;

import net.minecraft.world.entity.LivingEntity;

/**
 * One move of a {@link StagedBoss}, built in a chain, e.g.
 * {@code BossAttack.of("slam").stage(1).cooldown(80).duration(40).range(0, 6).onTick((b, t, i) -> ...)}. Its id is also
 * the name of its triggered animation ({@code attack.<id>}) unless {@link #animation} names another. Ported from Celestial
 * Ascent by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 */
public final class BossAttack {
	@FunctionalInterface
	public interface Tick {
		void run(StagedBoss boss, LivingEntity target, int tick);
	}

	@FunctionalInterface
	public interface Check {
		boolean test(StagedBoss boss, LivingEntity target);
	}

	public final String id;
	int minStage = 0;
	int maxStage = Integer.MAX_VALUE;
	int cooldown = 60;
	int duration = 20;
	int weight = 10;
	double minRange = 0;
	double maxRange = 64;
	boolean locksMovement = true;
	boolean animated = true;
	String animation;
	Check extra = (b, t) -> true;
	Tick onStart = (b, t, i) -> {
	};
	Tick onTick = (b, t, i) -> {
	};
	Tick onEnd = (b, t, i) -> {
	};

	private BossAttack(String id) {
		this.id = id;
		this.animation = "attack." + id;
	}

	public static BossAttack of(String id) {
		return new BossAttack(id);
	}

	/** Usable from this stage on (0 is the first stage, 1 the second, 2 the third). */
	public BossAttack stage(int min) {
		this.minStage = min;
		return this;
	}

	public BossAttack stages(int min, int max) {
		this.minStage = min;
		this.maxStage = max;
		return this;
	}

	public BossAttack cooldown(int ticks) {
		this.cooldown = ticks;
		return this;
	}

	public BossAttack duration(int ticks) {
		this.duration = ticks;
		return this;
	}

	public BossAttack weight(int w) {
		this.weight = w;
		return this;
	}

	public BossAttack range(double min, double max) {
		this.minRange = min;
		this.maxRange = max;
		return this;
	}

	/** The boss keeps walking while it does this. */
	public BossAttack mobile() {
		this.locksMovement = false;
		return this;
	}

	public BossAttack noAnimation() {
		this.animated = false;
		return this;
	}

	/** Plays another of the model's animations instead of {@code attack.<id>}. */
	public BossAttack animation(String name) {
		this.animation = name;
		return this;
	}

	public BossAttack when(Check c) {
		this.extra = c;
		return this;
	}

	public BossAttack onStart(Tick t) {
		this.onStart = t;
		return this;
	}

	public BossAttack onTick(Tick t) {
		this.onTick = t;
		return this;
	}

	public BossAttack onEnd(Tick t) {
		this.onEnd = t;
		return this;
	}

	boolean usable(StagedBoss boss, LivingEntity target, int stage) {
		if (stage < this.minStage || stage > this.maxStage) {
			return false;
		}
		double d = boss.distanceTo(target);
		return d >= this.minRange && d <= this.maxRange && this.extra.test(boss, target);
	}
}
