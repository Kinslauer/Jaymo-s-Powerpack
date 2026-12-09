package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * (2026-12-09) Andy: "npcs also need some kind of flowchart or chat memory, so that the guard who asked who let me in
 * doesnt just switch off that topic when i talk to him." Each NPC keeps an open topic with each player: something they
 * said that wants an answer (Andy's question page, m1-m8).
 * <ul>
 * <li>What opens one ({@link Kind}): finding you in their home ({@link Trespass}: "Who let you in?"), the walk a guide is
 * taking you on ({@link Directions}), a question you walked off from when they came over to ask it ({@link Approaches}),
 * a warning they came over to give you, a refusal they gave you a reason for ({@link RefusalHints}), and any other
 * question said to you ({@link #heardTo}); these last three are weak: a strong one replaces them.</li>
 * <li>It stays open until answered, or until you've been out of their sight for {@link #EXPIRE_TICKS}. A strong one left
 * unanswered is {@linkplain Topic#dodged dodged}: they bring it up next time a little colder (a heart off, once), for a
 * day.</li>
 * <li>Talking to them with one open, they open with it in their own words instead of a fresh greeting
 * ({@code topic.jaymoskingdoms.<kind>.again.N}; {@code .dodged.N}), and the wheel shows only your answers to it and
 * "Change the subject" ({@link #DROP}) until it closes (client {@code TalkFirst}).</li>
 * <li>Each answer gets their reply; then the topic closes, moves on to a follow-up ({@link Topic#step}: "Who are you
 * looking for?"), or turns into something (trespass faster, a lie caught, a walk there).</li>
 * </ul>
 * The answers are MCA {@code main} answers named {@code jaymoskingdoms_topic_<kind>_<answer>} (our dialogue data), shown
 * only while their topic and step are open ({@code McaAnswersMixin}) and handled in {@code McaDialogueMixin}.
 */
public final class OpenTopics {
	/** Our answers' names start so. */
	public static final String PREFIX = "jaymoskingdoms_topic_";
	/** "Change the subject": leaves the topic (a cold one won't let you, and it costs you with them). */
	public static final String DROP = PREFIX + "drop";
	/** Out of their sight this long and a topic is let go (ticks): five minutes. */
	static final long EXPIRE_TICKS = 20L * 60 * 5;
	/** A dodged one is brought up for this long after (ticks): a day. */
	static final long DODGED_TICKS = 24000L;
	/** How near (blocks) and how often (ticks) they keep an eye on you. */
	static final double SIGHT = 24.0;
	static final int EVERY = 20;
	/** Lines per kind of line. */
	static final int LINES = 3;
	/** The chance one who finds you in their home sees through "I live here". */
	static final float CATCH_LIE = 0.6F;
	/** Trespass: "Sorry, I'm going" lets you be this long (ticks); "Mind your own business" adds this much suspicion. */
	static final int GOING_TICKS = 20 * 30;
	static final float MIND_SUSPICION = 6.0F;

	/** What a topic is about. A strong one is remembered when dodged; a weak one gives way to a strong one. */
	public enum Kind {
		TRESPASS("trespass", true),
		WALK("walk", true),
		ASKED("asked", true),
		/** A warning given you (they came over to warn you of something). */
		WARNING("warning", false),
		/** Something of yours they turned down, and said why ({@link RefusalHints}). */
		REFUSAL("refusal", false),
		QUESTION("question", false);

		final String key;
		final boolean strong;

		Kind(String key, boolean strong) {
			this.key = key;
			this.strong = strong;
		}
	}

	/** Each kind's answers by step ("" is the first): the answer's last part. */
	private static final Map<String, List<String>> ANSWERS = Map.of(
		"trespass", List.of("live", "door", "going", "seeking", "mind"),
		"trespass/seeking", List.of("healer", "butcher", "smith", "ruler", "nobody"),
		"walk", List.of("on", "far", "never"),
		"asked", List.of("sorry", "rather_not"),
		"warning", List.of("thanks", "handle"),
		"refusal", List.of("fair", "loss"),
		"question", List.of("honest", "dodge", "rude"));

	/** Lines that end in a question mark but want no answer (keys starting so). */
	private static final List<String> RHETORICAL = List.of("directions.", "talk_end.", "recall.", "story.", "talk_reply.", "topic.");

	public static final class Topic {
		final LivingEntity who;
		final Kind kind;
		/** What they said that opened it. */
		final Component said;
		/** The follow-up it's on ("" first). */
		String step = "";
		long seen;
		/** Left unanswered: brought up again, colder; {@link #until} is when it's let go. */
		boolean dodged, penalised;
		long until = Long.MAX_VALUE;

		Topic(LivingEntity who, Kind kind, Component said, long now) {
			this.who = who;
			this.kind = kind;
			this.said = said;
			this.seen = now;
		}

		List<String> answers() {
			String k = this.step.isEmpty() ? this.kind.key : this.kind.key + "/" + this.step;
			List<String> parts = ANSWERS.getOrDefault(k, List.of());
			String head = PREFIX + this.kind.key + "_" + (this.step.isEmpty() ? "" : this.step + "_");
			return parts.stream().map(p -> head + p).toList();
		}
	}

	/** "speaker/player" → their open topic. */
	private static final Map<String, Topic> OPEN = new HashMap<>();

	private OpenTopics() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(OpenTopics::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OPEN.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			String tail = "/" + handler.player.getUUID();
			server.execute(() -> OPEN.keySet().removeIf(k -> k.endsWith(tail)));
		});
	}

	private static String key(LivingEntity who, ServerPlayer player) {
		return who.getUUID() + "/" + player.getUUID();
	}

	// ---- opening and closing -------------------------------------------------------------------------------------------

	/** {@code who} said {@code said} to {@code player}, wanting an answer of kind {@code kind}: it's the open topic between them. */
	public static void open(LivingEntity who, ServerPlayer player, Kind kind, Component said) {
		if (who == player || !(who instanceof Villager)) {
			return;
		}
		String k = key(who, player);
		Topic was = OPEN.get(k);
		if (was != null && !kind.strong && was.kind.strong && !was.dodged) {
			// (a passing question doesn't push out something that matters)
			return;
		}
		if (was != null && was.kind == kind && !was.dodged) {
			// (asked again: still the same topic, where it had got to)
			was.seen = who.level().getGameTime();
			return;
		}
		OPEN.put(k, new Topic(who, kind, said, who.level().getGameTime()));
	}

	/** The topic between {@code who} and {@code player} is closed (answered, or over). */
	public static void close(LivingEntity who, ServerPlayer player) {
		OPEN.remove(key(who, player));
	}

	/** The topic of {@code kind} between {@code who} and {@code player}, if that's what's open, is closed. */
	public static void close(LivingEntity who, ServerPlayer player, Kind kind) {
		Topic t = OPEN.get(key(who, player));
		if (t != null && t.kind == kind) {
			OPEN.remove(key(who, player));
		}
	}

	/** What's open between {@code who} and {@code player}, or null. */
	public static @Nullable Topic of(LivingEntity who, ServerPlayer player) {
		return OPEN.get(key(who, player));
	}

	/**
	 * (From {@link Speech#sayTo}) {@code speaker} said {@code words} to {@code player} alone: a question opens a weak
	 * topic (only where nothing that matters more is open).
	 */
	static void heardTo(LivingEntity speaker, ServerPlayer player, Component words) {
		if (!(speaker instanceof Villager v) || v.isBaby() || !(words.getContents() instanceof TranslatableContents t)) {
			return;
		}
		for (String skip : RHETORICAL) {
			if (t.getKey().startsWith(skip)) {
				return;
			}
		}
		String text = words.getString().trim();
		if (text.endsWith("?") && !text.endsWith("...?")) {
			open(speaker, player, Kind.QUESTION, words);
		}
	}

	private static void tick(MinecraftServer server) {
		if (OPEN.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Iterator<Map.Entry<String, Topic>> it = OPEN.entrySet().iterator(); it.hasNext();) {
			Map.Entry<String, Topic> e = it.next();
			Topic t = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(UUID.fromString(e.getKey().substring(e.getKey().indexOf('/') + 1)));
			if (player == null || !t.who.isAlive() || t.who.isRemoved()) {
				it.remove();
				continue;
			}
			long now = t.who.level().getGameTime();
			if (t.dodged) {
				if (now > t.until) {
					it.remove();
				}
				continue;
			}
			boolean sees = player.level() == t.who.level() && t.who.distanceTo(player) <= SIGHT && t.who.hasLineOfSight(player);
			if (sees) {
				t.seen = now;
			} else if (now - t.seen > EXPIRE_TICKS) {
				if (t.kind.strong && t.kind != Kind.WALK) {
					// (m5) left hanging: they'll bring it up next time, a little colder
					t.dodged = true;
					t.until = now + DODGED_TICKS;
				} else {
					it.remove();
				}
			}
		}
	}

	// ---- the talk ------------------------------------------------------------------------------------------------------

	/** Whether {@code answer} is one of ours. */
	public static boolean isAnswer(@Nullable String answer) {
		return answer != null && answer.startsWith(PREFIX);
	}

	/** Whether {@code answer} shows for {@code player} on {@code who} now (only the open topic's answers, and Change the subject). */
	public static boolean offers(ServerPlayer player, LivingEntity who, String answer) {
		Topic t = of(who, player);
		if (t == null || t.dodged || !Languages.understands(player, who)) {
			return false;
		}
		return answer.equals(DROP) || t.answers().contains(answer);
	}

	/**
	 * (MCA's menu opening on {@code who}) With a topic open they open with it, in their words: what they asked, again
	 * (dodged: that you never answered, and a heart off for it, once); null with none.
	 */
	public static @Nullable Component opening(ServerPlayer player, LivingEntity who) {
		Topic t = of(who, player);
		if (t == null || !Languages.understands(player, who)) {
			return null;
		}
		RandomSource random = who.getRandom();
		String base = "topic.jaymoskingdoms." + t.kind.key + ".";
		if (t.dodged) {
			if (!t.penalised && who instanceof Villager v) {
				t.penalised = true;
				McaCompat.hearts(v, player, -1);
			}
			// (asked once more: it's open again, as it was)
			t.dodged = false;
			t.until = Long.MAX_VALUE;
			t.seen = who.level().getGameTime();
			return Component.translatable(base + "dodged." + random.nextInt(LINES), t.said);
		}
		String step = t.step.isEmpty() ? "" : t.step + ".";
		return Component.translatable(base + step + "again." + random.nextInt(LINES), t.said);
	}

	/** {@code player} picked {@code answer} on {@code v}: their reply, and what comes of it. The talk goes back to the wheel. */
	public static void answer(ServerPlayer player, Villager v, String answer) {
		Topic t = of(v, player);
		if (t == null || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		RandomSource random = level.getRandom();
		String tone = Replies.tone(player, v);
		if (answer.equals(DROP)) {
			if (t.kind.strong && tone.equals("cold")) {
				// a cold one won't have it
				McaCompat.hearts(v, player, -1);
				say(v, player, "drop.refused", tone, random, t.said);
				return;
			}
			if (t.kind.strong) {
				// (m5) dodged, as good as walking off: remembered, and brought up next time (not again this talk)
				t.dodged = true;
				t.penalised = true;
				McaCompat.hearts(v, player, -1);
				t.until = level.getGameTime() + DODGED_TICKS;
			} else {
				close(v, player);
			}
			say(v, player, "drop.allowed", tone, random, t.said);
			return;
		}
		if (!t.answers().contains(answer)) {
			return;
		}
		String part = answer.substring((PREFIX + t.kind.key + "_" + (t.step.isEmpty() ? "" : t.step + "_")).length());
		switch (t.kind) {
			case TRESPASS -> trespass(level, player, v, t, part, tone, random);
			case WALK -> Directions.walkAnswer(player, v, part);
			case ASKED -> {
				close(v, player);
				if (part.equals("sorry")) {
					McaCompat.hearts(v, player, 1);
				}
				say(v, player, "asked." + part, tone, random, t.said);
			}
			case WARNING -> {
				close(v, player);
				if (part.equals("thanks")) {
					McaCompat.hearts(v, player, 1);
				}
				say(v, player, "warning." + part, tone, random, t.said);
			}
			case REFUSAL -> {
				close(v, player);
				if (part.equals("loss")) {
					McaCompat.hearts(v, player, -1);
				}
				say(v, player, "refusal." + part, tone, random, t.said);
			}
			case QUESTION -> {
				close(v, player);
				if (part.equals("rude")) {
					McaCompat.hearts(v, player, -1);
				}
				say(v, player, "question." + part, tone, random, t.said);
			}
		}
	}

	/** "Who let you in?" answered. */
	private static void trespass(ServerLevel level, ServerPlayer player, Villager v, Topic t, String part, String tone, RandomSource random) {
		if (t.step.equals("seeking")) {
			close(v, player);
			if (part.equals("nobody")) {
				Trespass.bump(player, MIND_SUSPICION / 2);
				say(v, player, "trespass.seeking.nobody", tone, random, t.said);
				return;
			}
			// (they tell you where, or walk you there: Ask the Way, as anyone would) and you're let be on your way
			Trespass.excuse(player, v, GOING_TICKS);
			Component told = Directions.answer(player, v, part);
			McaCompat.talkSay(v, player, told != null ? told : line("trespass.seeking.unknown", tone, random, t.said));
			return;
		}
		switch (part) {
			case "live" -> {
				close(v, player);
				if (Trespass.belongs(player, v)) {
					// (true: your own household, a lodging, your farm family)
					Trespass.excuse(player, v, Integer.MAX_VALUE / 2);
					say(v, player, "trespass.live.true", tone, random, t.said);
				} else if (random.nextFloat() < CATCH_LIE) {
					// caught out: suspicion jumps, and they remember the lie
					McaCompat.hearts(v, player, -2);
					Trespass.bump(player, Trespass.WARN);
					Recollections.remember(v, player, Recollections.Kind.LIED, Component.translatable("topic.jaymoskingdoms.trespass.lie_detail"));
					level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
					say(v, player, "trespass.live.caught", tone, random, t.said);
				} else {
					Trespass.excuse(player, v, GOING_TICKS * 4);
					say(v, player, "trespass.live.believed", tone, random, t.said);
				}
			}
			case "door" -> {
				close(v, player);
				Trespass.ease(player, 0.5F);
				say(v, player, "trespass.door", tone, random, t.said);
			}
			case "going" -> {
				close(v, player);
				Trespass.excuse(player, v, GOING_TICKS);
				say(v, player, "trespass.going", tone, random, t.said);
			}
			case "seeking" -> {
				t.step = "seeking";
				say(v, player, "trespass.seeking.who", tone, random, t.said);
			}
			case "mind" -> {
				close(v, player);
				McaCompat.hearts(v, player, -1);
				Trespass.bump(player, MIND_SUSPICION);
				say(v, player, "trespass.mind", tone, random, t.said);
			}
			default -> {
			}
		}
	}

	private static Component line(String what, String tone, RandomSource random, Component said) {
		// (cold ones have their own lines; others share the plain ones)
		String key = "topic.jaymoskingdoms." + what + "." + (tone.equals("cold") ? "cold." : "") + random.nextInt(LINES);
		return Component.translatable(key, said);
	}

	/** {@code v}'s reply in the talk box. */
	private static void say(Villager v, ServerPlayer player, String what, String tone, RandomSource random, Component said) {
		McaCompat.talkSay(v, player, line(what, tone, random, said));
	}
}
