package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.PowersCompat;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * People hold a guard line (Andy, 2026-12-17: "itd be nice if i threw an attack at a low guarding opponent's head or
 * unguarded torso for increased hit chance and benefit"; his picks g1 to g3). Anyone who already raises a blade or a shield
 * in a fight ({@link MobShields#guardHand}, a person) holds it high, in the middle or low (Powers' {@code GuardStances},
 * which draws the raised guard on it and lets a blow on another line past it: {@code OpenLines}). How they pick and change
 * it goes by their {@link FightSkill}, and every one of them has habits of their own (a shield is held in the middle only,
 * as a player's is: Andy, 2026-12-21, "the shield only having a middle guard"; {@link #shielded}) (Andy's g3 note: "vary all these
 * among all npcs applicable"), rolled from who they are:
 * <ul>
 * <li>A favourite line, most often the middle, that they take up and drift back to.</li>
 * <li>{@link FightSkill#GREEN}: they hold it, and some now and then shift to another for no reason, some never.</li>
 * <li>{@link FightSkill#TRAINED} and up: after you hit one line a few times running they move to cover it, a beat late;
 * fewer hits and less late the better they are, and some are stubborn and don't.</li>
 * <li>{@link FightSkill#MASTER}: they also read your aim, moving to cover where you're looking to strike before you do.</li>
 * <li>{@link FightSkill#TRAINED} and up bite on a feint (Andy's a4): they move at once to the line it showed, which leaves the
 * others open for your real blow.</li>
 * <li>Sides (Andy's KingdomCome pick n1, 2026-12-18): on the middle line they hold the weapon on their left or right (Powers'
 * {@code Sides}, which flips it with each blow they throw). Green ones now and then swap it on a whim; trained and up move
 * it to cover the side your middle blows keep coming from, by the same habits as the line ({@link NpcSides} has the parry).</li>
 * </ul>
 */
final class NpcGuardLines {
	static final int HIGH = 1, MID = 0, LOW = -1, NONE = Integer.MIN_VALUE;
	/** Hits on one line this close together count as running (ticks). */
	static final int RUNNING = 100;
	/** How often a master looks at where you're aiming (ticks). */
	static final int READ_EVERY = 10;
	/** By step ({@link FightSkill}): the hits on one line before they move to it (least, and how many more at most). */
	private static final int[] HITS_LEAST = {0, 2, 1, 1}, HITS_MORE = {0, 1, 1, 0};
	/** By step: how late they move (ticks, least and most). */
	private static final int[] LAG_LEAST = {0, 14, 8, 5}, LAG_MOST = {0, 30, 18, 12};
	/** By step: the chance they don't move at all (least and most). */
	private static final float[] STUBBORN_LEAST = {1.0F, 0.15F, 0.05F, 0.0F}, STUBBORN_MOST = {1.0F, 0.4F, 0.25F, 0.12F};
	/**
	 * By step: the chance they follow the line a feint showed (least and most; Andy's a4). The keener the eye the more
	 * often a fighter sees a feint for what it is, so the best bite a little less.
	 */
	private static final float[] BITE_LEAST = {0.0F, 0.8F, 0.65F, 0.45F}, BITE_MOST = {0.0F, 1.0F, 0.9F, 0.8F};
	/** A master's chance to follow your aim each look (least and most). */
	static final float READ_LEAST = 0.35F, READ_MOST = 0.8F;
	/** A green fighter's whim: how often it may change line for nothing (ticks), and the most likely it does then. */
	static final int FIDGET_LEAST = 120, FIDGET_MOST = 360;
	static final float FIDGET_CHANCE = 0.6F;
	/** Left alone this long on a line it moved to (ticks, least and most), a trained fighter goes back to its favourite. */
	static final int DRIFT_LEAST = 120, DRIFT_MOST = 300;

	/** Who they are: rolls in [0, 1), each read through the step they're at now. */
	private record Habit(int favourite, float hits, float lag, float stubborn, float read, float fidget, float fidgetEvery, float drift,
		float bite) {
		static Habit of(Mob mob) {
			Random r = new Random(mob.getUUID().getMostSignificantBits() * 31L ^ mob.getUUID().getLeastSignificantBits() ^ 0x6A41L);
			float pick = r.nextFloat();
			int favourite = pick < 0.5F ? MID : pick < 0.75F ? HIGH : LOW;
			return new Habit(favourite, r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat(),
				r.nextFloat());
		}
	}

	private static final class State {
		final Habit habit;
		int line;
		int pending = NONE;
		long pendingAt, nextFidget = Long.MIN_VALUE, nextRead, lastHitAt = Long.MIN_VALUE / 2, movedAt;
		int lastHitLine = NONE, running, bitAt = NONE;
		/** (n1) The middle side your blows came from last, how many running, and a move to cover it on its way. */
		int lastHitSide = NONE, sideRunning, pendingSide = NONE;
		long lastSideAt = Long.MIN_VALUE / 2, pendingSideAt;

		State(Habit habit) {
			this.habit = habit;
			this.line = habit.favourite();
		}
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private NpcGuardLines() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(NpcGuardLines::hit);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** Whether {@code mob} holds a guard line: a person who raises a blade or a shield in a fight (Andy's g1). */
	static boolean holds(Mob mob) {
		return FightStances.person(mob) && MobShields.guardHand(mob) != null;
	}

	/** {@link FightStances#aiStep}: {@code mob} is fighting {@code foe}: picks or moves its line. */
	static void aiStep(Mob mob, LivingEntity foe, long now) {
		if (!holds(mob) || !PowersCompat.guardLines()) {
			clear(mob);
			return;
		}
		if (shielded(mob)) {
			// (a shield holds the middle guard only, a player's too: Powers' GuardSets; it still stops every line)
			// (kept in STATES all the same, so the line goes with the fight: clear)
			State held = STATES.computeIfAbsent(mob, m -> new State(Habit.of(m)));
			held.line = MID;
			held.pending = NONE;
			PowersCompat.guardLine(mob, MID);
			return;
		}
		State s = STATES.computeIfAbsent(mob, m -> new State(Habit.of(m)));
		Habit h = s.habit;
		int step = Math.clamp(FightSkill.of(mob), FightSkill.GREEN, FightSkill.MASTER);
		if (s.pending != NONE && now >= s.pendingAt) {
			s.line = s.pending;
			s.pending = NONE;
			s.movedAt = now;
		}
		if (s.pendingSide != NONE && now >= s.pendingSideAt) {
			PowersCompat.sideCover(mob, s.pendingSide);
			s.pendingSide = NONE;
		}
		if (step == FightSkill.GREEN) {
			// (the untrained hold theirs; some change it now and then on a whim)
			if (s.nextFidget == Long.MIN_VALUE) {
				s.nextFidget = now + fidgetEvery(h);
			} else if (now >= s.nextFidget) {
				s.nextFidget = now + fidgetEvery(h);
				if (mob.getRandom().nextFloat() < h.fidget() * FIDGET_CHANCE) {
					if (s.line == MID && mob.getRandom().nextBoolean()) {
						// (n1) or the weapon to its other side, on the same line
						PowersCompat.sideCover(mob, mob.getRandom().nextBoolean() ? PowersCompat.SIDE_LEFT : PowersCompat.SIDE_RIGHT);
					} else {
						int other = mob.getRandom().nextInt(2) == 0 ? -1 : 1;
						s.line = Math.floorMod(s.line + other + 1, 3) - 1;
					}
					s.movedAt = now;
				}
			}
		} else {
			int feint = PowersCompat.feintLine(mob);
			if (feint >= LOW && feint <= HIGH && feint != s.line && feint != s.bitAt) {
				// (a4: a trained fighter follows the line your feint showed, at once; most bite, some see through it)
				s.bitAt = feint;
				if (mob.getRandom().nextFloat() < Mth.lerp(h.bite(), BITE_LEAST[step], BITE_MOST[step])) {
					s.line = feint;
					s.pending = NONE;
					s.movedAt = now;
				}
			} else if (feint == NONE) {
				s.bitAt = NONE;
			}
			if (s.pending == NONE && foe instanceof Player && step == FightSkill.MASTER && now >= s.nextRead) {
				// (a master reads where you mean to strike)
				s.nextRead = now + READ_EVERY;
				int aim = PowersCompat.lineAgainst(mob, foe);
				if (aim >= LOW && aim <= HIGH && aim != s.line && mob.getRandom().nextFloat() < Mth.lerp(h.read(), READ_LEAST, READ_MOST)) {
					move(s, aim, step, now);
				}
			}
			if (s.pending == NONE && s.line != h.favourite() && now - Math.max(s.lastHitAt, s.movedAt) > drift(h)) {
				// (left alone, back to the line it likes)
				move(s, h.favourite(), step, now);
			}
		}
		PowersCompat.guardLine(mob, s.line);
	}

	/** Whether what {@code mob} raises is a shield (something that blocks and isn't a weapon). */
	static boolean shielded(Mob mob) {
		net.minecraft.world.InteractionHand hand = MobShields.guardHand(mob);
		net.minecraft.world.item.ItemStack guard = hand == null ? net.minecraft.world.item.ItemStack.EMPTY : mob.getItemInHand(hand);
		return guard.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS) && !guard.has(net.minecraft.core.component.DataComponents.WEAPON);
	}

	/** {@code mob} is out of the fight, or can't guard: its line goes. */
	static void clear(Mob mob) {
		if (STATES.remove(mob) != null) {
			PowersCompat.guardLine(mob, NONE);
		}
	}

	/** A blow came at one of them: a trained fighter hit on one line a few times running moves to cover it. */
	private static void hit(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (!(victim instanceof Mob mob) || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
			return;
		}
		State s = STATES.get(mob);
		if (s == null) {
			return;
		}
		int step = Math.clamp(FightSkill.of(mob), FightSkill.GREEN, FightSkill.MASTER);
		int line = PowersCompat.lineAgainst(mob, attacker);
		if (line < LOW || line > HIGH) {
			return;
		}
		long now = mob.level().getGameTime();
		s.running = line == s.lastHitLine && now - s.lastHitAt <= RUNNING ? s.running + 1 : 1;
		s.lastHitLine = line;
		s.lastHitAt = now;
		if (step != FightSkill.GREEN && line == MID) {
			cover(mob, s, attacker, step, now);
		}
		if (step == FightSkill.GREEN || line == s.line || s.pending != NONE) {
			return;
		}
		int needed = HITS_LEAST[step] + Math.round(s.habit.hits() * HITS_MORE[step]);
		if (s.running >= needed && mob.getRandom().nextFloat() >= Mth.lerp(s.habit.stubborn(), STUBBORN_LEAST[step], STUBBORN_MOST[step])) {
			move(s, line, step, now);
		}
	}

	/**
	 * (n1) A middle blow came at a trained fighter: hit from one side a few times running, it moves its weapon to cover that
	 * side, a beat late (or not at all, if stubborn), by the same habits as its line.
	 */
	private static void cover(Mob mob, State s, LivingEntity attacker, int step, long now) {
		int side = PowersCompat.sideAgainst(mob, attacker);
		if (side != PowersCompat.SIDE_LEFT && side != PowersCompat.SIDE_RIGHT) {
			return;
		}
		s.sideRunning = side == s.lastHitSide && now - s.lastSideAt <= RUNNING ? s.sideRunning + 1 : 1;
		s.lastHitSide = side;
		s.lastSideAt = now;
		int needed = HITS_LEAST[step] + Math.round(s.habit.hits() * HITS_MORE[step]);
		if (s.pendingSide == NONE && s.sideRunning >= needed
			&& mob.getRandom().nextFloat() >= Mth.lerp(s.habit.stubborn(), STUBBORN_LEAST[step], STUBBORN_MOST[step])) {
			int least = LAG_LEAST[step], most = Math.max(least, LAG_MOST[step]);
			s.pendingSide = side;
			s.pendingSideAt = now + least + Math.round(s.habit.lag() * (most - least));
		}
	}

	/** {@code mob} moves its guard to {@code line}, a beat late by its step and habit. */
	private static void move(State s, int line, int step, long now) {
		int least = LAG_LEAST[step], most = Math.max(least, LAG_MOST[step]);
		int lag = least + Math.round(s.habit.lag() * (most - least));
		s.pending = line;
		s.pendingAt = now + lag;
	}

	private static long fidgetEvery(Habit h) {
		return FIDGET_LEAST + Math.round(h.fidgetEvery() * (FIDGET_MOST - FIDGET_LEAST));
	}

	private static long drift(Habit h) {
		return DRIFT_LEAST + Math.round(h.drift() * (DRIFT_MOST - DRIFT_LEAST));
	}
}
