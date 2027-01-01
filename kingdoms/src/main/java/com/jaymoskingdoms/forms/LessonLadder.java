package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.player.training.DrillBridge;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Post;
import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Kingdom Come picks t2 to t4 (2026-12-17): <b>a lesson ladder in the drill yard</b>. A veteran guard
 * ({@link GuardDrills#isVeteran}) or a school master ({@link Schools#isMaster}) takes you through counted steps, each
 * opening the next ({@link Step}): each W/A/D/S blow, a steered string finished, blocks on the line he calls, parries
 * slow, then quicker, then at a real fight's pace, ripostes, blows on the open line, slips and dodges slow and then real,
 * blows held till they're full, stepping out of a red, and timed links. The training itself is a {@code TrainingPartners} session in its ladder way (who
 * guards, who swings, how fast); this class knows the steps, where you are on each trainer's ladder, and what it's worth.
 * <ul>
 * <li><b>Progress</b> ({@link #LADDERS}): kept per trainer, through death; stopping part way keeps your place. Shown in
 * the small lesson box on the left (Powers' {@code LessonBox}). A step whose part of the fight is switched off in Powers is
 * passed over.</li>
 * <li><b>What a step gives</b> (t3): {@link #STEP_XP} experience in Might, and {@link #STEP_STANDING} standing in the trainer's school (a master's own, a veteran's
 * realm's), if you've joined it.</li>
 * <li><b>The whole ladder</b> opens that trainer's next teaching ({@link #finished}): a master's next art of the school,
 * a veteran's what a finished drill gives ({@link GuardDrills#reward}).</li>
 * <li><b>Hours</b> (t4): drill yards keep daylight hours, {@link #OPENS} to {@link #SHUTS} (8 to 6), and stop for the
 * midday meal ({@link #MEAL_FROM} to {@link #MEAL_TO}); the ladder is free. Veterans' drills keep the same hours.</li>
 * </ul>
 */
public final class LessonLadder {
	/** The yard's day (time of day, ticks: 0 is six in the morning): open at eight, shut at six, the midday meal at noon. */
	static final long OPENS = 2000L, SHUTS = 12000L, MEAL_FROM = 6000L, MEAL_TO = 7000L;
	/** Standing in the trainer's school for each step done. */
	static final int STEP_STANDING = 3;
	/** Might's experience for each step done (as much as a lifted purse is worth in Stealth). */
	static final int STEP_XP = 10;
	/** A packed step's place: step * this + count. */
	static final int PACK = 100;
	/** A ladder finished. */
	static final int DONE = -1;

	/** How a step is trained: what the trainer does. */
	public enum Way {
		/** Guard up, throwing nothing: your blows to land. */
		GUARD,
		/** The same, but held firm on one line, which changes after each blow that gets round it. */
		FIRM,
		/** White blows on the line he calls, which changes after each one met. */
		CALLED,
		/** White blows on one line, never red. */
		WHITE,
		/** Any blows, never red. */
		ANY,
		/** Every blow red. */
		RED
	}

	/**
	 * The ladder's steps, in order: what to do, how many, how it's trained, and how slowly the blows come (1: a real fight).
	 * Saved by their place, so a new one goes last.
	 */
	public enum Step {
		BLOW_W(3, Way.GUARD, 1.0F), BLOW_A(3, Way.GUARD, 1.0F), BLOW_D(3, Way.GUARD, 1.0F), BLOW_S(3, Way.GUARD, 1.0F),
		STRING(3, Way.GUARD, 1.0F),
		CALLED_LINE(5, Way.CALLED, 1.6F),
		PARRY_SLOW(5, Way.WHITE, 2.0F), PARRY_MEDIUM(5, Way.WHITE, 1.5F), PARRY_REAL(5, Way.WHITE, 1.0F),
		RIPOSTE(3, Way.WHITE, 1.25F),
		OPEN_LINE(3, Way.FIRM, 1.0F),
		DODGE_SLOW(3, Way.ANY, 2.0F), DODGE_REAL(3, Way.ANY, 1.0F),
		HELD(3, Way.GUARD, 1.0F),
		RED(3, Way.RED, 1.0F),
		LINK(3, Way.GUARD, 1.0F);

		public final int need;
		public final Way way;
		public final float pace;

		Step(int need, Way way, float pace) {
			this.need = need;
			this.way = way;
			this.pace = pace;
		}

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		/** What this step counts (one of Powers' {@code Coaching.EVENTS}). */
		String event() {
			return switch (this) {
				case BLOW_W -> "steer.0";
				case BLOW_A -> "steer.1";
				case BLOW_D -> "steer.2";
				case BLOW_S -> "steer.3";
				case STRING -> "finisher";
				case CALLED_LINE -> "met.block";
				case PARRY_SLOW, PARRY_MEDIUM, PARRY_REAL -> "met.parry";
				case RIPOSTE -> "riposte";
				case OPEN_LINE -> "open_line";
				case DODGE_SLOW, DODGE_REAL -> "met.dodge";
				case HELD -> "held";
				case RED -> "red_missed";
				case LINK -> "link";
			};
		}

		/** Whether {@code what}, done with them coming on {@code line} (1 high, 0 the middle, -1 low), counts toward this step. */
		public boolean counts(String what, int line) {
			return switch (this) {
				case CALLED_LINE -> what.equals("stance." + (line > 0 ? "high" : line < 0 ? "low" : "middle"));
				case RED -> what.equals("met.dodge") || what.equals("red_missed");
				default -> what.equals(event());
			};
		}
	}

	/** On a player: each trainer's ladder (trainer UUID → step * {@link #PACK} + count, or {@link #DONE}). Saved, kept through death. */
	public static final AttachmentType<Map<String, Integer>> LADDERS = AttachmentRegistry.create(JaymosKingdoms.id("lesson_ladders"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	private LessonLadder() {
	}

	// ---- who and when ------------------------------------------------------------------------------------------------

	/** Whether {@code who} teaches the ladder: a veteran guard or a school master, up and about (and Powers has a fight to teach). */
	public static boolean teaches(LivingEntity who) {
		return DrillBridge.teaches(Step.CALLED_LINE.event()) && who.isAlive() && (GuardDrills.isVeteran(who) || Schools.isMaster(who));
	}

	/** The time of day where {@code level} is (0 to 23999, six in the morning at 0). */
	static long timeOfDay(ServerLevel level) {
		return Math.floorMod(level.getOverworldClockTime(), 24000L);
	}

	/** Why the yard is closed just now ("meal", "shut"), or null while it's open. */
	public static @Nullable String closed(ServerLevel level) {
		long t = timeOfDay(level);
		if (t < OPENS || t >= SHUTS) {
			return "shut";
		}
		return t >= MEAL_FROM && t < MEAL_TO ? "meal" : null;
	}

	// ---- where you are -------------------------------------------------------------------------------------------------

	/** {@code player}'s place on {@code trainer}'s ladder: {step, count}, or null once it's finished. */
	public static int @Nullable [] place(ServerPlayer player, LivingEntity trainer) {
		Integer packed = player.getAttachedOrElse(LADDERS, Map.of()).get(trainer.getUUID().toString());
		if (packed == null) {
			return from(0, 0);
		}
		if (packed == DONE) {
			return null;
		}
		return from(packed / PACK, packed % PACK);
	}

	/** {@code step} at {@code count}, or the next that can be taught as things are; null past the last. */
	private static int @Nullable [] from(int step, int count) {
		int at = step;
		while (at < Step.values().length && !DrillBridge.teaches(step(at).event())) {
			at++;
		}
		return at >= Step.values().length ? null : new int[] {at, at == step ? count : 0};
	}

	private static void keep(ServerPlayer player, LivingEntity trainer, int packed) {
		Map<String, Integer> all = new HashMap<>(player.getAttachedOrElse(LADDERS, Map.of()));
		all.put(trainer.getUUID().toString(), packed);
		player.setAttached(LADDERS, all);
	}

	/** Whether {@code player} has finished {@code trainer}'s ladder. */
	static boolean finished(ServerPlayer player, LivingEntity trainer) {
		return place(player, trainer) == null;
	}

	public static Step step(int index) {
		return Step.values()[index];
	}

	/**
	 * One more toward the step {@code player} is on with {@code trainer}: the card updates; a step done gives its worth and
	 * moves on (true). The whole ladder done opens the trainer's next teaching.
	 */
	public static boolean count(ServerLevel level, ServerPlayer player, LivingEntity trainer) {
		int[] at = place(player, trainer);
		if (at == null) {
			return false;
		}
		Step step = step(at[0]);
		int count = at[1] + 1;
		if (count < step.need) {
			keep(player, trainer, at[0] * PACK + count);
			card(player, at[0], count);
			return false;
		}
		stepDone(player, trainer);
		int[] next = from(at[0] + 1, 0);
		if (next == null) {
			keep(player, trainer, DONE);
			finished(level, player, trainer);
		} else {
			keep(player, trainer, next[0] * PACK);
			card(player, next[0], 0);
		}
		return true;
	}

	/** Shows {@code player} where they are: "Lesson, step 7 of 16", 2/5, "Parry slow blows". */
	public static void card(ServerPlayer player, int stepIndex, int count) {
		Step step = step(stepIndex);
		DrillBridge.card(player, Component.translatable("lesson.jaymoskingdoms.card.title", stepIndex + 1, Step.values().length),
			Component.translatable("lesson.jaymoskingdoms.step." + step.key()), count, step.need);
	}

	// ---- what it's worth -----------------------------------------------------------------------------------------------

	/** (t3) A step done: Might's experience, and standing in the trainer's school. */
	private static void stepDone(ServerPlayer player, LivingEntity trainer) {
		Skills.grant(player, Skills.Pillar.STRENGTH, STEP_XP);
		Schools.School school = schoolOf(trainer);
		if (school != null) {
			Schools.addStanding(player, school, STEP_STANDING);
		}
	}

	/** A master's own school; a veteran's realm's. */
	private static Schools.@Nullable School schoolOf(LivingEntity trainer) {
		Schools.School own = Schools.masterOf(trainer);
		if (own != null || !(trainer.level() instanceof ServerLevel level)) {
			return own;
		}
		return Schools.localSchool(level, trainer.blockPosition());
	}

	/** (t3) The whole ladder: a master teaches the school's next art you don't know; a veteran what a finished drill gives. */
	private static void finished(ServerLevel level, ServerPlayer player, LivingEntity trainer) {
		Schools.School school = Schools.masterOf(trainer);
		if (school != null) {
			for (String art : school.arts()) {
				if (!Forms.knows(player, art) && Forms.teach(player, art)) {
					Forms.Form form = Forms.get(art);
					Post.aside(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.lesson.taught", trainer.getDisplayName(),
						form == null ? Component.literal(art) : form.name()));
					return;
				}
			}
		}
		if (trainer instanceof net.minecraft.world.entity.PathfinderMob mob) {
			GuardDrills.reward(player, mob);
		}
	}
}
