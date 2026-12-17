package com.jaymospowers.combat;

import com.jaymospowers.stamina.Feathers;
import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Kingdom Come pick t1 (2026-12-17): "The trainer coaches as you fight", and "real-fight companions call short
 * warnings too ("Behind you!", "Red, step out!")".
 * <ul>
 * <li><b>Coaching</b>: whoever you're training with (anyone whose blows {@code StopTiming} tells back to you: a Kingdoms
 * training partner, drill veteran, a school master in a duel with their own student, a Valor teacher's spar, the Within's
 * dummies and figures) calls one short line when you get something wrong or right: a late guard, a guard on the wrong
 * line, a red met with a block, only blocking, a parry not answered, a swing at air, hammering a covered line, running dry;
 * and a word for a parry, a riposte, a blow on the open line. At most one line every {@link #LINE_EVERY} ticks, the same
 * thing not again for {@link #CUE_AGAIN}, and praise only now and then ({@link #PRAISE_CHANCE}). Only while training.</li>
 * <li><b>Warnings</b>: in a real fight (nobody coaching you), a blow coming at you from behind, a red, a yellow or a shot from
 * afar is called out by a companion near you. At most one every {@link #WARN_EVERY} ticks, the same one not again for
 * {@link #WARN_AGAIN}.</li>
 * </ul>
 * Powers only finds the moment and the cue. Who says it, and how (in their temperament's voice, in a bubble), is up to the
 * {@link #SPEAKERS} (Kingdoms); with none, nothing is said.
 */
public final class Coaching {
	/** At most one line to a player this often (ticks): "every few seconds at most". */
	static final int LINE_EVERY = 60;
	/** A parry left unanswered is called sooner than that after the last line (ticks), so a word for the parry doesn't hide it. */
	static final int ANSWER_GAP = 30;
	/** The same thing isn't said again for this long (ticks). */
	static final int CUE_AGAIN = 240;
	/** Praise is said this share of the time it's earned; mistakes always. */
	static final float PRAISE_CHANCE = 0.5F;
	/** Blocks in a row (the guard held past the parry) before "you're only blocking". */
	static final int EARLY_BLOCKS = 2;
	/** Blows in a row on a covered line before "you're hammering my guard". */
	static final int HAMMER_HITS = 3;
	/** How long after a blow is told (ticks) its red or yellow is remembered, for how it was met. */
	static final int BLOW_MEMORY = 40;
	/** A parry not answered is called this long after the riposte's time runs out (ticks). */
	static final int ANSWER_LATE = 10;
	/** Companions' warnings: at most one this often, the same one not again for this long (ticks). */
	static final int WARN_EVERY = 60, WARN_AGAIN = 200;
	/** With no companion near to call one, how long (ticks) before looking again. */
	static final int WARN_RETRY = 20;
	/** A blow is from behind past this (the cosine of the angle off your look); near enough for a warning (blocks). */
	static final double BEHIND = -0.25, BEHIND_NEAR = 6.0;
	/** A blow aimed from further than this (blocks) is a shot from afar. */
	static final double FAR = 7.0;

	/**
	 * Who says a cue (Kingdoms, through its {@code PowersCompat}): given the player and (who, cue), true if it was said. For
	 * coaching "who" is the coach and the cue is one of {@code late}, {@code open}, {@code line.high|middle|low}, {@code red},
	 * {@code yellow}, {@code early}, {@code parry}, {@code perfect}, {@code dodge}, {@code no_answer}, {@code riposte},
	 * {@code whiff}, {@code hammering}, {@code open_line}, {@code winded}. For a warning "who" is the attacker and the cue is
	 * {@code warn.behind}, {@code warn.red}, {@code warn.yellow} or {@code warn.ranged}: a companion of the player's says it.
	 */
	public static final List<BiPredicate<ServerPlayer, Map.Entry<LivingEntity, String>>> SPEAKERS = new CopyOnWriteArrayList<>();

	/**
	 * (Andy's Kingdom Come pick t2) What a trained player did, for a lesson's counting (Kingdoms' lesson ladder): the
	 * player and (who, what), told only while they're coached. What: {@code steer.0..3} (a blow steered by W, A, D, S
	 * landed on who), {@code finisher} (a string's finisher landed on who), {@code met.<how>} (who's blow met as
	 * {@link #met} has it), {@code riposte} and {@code open_line} (landed on who), {@code feint} (thrown at who).
	 */
	public static final List<java.util.function.BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>>> EVENTS = new CopyOnWriteArrayList<>();

	/**
	 * Server → a trained player: a lesson's progress card (title, text), kept up to date in place on the top-right tip
	 * card rather than stacking a card a step.
	 */
	public record LessonCard(net.minecraft.network.chat.Component title, net.minecraft.network.chat.Component text)
		implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<LessonCard> TYPE = new Type<>(com.jaymospowers.JaymosPowers.id("lesson_card"));
		public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, LessonCard> CODEC =
			net.minecraft.network.codec.StreamCodec.composite(
				net.minecraft.network.chat.ComponentSerialization.STREAM_CODEC, LessonCard::title,
				net.minecraft.network.chat.ComponentSerialization.STREAM_CODEC, LessonCard::text,
				LessonCard::new);

		@Override
		public Type<LessonCard> type() {
			return TYPE;
		}
	}

	/** A player's training, while it's on. */
	private static final class Lesson {
		LivingEntity coach;
		long until;
		long lastLine = -10_000L;
		final Map<String, Long> said = new HashMap<>();
		int blocks, covered;
		/** A parry's riposte not yet thrown: by when it's owed (-1: none). */
		long answerBy = -1L;
		boolean winded;

		Lesson(LivingEntity coach, long until) {
			this.coach = coach;
			this.until = until;
		}
	}

	/** The last blow told coming at a player: whose, red, yellow, when. */
	private record Blow(UUID attacker, boolean heavy, boolean yellow, long at) {
	}

	/** A player's warnings: when the last was called, and each kind. */
	private static final class Warned {
		long last = -10_000L;
		final Map<String, Long> said = new HashMap<>();
	}

	private static final Map<UUID, Lesson> LESSONS = new HashMap<>();
	private static final Map<UUID, Blow> BLOWS = new HashMap<>();
	private static final Map<UUID, Warned> WARNED = new HashMap<>();

	private Coaching() {
	}

	public static void init() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(LessonCard.TYPE, LessonCard.CODEC);
		Guard.PARRIED.register((player, attacker, perfect) -> parried(player, perfect));
		ServerTickEvents.END_SERVER_TICK.register(Coaching::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LESSONS.clear();
			BLOWS.clear();
			WARNED.clear();
		});
	}

	// ---- who's coaching -----------------------------------------------------------------------------------------------

	/** {@code coach} is training {@code player} for the next {@code ticks} ({@code StopTiming#watch}: whoever's blows are told). */
	public static void coach(ServerPlayer player, LivingEntity coach, int ticks) {
		long until = player.level().getGameTime() + ticks;
		Lesson lesson = LESSONS.get(player.getUUID());
		if (lesson == null) {
			LESSONS.put(player.getUUID(), new Lesson(coach, until));
			return;
		}
		lesson.coach = coach;
		lesson.until = Math.max(lesson.until, until);
	}

	/** Whether someone is training {@code player} just now. */
	public static boolean coached(Player player) {
		if (LESSONS.isEmpty()) {
			return false;
		}
		Lesson lesson = LESSONS.get(player.getUUID());
		return lesson != null && lesson.until >= player.level().getGameTime();
	}

	private static @Nullable Lesson lesson(ServerPlayer player) {
		if (LESSONS.isEmpty()) {
			return null;
		}
		Lesson lesson = LESSONS.get(player.getUUID());
		return lesson != null && lesson.until >= player.level().getGameTime() && lesson.coach.isAlive() && !lesson.coach.isRemoved()
			? lesson : null;
	}

	// ---- what happened ----------------------------------------------------------------------------------------------

	/**
	 * ({@code IncomingBlows}) A blow from {@code attacker} is coming at {@code player}: remembered for how it's met, and in a
	 * real fight a companion may call it.
	 */
	public static void incoming(ServerPlayer player, LivingEntity attacker, boolean heavy, boolean yellow) {
		long now = player.level().getGameTime();
		if (coached(player)) {
			BLOWS.put(player.getUUID(), new Blow(attacker.getUUID(), heavy, yellow, now));
			return;
		}
		if (SPEAKERS.isEmpty()) {
			return;
		}
		String cue = warning(player, attacker, heavy, yellow);
		if (cue == null) {
			return;
		}
		Warned w = WARNED.computeIfAbsent(player.getUUID(), id -> new Warned());
		Long last = w.said.get(cue);
		if (now - w.last < WARN_EVERY || last != null && now - last < WARN_AGAIN) {
			return;
		}
		if (speak(player, attacker, cue)) {
			w.last = now;
			w.said.put(cue, now);
		} else {
			// nobody to call it: don't look again for a second
			w.last = now - WARN_EVERY + WARN_RETRY;
		}
	}

	/** What's worth calling about a blow coming at {@code player}: from behind first, then a yellow, a red, a shot from afar. */
	private static @Nullable String warning(ServerPlayer player, LivingEntity attacker, boolean heavy, boolean yellow) {
		Vec3 to = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		double dist = to.length();
		if (dist > 1.0E-3 && dist <= BEHIND_NEAR) {
			Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
			if (look.lengthSqr() > 1.0E-4 && look.normalize().dot(to.scale(1.0 / dist)) < BEHIND) {
				return "warn.behind";
			}
		}
		if (yellow) {
			return "warn.yellow";
		}
		if (heavy) {
			return "warn.red";
		}
		return dist > FAR ? "warn.ranged" : null;
	}

	/**
	 * ({@code StopTiming}) {@code player} met a blow of {@code attacker}'s: {@code how} is the word told over it (perfect,
	 * parry, block, dodge, ability, through, late, open); {@code line} the line it came on (high, middle, low).
	 */
	public static void met(ServerPlayer player, LivingEntity attacker, String how, String line) {
		met(player, attacker, how, line, null);
	}

	/**
	 * As {@link #met}; {@code why} says why an open blow found no guard though the guard key was held ("swing": the
	 * player's own swing or a flinch had it down), so the coach says that, not "guard up" (Andy, 2026-12-17).
	 */
	public static void met(ServerPlayer player, LivingEntity attacker, String how, String line, @org.jspecify.annotations.Nullable String why) {
		Lesson lesson = lesson(player);
		if (lesson == null) {
			return;
		}
		event(player, attacker, "met." + how);
		Blow blow = BLOWS.get(player.getUUID());
		boolean fresh = blow != null && blow.attacker().equals(attacker.getUUID()) && player.level().getGameTime() - blow.at() <= BLOW_MEMORY;
		boolean red = fresh && blow.heavy(), yellow = fresh && blow.yellow();
		switch (how) {
			case "perfect", "parry" -> {
				lesson.blocks = 0;
				say(player, lesson, how, true, LINE_EVERY);
			}
			case "dodge" -> say(player, lesson, "dodge", true, LINE_EVERY);
			case "block" -> {
				if (++lesson.blocks >= EARLY_BLOCKS && say(player, lesson, "early", false, LINE_EVERY)) {
					lesson.blocks = 0;
				}
			}
			case "through" -> say(player, lesson, yellow ? "yellow" : red ? "red" : "line." + line, false, LINE_EVERY);
			case "late" -> say(player, lesson, yellow ? "yellow" : red ? "red" : "late", false, LINE_EVERY);
			case "open" -> say(player, lesson, yellow ? "yellow" : red ? "red" : "swing".equals(why) ? "swung" : "open", false, LINE_EVERY);
			default -> {
			}
		}
	}

	/** {@code player} parried: the riposte is owed, and called for if it doesn't come. */
	private static void parried(ServerPlayer player, boolean perfect) {
		Lesson lesson = lesson(player);
		if (lesson != null) {
			lesson.answerBy = player.level().getGameTime() + (perfect ? Guard.PERFECT_RIPOSTE_TICKS : Guard.PARRY_RIPOSTE_TICKS);
		}
	}

	/** ({@code Guard#riposte}) {@code player}'s riposte landed. */
	public static void riposted(ServerPlayer player, LivingEntity victim) {
		Lesson lesson = lesson(player);
		if (lesson != null) {
			event(player, victim, "riposte");
			lesson.answerBy = -1L;
			say(player, lesson, "riposte", true, LINE_EVERY);
		}
	}

	/** ({@code OpenLines#whiffed}) {@code player} swung at nothing. */
	public static void whiffed(ServerPlayer player) {
		Lesson lesson = lesson(player);
		if (lesson != null) {
			say(player, lesson, "whiff", false, LINE_EVERY);
		}
	}

	/** ({@code OpenLines#damage}) {@code player}'s blow fell on a covered line. */
	public static void covered(ServerPlayer player) {
		Lesson lesson = lesson(player);
		if (lesson != null && ++lesson.covered >= HAMMER_HITS && say(player, lesson, "hammering", false, LINE_EVERY)) {
			lesson.covered = 0;
		}
	}

	/** ({@code OpenLines#landed}) {@code player}'s blow went in on the open line. */
	public static void openLine(ServerPlayer player, LivingEntity target) {
		Lesson lesson = lesson(player);
		if (lesson != null) {
			event(player, target, "open_line");
			lesson.covered = 0;
			say(player, lesson, "open_line", true, LINE_EVERY);
		}
	}

	/** ({@code StringEngine}) {@code player}'s string blow landed on {@code target}: steered by {@code steer} ({@code Steer}), or the finisher. */
	public static void struck(ServerPlayer player, LivingEntity target, int steer, boolean finisher) {
		if (lesson(player) == null || EVENTS.isEmpty()) {
			return;
		}
		if (finisher) {
			event(player, target, "finisher");
		} else if (steer >= 0) {
			event(player, target, "steer." + steer);
		}
	}

	/** ({@code OpenLines#feinted}) {@code player} feinted at {@code target}. */
	public static void feinted(ServerPlayer player, LivingEntity target) {
		if (lesson(player) != null) {
			event(player, target, "feint");
		}
	}

	private static void event(ServerPlayer player, LivingEntity who, String what) {
		if (EVENTS.isEmpty()) {
			return;
		}
		Map.Entry<LivingEntity, String> e = new AbstractMap.SimpleImmutableEntry<>(who, what);
		for (java.util.function.BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>> listener : EVENTS) {
			try {
				listener.accept(player, e);
			} catch (RuntimeException ex) {
				com.jaymospowers.JaymosPowers.LOGGER.debug("A lesson's count failed", ex);
			}
		}
	}

	/** (Kingdoms' lesson ladder) {@code player}'s lesson card shows {@code title} and {@code text}, kept up to date in place. */
	public static void card(ServerPlayer player, net.minecraft.network.chat.Component title, net.minecraft.network.chat.Component text) {
		if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, LessonCard.TYPE)) {
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new LessonCard(title, text));
		}
	}

	// ---- saying it ----------------------------------------------------------------------------------------------------

	/** The coach says {@code cue}, if it's time for a line and it wasn't said lately: true if it was. */
	private static boolean say(ServerPlayer player, Lesson lesson, String cue, boolean praise, int gap) {
		long now = player.level().getGameTime();
		String kind = cue.startsWith("line.") ? "line" : cue;
		Long last = lesson.said.get(kind);
		if (now - lesson.lastLine < gap || last != null && now - last < CUE_AGAIN) {
			return false;
		}
		if (praise && player.getRandom().nextFloat() >= PRAISE_CHANCE) {
			return false;
		}
		if (!speak(player, lesson.coach, cue)) {
			return false;
		}
		lesson.lastLine = now;
		lesson.said.put(kind, now);
		return true;
	}

	private static boolean speak(ServerPlayer player, LivingEntity who, String cue) {
		Map.Entry<LivingEntity, String> call = new AbstractMap.SimpleImmutableEntry<>(who, cue);
		for (BiPredicate<ServerPlayer, Map.Entry<LivingEntity, String>> speaker : SPEAKERS) {
			try {
				if (speaker.test(player, call)) {
					return true;
				}
			} catch (RuntimeException e) {
				com.jaymospowers.JaymosPowers.LOGGER.debug("A coach's line wasn't said", e);
			}
		}
		return false;
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (LESSONS.isEmpty() || server.getTickCount() % 5 != 0) {
			return;
		}
		Iterator<Map.Entry<UUID, Lesson>> it = LESSONS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Lesson> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Lesson lesson = entry.getValue();
			if (player == null || lesson.until < player.level().getGameTime() || !lesson.coach.isAlive() || lesson.coach.isRemoved()) {
				it.remove();
				BLOWS.remove(entry.getKey());
				continue;
			}
			long now = player.level().getGameTime();
			if (lesson.answerBy >= 0L && now > lesson.answerBy + ANSWER_LATE) {
				lesson.answerBy = -1L;
				say(player, lesson, "no_answer", false, ANSWER_GAP);
			}
			boolean winded = Feathers.exhausted(player);
			if (winded && !lesson.winded) {
				say(player, lesson, "winded", false, LINE_EVERY);
			}
			lesson.winded = winded;
		}
	}

	private static void forget(UUID player) {
		LESSONS.remove(player);
		BLOWS.remove(player);
		WARNED.remove(player);
	}
}
