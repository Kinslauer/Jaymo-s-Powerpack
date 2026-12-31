package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
import com.google.common.collect.MapMaker;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How well an armed monster or person fights on the core ({@code fighter_skill}, off till Andy has played it), by Kingdoms'
 * four steps (green, trained, veteran, master; without Kingdoms a vindicator is trained and the rest green):
 * <ul>
 * <li>it reads the line of a blow coming at it, more often the better it is, and after a moment brings its guard to the
 * stance whose weapon that blow will meet ({@link #guard}); a green one only holds the middle;</li>
 * <li>it snaps a parry just as the blow comes in, at Kingdoms' own chances;</li>
 * <li>it throws more of its weapon's strokes, and strikes round a guard it has read ({@link #stroke});</li>
 * <li>it feints at a player: a stroke drawn back late in its wind-up and a quicker one thrown from there ({@link #feint});
 * never with a heavy blow, whose red wind-up always means it;</li>
 * <li>from trained up it answers a parry at once.</li>
 * </ul>
 */
final class Fencer {
	static final int GREEN = 0, TRAINED = 1, MASTER = 3;
	/** By step: the chance to snap a parry and to feint (Kingdoms' FightSkill's own), and to read a line. */
	static final float[] PARRY = {0.05F, 0.12F, 0.25F, 0.35F}, FEINT = {0.0F, 0.10F, 0.30F, 0.40F}, READ = {0.0F, 0.35F, 0.65F, 0.9F},
		/** The same for a parry of the answer to its own parried blow (Andy's riposte chains pick n1): that's how an exchange goes on. */
		RIPOSTE_PARRY = {0.0F, 0.25F, 0.55F, 0.75F};
	/** By step: ticks from the start of a blow till its reader moves their guard. */
	static final int[] REACT = {8, 6, 4, 3};
	/** A feint is drawn back this many ticks before its blade would be live, and leaves this long before the next. */
	static final int FEINT_LEAD = 3, FEINT_GAP = 80;
	/** The real stroke starts this share of its wind-up in. */
	static final float QUICK = 0.3F;
	/** How far off (blocks) a blow is minded, and how long a step is taken for granted (ticks). */
	private static final double MINDED = 6.0;
	private static final int JUDGE_EVERY = 100;

	static @Nullable Boolean test;
	static @Nullable Integer testStep;
	/** (Tests) every chance comes off, or none does. */
	static @Nullable Boolean testLuck;

	private static final class Mind {
		int step, judged = -1000;
		/** The blow being minded: whose, when it began (their ticks), when it was seen, when it comes to the guard (their ticks). */
		int foe = -1, began = -1, seen;
		float lands;
		/** Whether it will read this one's line, and whether it will snap a parry at it (each till it has). */
		boolean read, snap;
		GuardStance answer = GuardStance.MIDDLE;
		/** When the stroke that is a feint began, and when the next may be. */
		int feint = -1, nextFeint;
		/** Whether its last stroke with a pair was the off hand's. */
		boolean off = true;
	}

	private static final Map<Mob, Mind> MINDS = new MapMaker().weakKeys().makeMap();

	private Fencer() {
	}

	static boolean on() {
		return test != null ? test : FightModules.FIGHTER_SKILL;
	}

	/** Whether {@code mob} fights by its skill: all do with the switch on, one marked to always fight on the core does anyway. */
	private static boolean on(Mob mob) {
		return on() || ArmedHumanoids.always(mob);
	}

	static void clear() {
		MINDS.clear();
	}

	private static boolean chance(Mob mob, float chance) {
		return chance > 0.0F && (testLuck != null ? testLuck : mob.getRandom().nextFloat() < chance);
	}

	private static Mind mind(Mob mob) {
		Mind mind = MINDS.computeIfAbsent(mob, m -> new Mind());
		if (testStep != null) {
			mind.step = testStep;
		} else if (mob.tickCount - mind.judged >= JUDGE_EVERY) {
			mind.judged = mob.tickCount;
			int step = (int) KingdomsCompat.call("fight.tactics.FightSkill", "step", new Class<?>[] {Entity.class}, -1, mob);
			mind.step = step >= 0 ? Math.min(step, READ.length - 1) : mob instanceof Vindicator ? TRAINED : GREEN;
		}
		return mind;
	}

	/** {@code mob} takes its weapon as one of its skill does ({@link Wield#settle(Mob, int)}), whether or not it fights by it otherwise. */
	static void grip(Mob mob) {
		Wield.settle(mob, mind(mob).step);
	}

	/** Which hands {@code mob} throws stroke {@code number} (from 1) of its string with: a pair's take turns, stroke after stroke, and from the third both. */
	static byte hands(Mob mob, int number) {
		if (!Wield.pair(mob)) {
			return Wield.MAIN;
		}
		if (number >= 3) {
			return Wield.BOTH;
		}
		Mind mind = mind(mob);
		mind.off = !mind.off;
		return mind.off ? Wield.OFF : Wield.MAIN;
	}

	/** Whether {@code mob} throws its next stroke without the usual rest: from trained up, for the opening a parry gave it. */
	static boolean answers(Mob mob) {
		return on(mob) && !Drill.passive(mob) && Guard.opening(mob) && mind(mob).step >= TRAINED;
	}

	// ---------------------------------------------------------------- the guard

	/** The stance {@code mob} holds against {@code foe} this tick. */
	static GuardStance guard(Mob mob, LivingEntity foe) {
		if (!on(mob)) {
			return GuardStance.MIDDLE;
		}
		GuardStance told = Drill.held(mob);
		if (told != null) {
			return told;
		}
		Mind mind = mind(mob);
		Swing swing = Swing.of(foe);
		boolean stroke = swing != null && swing.state == Swing.State.ATTACK && swing.move != null && swing.elapsed() <= swing.move.liveTo();
		int began = stroke ? swing.began : MonsterBlows.began(foe);
		if (began < 0 && !stroke || mob.distanceToSqr(foe) > MINDED * MINDED) {
			mind.foe = -1;
			return GuardStance.MIDDLE;
		}
		if (mind.foe != foe.getId() || mind.began != began) {
			mind.foe = foe.getId();
			mind.began = began;
			mind.seen = mob.tickCount;
			mind.read = chance(mob, READ[mind.step]);
			mind.snap = chance(mob, (stroke && swing.riposteDepth > 0 && mob.getUUID().equals(swing.answerTo) ? RIPOSTE_PARRY : PARRY)[mind.step]);
			mind.answer = GuardStance.MIDDLE;
			mind.lands = Float.MAX_VALUE;
			if (mind.snap) {
				// (a snapped parry is a reflex: it takes no reading, only the moment the blow comes to the guard it has up)
				answer(mob, foe, mind, stroke ? swing : null, false);
			}
		}
		if (mind.read && mob.tickCount - mind.seen >= REACT[mind.step]) {
			mind.read = false;
			answer(mob, foe, mind, stroke ? swing : null, true);
		}
		if (mind.snap && foe.tickCount >= mind.lands - 2.0F) {
			mind.snap = false;
			Guard.beat(mob);
		}
		return mind.answer;
	}

	/** Which stance ({@code any}, or only the middle) meets the blow, and when: of those that do the one it already holds, then the middle, then the soonest met. */
	private static void answer(Mob mob, LivingEntity foe, Mind mind, @Nullable Swing swing, boolean any) {
		Style style = Style.of(mob.getMainHandItem());
		if (style == null) {
			return;
		}
		Guard guard = Guard.of(mob);
		List<Vec3[]> edges = swing == null ? null : Swing.preview(foe, swing.style, swing.weapon, swing.move, swing.running);
		Vec3[][] limb = swing == null ? MonsterBlows.coming(foe, mob) : null;
		mind.lands = swing == null ? MonsterBlows.lands(foe) : swing.start + swing.real(swing.move.peak());
		float best = Float.MAX_VALUE;
		GuardStance pick = GuardStance.MIDDLE;
		for (GuardStance stance : GuardStance.values()) {
			if (!stance.fits(style) || !any && stance != GuardStance.MIDDLE) {
				continue;
			}
			float met = edges != null ? met(foe, new Vec3[][] {guard.line(stance)}, Guard.BLADE_GAP, edges)
				: limb != null && Guard.meetsLimb(guard.line(stance), limb, Guard.BLOW_GAP) != null ? 0.0F : -1.0F;
			if (met < 0.0F) {
				continue;
			}
			float score = met + (stance == guard.stance ? 0.0F : stance == GuardStance.MIDDLE ? 0.25F : 0.5F);
			if (score < best) {
				best = score;
				pick = stance;
				if (swing != null) {
					mind.lands = swing.start + swing.real(swing.move.liveFrom() - 1 + met);
				}
			}
		}
		mind.answer = pick;
	}

	/** Ticks into {@code edges} (every half tick) till they come within {@code gap} of one of {@code lines}, or -1. */
	private static float met(LivingEntity owner, Vec3[][] lines, double gap, List<Vec3[]> edges) {
		for (int i = 1; i < edges.size(); i++) {
			if (BladeSweep.ahead(owner, edges.get(i)[1]) && Guard.meets(lines, edges.get(i - 1), edges.get(i), gap) != null) {
				return i * 0.5F;
			}
		}
		return -1.0F;
	}

	// ---------------------------------------------------------------- the stroke

	/** The stroke {@code mob} opens with, and whether it's a feint. */
	static Move stroke(Mob mob, Style style) {
		School school = School.of(mob);
		if (!on(mob)) {
			return school == null ? style.moves[0] : school.strings.get(mob.getRandom().nextInt(strings(school, TRAINED))).getFirst();
		}
		Mind mind = mind(mob);
		LivingEntity foe = ArmedHumanoids.foe(mob);
		if (Drill.scripted(mob)) {
			mind.feint = -1;
			Move told = foe == null ? null : Drill.stroke(mob, foe);
			return told != null ? told : plain(mob, style);
		}
		boolean feint = foe instanceof Player && mob.tickCount >= mind.nextFeint && School.drag(style, school == null ? null : school.strings.getFirst().getFirst()) < 0.8F
			&& !mob.entityTags().contains(Unparryable.TAG) && !mob.entityTags().contains(Unparryable.VIOLET) && chance(mob, FEINT[mind.step]);
		mind.feint = feint ? mob.tickCount : -1;
		Move move = pick(mob, foe, style, mind.step, chance(mob, READ[mind.step]), null);
		if (School.heavy(move)) {
			mind.feint = -1;
		}
		return move;
	}

	/** The strokes {@code mob} could open with. */
	private static List<Move> openers(Mob mob, Style style) {
		School school = School.of(mob);
		return school == null ? List.of(style.moves) : school.strings.stream().map(List::getFirst).toList();
	}

	/** One of {@code mob}'s strokes that isn't a heavy one, if its weapon has any. */
	private static Move plain(Mob mob, Style style) {
		List<Move> all = openers(mob, style), light = all.stream().filter(move -> !School.heavy(move)).toList();
		List<Move> from = light.isEmpty() ? all : light;
		return from.get(mob.getRandom().nextInt(from.size()));
	}

	/** The stroke of {@code mob}'s that {@code foe}'s guard in {@code stance} meets and the other two lines' guards miss, as far as any does; null if none meets it. */
	static @Nullable Move along(Mob mob, LivingEntity foe, GuardStance stance) {
		Style style = Style.of(mob.getMainHandItem());
		if (style == null) {
			return null;
		}
		Guard guard = Guard.of(foe);
		boolean bare = Style.of(foe.getMainHandItem()) == null;
		Move best = null;
		int bestMissed = -1;
		for (Move move : openers(mob, style)) {
			if (School.heavy(move)) {
				continue;
			}
			List<Vec3[]> edges = Swing.preview(mob, style, mob.getMainHandItem(), move, false);
			// (bare arms and shields aren't a blade's line: any stroke will do for them)
			if (!bare && met(mob, new Vec3[][] {guard.line(stance)}, Guard.BLADE_GAP, edges) < 0.0F) {
				continue;
			}
			int missed = 0;
			for (GuardStance other : new GuardStance[] {GuardStance.HIGH, GuardStance.MIDDLE, GuardStance.LOW}) {
				if (!bare && other != stance && met(mob, new Vec3[][] {guard.line(other)}, Guard.BLADE_GAP, edges) < 0.0F) {
					missed++;
				}
			}
			if (missed > bestMissed) {
				bestMissed = missed;
				best = move;
			}
		}
		return best;
	}

	/** One of the strokes {@code step} knows but {@code not}, round {@code foe}'s guard if it's {@code read}. */
	private static Move pick(Mob mob, @Nullable LivingEntity foe, Style style, int step, boolean read, @Nullable Move not) {
		School school = School.of(mob);
		int known = school != null ? strings(school, step) : step == GREEN ? Math.min(2, style.moves.length) : style.moves.length;
		List<Move> all = new ArrayList<>(), round = new ArrayList<>();
		Guard guard = read && foe != null ? Guard.up(foe) : null;
		Vec3[][] lines = guard == null ? null : guard.lines();
		for (int i = 0; i < known; i++) {
			Move move = school != null ? school.strings.get(i).getFirst() : style.moves[i];
			if (move == not) {
				continue;
			}
			all.add(move);
			if (lines != null && met(mob, lines, guard.bladeGap(), Swing.preview(mob, style, mob.getMainHandItem(), move, false)) < 0.0F) {
				round.add(move);
			}
		}
		List<Move> from = round.isEmpty() ? all : round;
		return from.isEmpty() ? school != null ? school.strings.getFirst().getFirst() : style.moves[0] : from.get(mob.getRandom().nextInt(from.size()));
	}

	/** How many of its school's strings {@code step} knows: the plainest first, all from a veteran up. */
	private static int strings(School school, int step) {
		return Math.min(school.strings.size(), step == GREEN ? 2 : step == TRAINED ? 3 : school.strings.size());
	}

	/** How many strokes of a string {@code step} throws before it steps back. */
	private static final int[] RUN = {1, 2, 3, 8};

	/** The stroke {@code mob} runs on to as {@code swing}'s ends, or null: its school's next, or a pair's (hand, other hand, both crossing, both sweeping), while its skill holds and its foe is still there. */
	static @Nullable Move next(Mob mob, Swing swing) {
		Move next = School.after(swing.move);
		int place = School.place(next);
		if (next == null && School.place(swing.move) < 0 && swing.run > 0 && swing.run < Strings.FINISH && Wield.pair(mob)) {
			place = swing.run;
			next = place < 2 ? swing.style.moves[place % swing.style.moves.length] : Wield.together(mob, swing.style, place + 1, false);
		}
		if (next == null || swing.recoil || Drill.scripted(mob) || place >= RUN[on(mob) ? mind(mob).step : TRAINED]) {
			return null;
		}
		LivingEntity foe = ArmedHumanoids.foe(mob);
		return foe != null && ArmedHumanoids.runsOn(mob, foe) ? next : null;
	}

	/** {@code swing} is {@code elapsed} ticks into its wind-up: true if it was a feint, drawn back now for the real stroke. */
	static boolean feint(Mob mob, Swing swing, int elapsed) {
		Mind mind = on(mob) ? MINDS.get(mob) : null;
		if (mind == null || mind.feint != swing.start || swing.move == null || elapsed < Math.max(1, swing.move.liveFrom() - FEINT_LEAD)) {
			return false;
		}
		mind.feint = -1;
		mind.nextFeint = mob.tickCount + FEINT_GAP;
		Move real = pick(mob, ArmedHumanoids.foe(mob), swing.style, mind.step, true, swing.move);
		swing.turnInto(real, Math.round(real.liveFrom() * QUICK));
		return true;
	}
}
