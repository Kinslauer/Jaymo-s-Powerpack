package com.jaymospowers.fight;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.stamina.Feathers;
import java.util.AbstractMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A trainer's word as you fight, and a companion's shout in a real one (Andy, 2026-12-28: "yes, build ripostes, coaching,
 * lessons and blade binds"; first his Kingdom Come pick t1, 2026-12-17).
 * <ul>
 * <li><b>Coaching</b>: whoever trains you ({@link #coach}) calls one short line when you get something wrong or right. At
 * most one every {@link #LINE_EVERY} ticks, the same thing not again for {@link #CUE_AGAIN}, praise only now and then.</li>
 * <li><b>Warnings</b>: with nobody training you, a companion near calls out one at your back, a red or a violet blow, or
 * someone drawing on you from afar. At most one every {@link #WARN_EVERY} ticks, the same not again for {@link #WARN_AGAIN}.</li>
 * <li><b>Events</b>: what a trained player did, for a lesson's counting ({@link #EVENTS}).</li>
 * </ul>
 * Here only the moment and the cue are found. Who says it, and in what words, is Kingdoms' ({@code forms.Coaches}), in
 * bubbles over their heads: nothing is written on the screen.
 *
 * <p>Costs nothing while nobody trains and with no speaker. In combat mode each player's surroundings are looked over once
 * every {@link #LOOK_EVERY} ticks, and not while a warning has just been called or nobody was there to call one.
 */
public final class Coaching {
	static final int LINE_EVERY = 60, CUE_AGAIN = 240;
	/** A parry left unanswered is called this soon after the last line, and this long after its opening has gone (ticks). */
	static final int ANSWER_GAP = 30, ANSWER_LATE = 10;
	static final float PRAISE_CHANCE = 0.5F;
	/** Blocks in a row before "you're only blocking", and blows in a row on a guard before "you're hammering it". */
	static final int EARLY_BLOCKS = 2, HAMMER_HITS = 3;
	/** A guard that comes up within this many ticks of being struck was late, not forgotten. */
	static final int LATE = 8;
	static final int WARN_EVERY = 60, WARN_AGAIN = 200, WARN_RETRY = 20, LOOK_EVERY = 10;
	/** At your back: past this (the cosine off your look), and this near. From afar: further than this, up to this (blocks). */
	static final double BEHIND = -0.25, BEHIND_NEAR = 6.0, FAR = 7.0, FURTHEST = 24.0;
	/** How near its sign a blow's owner is, and how near you the blow has to be for its sign to be yours to mind (blocks). */
	private static final double SIGN = 2.5, MINDED = 8.0;

	/**
	 * Who says a cue: the player, and (who, cue); true if it was said. A coach's cue is {@code late}, {@code swung},
	 * {@code open}, {@code line.high|middle|low}, {@code red}, {@code yellow} (violet: the old name is in the words' keys),
	 * {@code early}, {@code parry}, {@code perfect}, {@code dodge}, {@code no_answer}, {@code riposte}, {@code whiff},
	 * {@code hammering}, {@code open_line} or {@code winded}. For {@code warn.behind|red|yellow|ranged} "who" is the attacker.
	 */
	public static final List<BiPredicate<ServerPlayer, Map.Entry<LivingEntity, String>>> SPEAKERS = new CopyOnWriteArrayList<>();
	/**
	 * What a trained player did, and with whom: {@code steer.0..3} (a blow steered by forward, left, right, back landed or
	 * rang on their guard), {@code finisher}, {@code link} (a timed link's), {@code held} (one held till it was full),
	 * {@code met.parry|block|dodge}, {@code stance.high|middle|low|hanging|long} (the guard that met it), {@code riposte},
	 * {@code open_line} (landed round a guard) and {@code red_missed} (a red one that found nobody).
	 */
	public static final List<BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>>> EVENTS = new CopyOnWriteArrayList<>();

	private static final class Lesson {
		final ServerPlayer player;
		LivingEntity coach;
		int until, lastLine = -10_000;
		final Map<String, Integer> said = new HashMap<>();
		int blocks, covered;
		/** A parry not yet answered: by when it's owed; struck with no guard up: when. -1: neither. */
		int answerBy = -1, openAt = -1;
		boolean winded;

		Lesson(ServerPlayer player) {
			this.player = player;
		}
	}

	private static final class Warned {
		int last = -10_000;
		final Map<String, Integer> said = new HashMap<>();
	}

	// (by the players' own ticks, as every clock of the fight's is)
	private static final Map<UUID, Lesson> LESSONS = new HashMap<>();
	private static final Map<UUID, Warned> WARNED = new HashMap<>();
	/** The part the core's blow under way has struck. */
	static int part = -1;

	private Coaching() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!LESSONS.isEmpty() && entity instanceof ServerPlayer player && taken > 0.0F && source.getEntity() instanceof LivingEntity attacker) {
				struck(player, attacker);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LESSONS.remove(handler.player.getUUID());
			WARNED.remove(handler.player.getUUID());
		});
	}

	static void clear() {
		LESSONS.clear();
		WARNED.clear();
	}

	// ---------------------------------------------------------------- who's training whom

	/** {@code coach} trains {@code player} for the next {@code ticks}. */
	public static void coach(ServerPlayer player, LivingEntity coach, int ticks) {
		if (!FightModules.SWINGS || !FightModules.COACHING && !FightModules.DRILL_LESSONS) {
			return;
		}
		Lesson lesson = LESSONS.get(player.getUUID());
		if (lesson == null || lesson.player != player) {
			lesson = new Lesson(player);
			LESSONS.put(player.getUUID(), lesson);
		}
		lesson.coach = coach;
		lesson.until = Math.max(lesson.until, player.tickCount + ticks);
	}

	/** {@code player}'s training is over. */
	public static void done(ServerPlayer player) {
		LESSONS.remove(player.getUUID());
	}

	private static @Nullable Lesson lesson(LivingEntity body) {
		if (LESSONS.isEmpty() || !(body instanceof ServerPlayer player)) {
			return null;
		}
		Lesson lesson = LESSONS.get(player.getUUID());
		return lesson != null && lesson.player == player && lesson.until >= player.tickCount && lesson.coach.isAlive() && !lesson.coach.isRemoved() ? lesson : null;
	}

	/** {@code player}'s lesson, if {@code who} is the one giving it. */
	private static @Nullable Lesson with(LivingEntity player, LivingEntity who) {
		Lesson lesson = lesson(player);
		return lesson != null && lesson.coach == who ? lesson : null;
	}

	// ---------------------------------------------------------------- what happened

	/** {@code owner}'s guard met {@code attacker}'s blow, in {@code stance}; {@code sharp}: on the very beat. */
	static void met(LivingEntity owner, LivingEntity attacker, boolean parry, boolean sharp, GuardStance stance) {
		Lesson lesson = with(owner, attacker);
		if (lesson == null) {
			return;
		}
		ServerPlayer player = (ServerPlayer) owner;
		lesson.openAt = -1;
		event(player, attacker, parry ? "met.parry" : "met.block");
		event(player, attacker, "stance." + stance.id());
		GuardStance called = Drill.called(attacker);
		if (called != null && called != stance) {
			say(player, lesson, "line." + called.id(), false, LINE_EVERY);
			return;
		}
		if (parry) {
			lesson.blocks = 0;
			lesson.answerBy = player.tickCount + Guard.RIPOSTE_TICKS;
			say(player, lesson, sharp ? "perfect" : "parry", true, LINE_EVERY);
		} else if (++lesson.blocks >= EARLY_BLOCKS && say(player, lesson, "early", false, LINE_EVERY)) {
			lesson.blocks = 0;
		}
	}

	/** {@code attacker}'s blow got through to {@code player}. */
	private static void struck(ServerPlayer player, LivingEntity attacker) {
		Lesson lesson = with(player, attacker);
		if (lesson == null) {
			return;
		}
		Swing blow = Swing.of(attacker);
		Guard guard = Guard.up(player);
		String cue = attacker.entityTags().contains(Unparryable.VIOLET) ? "yellow"
			: blow != null && blow.state == Swing.State.ATTACK && Unparryable.heavy(blow) ? "red"
			: guard != null ? guard.ready() ? "line." + line(part) : "late" : Guard.wanted(player) && Swing.busy(player) ? "swung" : null;
		if (cue == null) {
			// (late, or not at all: a guard that comes up in the next moment says which)
			lesson.openAt = player.tickCount;
		} else {
			say(player, lesson, cue, false, LINE_EVERY);
		}
	}

	private static String line(int part) {
		return part == Dismember.HEAD ? "high" : part == Dismember.LEFT_LEG || part == Dismember.RIGHT_LEG ? "low" : "middle";
	}

	/** {@code owner}'s guard has just come up. */
	static void raised(LivingEntity owner) {
		Lesson lesson = lesson(owner);
		if (lesson != null && lesson.openAt >= 0) {
			lesson.openAt = -1;
			say((ServerPlayer) owner, lesson, "late", false, LINE_EVERY);
		}
	}

	/** {@code swing} landed on {@code target}, or rang on a guard that gives ({@code open}: round a guard that was up). */
	static void landed(Swing swing, LivingEntity target, boolean open) {
		Lesson lesson = with(swing.owner, target);
		if (lesson == null) {
			return;
		}
		ServerPlayer player = (ServerPlayer) swing.owner;
		lesson.covered = 0;
		if (swing.finisher()) {
			event(player, target, "finisher");
		} else if (swing.steered >= 0) {
			event(player, target, "steer." + swing.steered);
		}
		if (swing.timed) {
			event(player, target, "link");
		}
		if (swing.charge >= 1.0F) {
			event(player, target, "held");
		}
		if (swing.riposte) {
			lesson.answerBy = -1;
			event(player, target, "riposte");
			say(player, lesson, "riposte", true, LINE_EVERY);
		} else if (open) {
			event(player, target, "open_line");
			say(player, lesson, "open_line", true, LINE_EVERY);
		}
	}

	/** {@code swing} ended on {@code target}'s guard. */
	static void covered(Swing swing, LivingEntity target) {
		Lesson lesson = with(swing.owner, target);
		if (lesson != null && ++lesson.covered >= HAMMER_HITS && say((ServerPlayer) swing.owner, lesson, "hammering", false, LINE_EVERY)) {
			lesson.covered = 0;
		}
	}

	/** {@code swing} is thrown and done, and found nobody. */
	static void missed(Swing swing) {
		if (LESSONS.isEmpty()) {
			return;
		}
		Lesson own = lesson(swing.owner);
		if (own != null) {
			if (swing.riposte) {
				own.answerBy = -1;
			}
			say((ServerPlayer) swing.owner, own, "whiff", false, LINE_EVERY);
			return;
		}
		if (!(swing.owner instanceof Mob mob) || !(ArmedHumanoids.foe(mob) instanceof ServerPlayer player)) {
			return;
		}
		Lesson lesson = with(player, mob);
		if (lesson == null) {
			return;
		}
		if (Dodge.since(player) <= mob.tickCount - swing.began + 2) {
			event(player, mob, "met.dodge");
			say(player, lesson, "dodge", true, LINE_EVERY);
		}
		if (Unparryable.heavy(swing)) {
			event(player, mob, "red_missed");
		}
	}

	private static void event(ServerPlayer player, LivingEntity who, String what) {
		if (EVENTS.isEmpty()) {
			return;
		}
		Map.Entry<LivingEntity, String> e = new AbstractMap.SimpleImmutableEntry<>(who, what);
		for (BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>> listener : EVENTS) {
			listener.accept(player, e);
		}
	}

	// ---------------------------------------------------------------- saying it

	private static boolean say(ServerPlayer player, Lesson lesson, String cue, boolean praise, int gap) {
		int now = player.tickCount;
		String kind = cue.startsWith("line.") ? "line" : cue;
		Integer last = lesson.said.get(kind);
		if (now - lesson.lastLine < gap || last != null && now - last < CUE_AGAIN || praise && player.getRandom().nextFloat() >= PRAISE_CHANCE
			|| !speak(player, lesson.coach, cue)) {
			return false;
		}
		lesson.lastLine = now;
		lesson.said.put(kind, now);
		return true;
	}

	private static boolean speak(ServerPlayer player, LivingEntity who, String cue) {
		if (!FightModules.COACHING) {
			return false;
		}
		Map.Entry<LivingEntity, String> call = new AbstractMap.SimpleImmutableEntry<>(who, cue);
		for (BiPredicate<ServerPlayer, Map.Entry<LivingEntity, String>> speaker : SPEAKERS) {
			if (speaker.test(player, call)) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- a companion's shout

	/** A red or violet blow's sign has gone up at {@code at}: a companion may call it to whoever it's meant for. */
	public static void sign(ServerLevel level, Vec3 at, boolean violet) {
		if (!FightModules.COACHING || SPEAKERS.isEmpty()) {
			return;
		}
		Mob by = null;
		double nearest = SIGN * SIGN;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(SIGN), m -> m.isAlive() && ArmedHumanoids.foe(m) instanceof ServerPlayer)) {
			double d = mob.getEyePosition().distanceToSqr(at);
			if (d < nearest) {
				nearest = d;
				by = mob;
			}
		}
		if (by != null && ArmedHumanoids.foe(by) instanceof ServerPlayer player && player.distanceToSqr(by) <= MINDED * MINDED) {
			warn(player, by, violet ? "warn.yellow" : "warn.red");
		}
	}

	private static void warn(ServerPlayer player, LivingEntity attacker, String cue) {
		if (lesson(player) != null) {
			return;
		}
		Warned w = WARNED.computeIfAbsent(player.getUUID(), id -> new Warned());
		int now = player.tickCount;
		Integer last = w.said.get(cue);
		if (now - w.last < WARN_EVERY || last != null && now - last < WARN_AGAIN) {
			return;
		}
		if (speak(player, attacker, cue)) {
			w.last = now;
			w.said.put(cue, now);
		} else {
			w.last = now - WARN_EVERY + WARN_RETRY;
		}
	}

	/** One at {@code player}'s back, or drawing on them from afar, is called. */
	static void look(ServerPlayer player) {
		Warned w = WARNED.get(player.getUUID());
		if (w != null && player.tickCount < w.last) {
			WARNED.remove(player.getUUID()); // (a new body's clock)
		} else if (w != null && player.tickCount - w.last < WARN_EVERY) {
			return;
		}
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYHeadRot());
		LivingEntity shooter = null;
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FURTHEST, BEHIND_NEAR, FURTHEST),
			m -> ArmedHumanoids.foe(m) == player && m.isAlive() && !ArmedHumanoids.disabled(m))) {
			Vec3 to = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double off = to.length();
			if (off <= BEHIND_NEAR && off > 1.0E-3 && to.scale(1.0 / off).dot(ahead) < BEHIND) {
				warn(player, mob, "warn.behind");
				return;
			}
			if (off > FAR && mob.isUsingItem() && (mob.getUseItem().is(Items.BOW) || mob.getUseItem().is(Items.CROSSBOW))) {
				shooter = mob;
			}
		}
		if (shooter != null) {
			warn(player, shooter, "warn.ranged");
		}
	}

	// ---------------------------------------------------------------- each tick

	static void tickAll(MinecraftServer server) {
		if (FightModules.COACHING && !SPEAKERS.isEmpty()) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if ((player.tickCount + player.getId()) % LOOK_EVERY == 0 && FightMode.on(player) && !player.isSpectator() && player.isAlive() && lesson(player) == null) {
					look(player);
				}
			}
		}
		if (!LESSONS.isEmpty()) {
			LESSONS.values().removeIf(lesson -> !tick(lesson.player, lesson));
		}
	}

	/** One tick of {@code lesson}; false once it's over. */
	private static boolean tick(ServerPlayer player, Lesson lesson) {
		if (player.isRemoved() || lesson(player) != lesson) {
			return false;
		}
		int now = player.tickCount;
		if (lesson.openAt >= 0 && now - lesson.openAt > LATE) {
			lesson.openAt = -1;
			say(player, lesson, "open", false, LINE_EVERY);
		}
		if (lesson.answerBy >= 0 && now > lesson.answerBy + ANSWER_LATE) {
			lesson.answerBy = -1;
			say(player, lesson, "no_answer", false, ANSWER_GAP);
		}
		boolean winded = Feathers.exhausted(player);
		if (winded && !lesson.winded) {
			say(player, lesson, "winded", false, LINE_EVERY);
		}
		lesson.winded = winded;
		return true;
	}
}
