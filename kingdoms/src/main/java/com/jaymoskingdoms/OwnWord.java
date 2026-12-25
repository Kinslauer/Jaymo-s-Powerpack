package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * What a player says of where they come from, and what comes of it (Andy's story picks, 2026-12-25: "When they ask, your
 * answer counts", "Tell your story yourself", "Caught in a lie", "Someone wants paying to keep quiet").
 * <ul>
 * <li>Asked "Have you come far?" ({@link Approaches}), over a friend's talk ({@link AskTopics}) or at a tavern's table: the
 * truth of how their life started ({@link StoryTalk#landed}), "I'd rather not say", or one of two things made up.</li>
 * <li>Whoever hears it keeps it ({@link Word}), and in half a day it's all over that realm: folk there bring it up once each,
 * with the name of the one who told them.</li>
 * <li>Two who were told different things and meet, or one who knows better, say so. It costs hearts and trust, unless there
 * was something to hide and they're the kind to see why.</li>
 * <li>A greedy or spiteful one who knows something you'd sooner keep quiet names a price, once.</li>
 * </ul>
 * All of it is on the player and goes with their life. Nothing is told, or kept, under a mask.
 */
final class OwnWord {
	// ---- tuning ----
	/** The chance a stranger's question is this one, while they've not been told. */
	static final float ASK_CHANCE = 0.5F;
	/** How long till it's round the realm (ticks), and the most words kept (the oldest goes first). */
	static final long ROUND = 12000L;
	static final int MOST = 64;
	/** How long (ticks) before word of how it really was catches up with a lie, where word of it reaches. */
	static final long FOUND_OUT = 3L * 24000L;
	/** Hearts: for the truth, for a hard truth told to a kind soul, for a dark one told to a hard soul; caught in a lie (and trust). */
	static final int TRUTH_HEARTS = 4, HURT_HEARTS = 8, DARK_HEARTS = -4, CAUGHT_HEARTS = -8, CAUGHT_TRUST = -15;
	/** Hearts from which someone is friend enough to be told unasked. */
	static final int FRIEND = PlayerStory.FRIEND_HEARTS;
	/** How near (blocks) the other one told must be for the two to compare; how near a table's listeners sit. */
	static final double TOGETHER = 12.0, TABLE = 6.0;
	/** How often (ticks) tables and those who'd be paid are looked at, how near they come to ask, and how long between (ticks). */
	static final int EVERY = 100;
	static final double PRICE_NEAR = 4.0;
	static final long TABLE_AGAIN = 24000L, PRICE_AGAIN = 3L * 24000L;
	/** What they ask to keep quiet (emeralds' worth, in the realm's own coin), and what it does to your name there if you won't. */
	static final int PRICE_LEAST = 6, PRICE_MORE = 9, PRICE_REP = -5;
	/** Lines of each. */
	static final int LINES = 3;

	/** What was said: the truth, nothing, or one of the things made up. */
	static final String TRUE = "true", NONE = "none";
	static final List<String> MADE_UP = List.of("fisherfolk", "merchants", "farmers", "pilgrims");

	/** Starts folk feel for, and starts some would hold against you; the rest are only a story. */
	private static final Set<String> HURT = Set.of("captive", "chained", "rock_bottom", "burned", "snowed", "shipwreck", "cave", "lab", "cast_out",
		"evicted", "unarmed", "city");
	private static final Set<String> DARK = Set.of("banished", "sentenced", "hideout", "greenskin", "moon_cursed", "bitten", "demon", "monsterborn");
	/** Starts with their own way of telling it ({@code story.jaymoskingdoms.own.true.<start>}); any other says {@code other}. */
	private static final Set<String> TOLD = Set.of("city", "banished", "cave", "shipwreck", "sworn", "village", "monolith", "wild", "skyfall", "timelost",
		"burned", "snowed", "captive", "whalers", "unarmed", "chained", "rock_bottom", "sentenced", "evicted", "hideout", "cast_out", "greenskin",
		"heirloom", "trader", "pup", "nobodies", "lab", "android", "moon_cursed", "bitten", "moon", "verdant", "rustfall", "maw", "demon", "afterlife",
		"haven", "honor_squire");

	/** The key in a villager's {@link Recollections.Bearing#talks} for having brought up what they heard. */
	private static final String SAID = "story/own";

	/** One telling: to whom (and their name), in which realm (its id; -1: none), what was said, when, and whether it's been seen through. */
	record Word(UUID to, String name, int realm, String said, long at, boolean caught) {
		static final Codec<Word> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.STRING_CODEC.fieldOf("to").forGetter(Word::to),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Word::name),
			Codec.INT.optionalFieldOf("realm", -1).forGetter(Word::realm),
			Codec.STRING.fieldOf("said").forGetter(Word::said),
			Codec.LONG.fieldOf("at").forGetter(Word::at),
			Codec.BOOL.optionalFieldOf("caught", false).forGetter(Word::caught)).apply(i, Word::new));

		boolean lie() {
			return MADE_UP.contains(this.said);
		}

		Word seenThrough() {
			return new Word(this.to, this.name, this.realm, this.said, this.at, true);
		}
	}

	/** On a player: what they've told of themselves, oldest first. Saved, kept through death; a new life starts with none. */
	static final AttachmentType<List<Word>> WORDS = AttachmentRegistry.create(JaymosKingdoms.id("own_word"),
		builder -> builder.persistent(Word.CODEC.listOf()).copyOnDeath());
	/** On a player: who has named them a price already, and when. */
	static final AttachmentType<Map<String, Long>> PRICED = AttachmentRegistry.create(JaymosKingdoms.id("own_word_priced"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** Player → when a tavern's table last asked them. */
	private static final Map<UUID, Long> TABLED = new HashMap<>();

	private OwnWord() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("own word attachments: {} {}", WORDS, PRICED);
		ServerTickEvents.END_SERVER_TICK.register(OwnWord::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TABLED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TABLED.clear());
	}

	// ---- what there is to tell -------------------------------------------------------------------------------------------

	/** How {@code player}'s life started, if there's a start to tell of; else null. */
	private static @Nullable String start(ServerPlayer player) {
		for (PlayerStory.Chapter c : PlayerStory.of(player)) {
			if (c.type() == PlayerStory.Kind.START) {
				return c.about();
			}
		}
		return null;
	}

	/** What {@code who} was told, or null. */
	private static @Nullable Word toldTo(ServerPlayer player, LivingEntity who) {
		for (Word w : player.getAttachedOrElse(WORDS, List.of())) {
			if (w.to().equals(who.getUUID())) {
				return w;
			}
		}
		return null;
	}

	/** {@code player} has given {@code who} their own word on where they come from, whatever it was. */
	static boolean answered(ServerPlayer player, LivingEntity who) {
		return toldTo(player, who) != null;
	}

	/** {@code who} could be told where {@code player} comes from: there's something to tell, and they don't know it yet. */
	static boolean canTell(ServerPlayer player, LivingEntity who) {
		return who instanceof Villager v && !v.isBaby() && start(player) != null && Identities.maskedAs(player) == null
			&& !Identities.hiddenFrom(player, who) && toldTo(player, who) == null && !knowsBetter(player, who);
	}

	/** {@code who} saw how {@code player}'s life started, or was about it. */
	private static boolean knowsBetter(ServerPlayer player, LivingEntity who) {
		return PlayerStory.knows(player, who, PlayerStory.Kind.START) == PlayerStory.Step.THERE || StoryTalk.shipmate(player.level(), player, who)
			|| StoryTalk.swornFellow(player, who);
	}

	/** The answers {@code player} could give {@code who}: the truth, nothing, and two things made up (the same two each time they ask). */
	static List<String> answers(ServerPlayer player, LivingEntity who) {
		String raised = PlayerStory.of(player).isEmpty() ? null : raised(player);
		List<String> made = new ArrayList<>(MADE_UP);
		// (what they really were raised by isn't made up)
		made.remove(raised);
		int from = Math.floorMod(who.getUUID().hashCode(), made.size());
		return List.of(TRUE, NONE, made.get(from), made.get((from + 1) % made.size()));
	}

	private static @Nullable String raised(ServerPlayer player) {
		LifeStory.Answer a = LifeStory.answer(player, LifeStory.Question.RAISED);
		return a == null ? null : a.key();
	}

	/** {@code answer}, as {@code player} would say it. */
	static Component label(ServerPlayer player, String answer) {
		String start = start(player);
		return Component.translatable("story.jaymoskingdoms.own." + (answer.equals(TRUE) ? "true." + (start != null && TOLD.contains(start) ? start : "other") : answer));
	}

	// ---- telling it --------------------------------------------------------------------------------------------------------

	/** {@code player} gave {@code who} this {@code answer}: they keep it, and it warms or cools them. What they say to it. */
	static Component told(ServerPlayer player, LivingEntity who, String answer) {
		String start = start(player);
		remember(player, who, answer);
		int n = who.getRandom().nextInt(LINES);
		String k = "story.jaymoskingdoms.own.reply.";
		if (!answer.equals(TRUE) || start == null) {
			return Component.translatable(k + (answer.equals(NONE) ? "none." : "made_up.") + n);
		}
		PlayerStory.tellStart(who, player);
		boolean hard = hard(who);
		if (HURT.contains(start)) {
			McaCompat.hearts(who, player, HURT_HEARTS);
			return Component.translatable(k + "hurt." + n);
		}
		if (DARK.contains(start)) {
			McaCompat.hearts(who, player, hard ? DARK_HEARTS : TRUTH_HEARTS);
			return Component.translatable(k + (hard ? "dark_hard." : "dark.") + n);
		}
		McaCompat.hearts(who, player, TRUTH_HEARTS);
		return Component.translatable(k + "story." + n);
	}

	private static void remember(ServerPlayer player, LivingEntity who, String answer) {
		ServerLevel level = player.level();
		Faction realm = Banners.owner(level.getServer(), ChunkPos.containing(who.blockPosition()));
		List<Word> next = new ArrayList<>(player.getAttachedOrElse(WORDS, List.of()));
		next.removeIf(w -> w.to().equals(who.getUUID()));
		next.add(new Word(who.getUUID(), who.getName().getString(), realm == null ? -1 : realm.id(), answer, level.getGameTime(), false));
		while (next.size() > MOST) {
			next.remove(0);
		}
		player.setAttached(WORDS, List.copyOf(next));
	}

	/** {@code player} tells {@code who}, who asked in {@code words}; those in {@code by} hear it too. */
	static void ask(ServerPlayer player, LivingEntity who, Component words, List<Villager> by) {
		List<Menus.Choice> choices = new ArrayList<>();
		for (String answer : answers(player, who)) {
			choices.add(Menus.Choice.of(label(player, answer), p -> {
				if (!who.isAlive()) {
					return;
				}
				Component reply = told(p, who, answer);
				for (Villager v : by) {
					if (v.isAlive() && v != who && canTell(p, v)) {
						remember(p, v, answer);
					}
				}
				Speech.tell(p.level(), who, p, reply, Speech.WHITE);
			}));
		}
		Menus.ask(player, who, words, choices);
	}

	/** Friend enough to be told without asking ({@link AskTopics}). */
	static boolean friend(ServerPlayer player, Villager v) {
		return McaCompat.heartsOf(v, player) >= FRIEND && canTell(player, v);
	}

	// ---- what comes of it -------------------------------------------------------------------------------------------------

	/** {@code who} has something to say to {@code player} of what they, or their neighbours, were told. */
	static boolean hasWord(LivingEntity who, ServerPlayer player) {
		return who instanceof Villager v && !player.getAttachedOrElse(WORDS, List.of()).isEmpty() && Identities.maskedAs(player) == null
			&& !Identities.hiddenFrom(player, who) && (caught(v, player) != null || heard(v, player) != null);
	}

	/** {@code who} says it: they've seen through what they were told, or a neighbour has passed it on. False if there was nothing. */
	static boolean speak(ServerLevel level, ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || !hasWord(who, player)) {
			return false;
		}
		int n = v.getRandom().nextInt(LINES);
		String k = "story.jaymoskingdoms.own.";
		Component words;
		Caught caught = caught(v, player);
		if (caught != null) {
			String start = start(player);
			boolean why = !hard(v) && start != null && (HURT.contains(start) || DARK.contains(start));
			words = caught.other() == null ? Component.translatable(k + "caught.knew." + n, as(caught.mine().said()))
				: caught.mine().lie() && caught.other().lie()
					? Component.translatable(k + "caught.two." + n, as(caught.mine().said()), caught.other().name(), as(caught.other().said()))
					: Component.translatable(k + "caught.one." + n, caught.other().name());
			if (why) {
				words = Component.translatable(k + "caught.why." + n);
			} else {
				McaCompat.hearts(v, player, CAUGHT_HEARTS);
				Recollections.bear(v, player, b -> new Recollections.Bearing(Math.max(-100, b.trust() + CAUGHT_TRUST), b.respect(), b.warmth(), b.settled(),
					b.talks(), b.quarrel()));
			}
			player.setAttached(WORDS, player.getAttachedOrElse(WORDS, List.of()).stream()
				.map(w -> w.equals(caught.mine()) || w.equals(caught.other()) ? w.seenThrough() : w).toList());
		} else {
			Word heard = heard(v, player);
			if (heard == null) {
				return false;
			}
			String start = start(player);
			String about = heard.lie() ? "made_up" : start != null && HURT.contains(start) ? "hurt" : start != null && DARK.contains(start) ? "dark" : "story";
			words = Component.translatable(k + "heard." + about + "." + n, heard.name(), heard.lie() ? as(heard.said()) : Component.empty());
			PlayerStory.tell(v, player, SAID);
		}
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.sayTo(level, v, player, words, Speech.WHITE);
		Mentions.made(level, v, player, words);
		return true;
	}

	/** What {@code who} was told, and the one who was told otherwise (null: {@code who} knows better themselves). */
	private record Caught(Word mine, @Nullable Word other) {
	}

	private static @Nullable Caught caught(Villager who, ServerPlayer player) {
		Word mine = toldTo(player, who);
		if (mine == null || mine.caught() || mine.said().equals(NONE)) {
			return null;
		}
		PlayerStory.Step truth = mine.lie() ? PlayerStory.knows(player, who, PlayerStory.Kind.START) : null;
		if (truth == PlayerStory.Step.THERE || truth == PlayerStory.Step.HEARD && player.level().getGameTime() - mine.at() >= FOUND_OUT) {
			return new Caught(mine, null);
		}
		for (Word w : player.getAttachedOrElse(WORDS, List.of())) {
			if (w.caught() || w.said().equals(NONE) || w.said().equals(mine.said())) {
				continue;
			}
			if (player.level().getEntity(w.to()) instanceof LivingEntity other && other.isAlive() && other.distanceTo(who) <= TOGETHER && who.hasLineOfSight(other)) {
				return new Caught(mine, w);
			}
		}
		return null;
	}

	/** What's gone round {@code who}'s realm of {@code player}, that they've not been told themselves or brought up; or null. */
	private static @Nullable Word heard(Villager who, ServerPlayer player) {
		if (toldTo(player, who) != null || knowsBetter(player, who) || Recollections.bearingOf(who, player).talks().containsKey(SAID)) {
			return null;
		}
		Faction realm = Banners.owner(player.level().getServer(), ChunkPos.containing(who.blockPosition()));
		long now = player.level().getGameTime();
		Word last = null;
		for (Word w : player.getAttachedOrElse(WORDS, List.of())) {
			if (realm != null && w.realm() == realm.id() && !w.caught() && !w.said().equals(NONE) && now - w.at() >= ROUND) {
				last = w;
			}
		}
		return last;
	}

	private static Component as(String said) {
		return Component.translatable("story.jaymoskingdoms.own.as." + said);
	}

	private static boolean hard(LivingEntity who) {
		return switch (Temperaments.of(who)) {
			case GREEDY, SPITEFUL, PROUD, SUSPICIOUS, HOTHEADED -> true;
			case null, default -> false;
		};
	}

	// ---- a tavern's table, and those who'd be paid ------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			if (!player.isAlive() || player.isSpectator() || Identities.maskedAs(player) != null || start(player) == null
				|| !Mentions.due(player, level.getGameTime()) || Conversations.busy(player) || Menus.asking(player) || Handshakes.awaited(player)) {
				continue;
			}
			if (!table(level, player)) {
				price(level, player);
			}
		}
	}

	/** Sat in a tavern with folk about: one of them asks for the story, and the whole table hears it. */
	private static boolean table(ServerLevel level, ServerPlayer player) {
		Entity seat = player.getVehicle();
		long now = level.getGameTime();
		Long last = TABLED.get(player.getUUID());
		if (seat == null || seat instanceof LivingEntity || last != null && now - last < TABLE_AGAIN && now >= last
			|| Taverns.houses(level).stream().noneMatch(h -> h.isInside(player.blockPosition()))) {
			return false;
		}
		List<Villager> by = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TABLE), v -> StoryRemarks.speaks(v, player));
		for (Villager v : by) {
			if (by.size() > 1 && canTell(player, v) && Mentions.turn(level, v, player)) {
				Component words = Component.translatable("story.jaymoskingdoms.own.table." + v.getRandom().nextInt(LINES));
				TABLED.put(player.getUUID(), now);
				Mentions.made(level, v, player, words);
				ask(player, v, words, by);
				return true;
			}
		}
		return false;
	}

	/** Something {@code who} knows that {@code player} would sooner keep quiet: a lie seen through, a dark start, or trouble with the law. */
	private static boolean secret(ServerPlayer player, Villager who) {
		Word mine = toldTo(player, who);
		String start = start(player);
		boolean open = player.getAttachedOrElse(WORDS, List.of()).stream().anyMatch(w -> w.said().equals(TRUE));
		PlayerStory.Step began = PlayerStory.knows(player, who, PlayerStory.Kind.START);
		return mine != null && mine.lie() && mine.caught()
			|| !open && start != null && DARK.contains(start) && (began == PlayerStory.Step.THERE || began == PlayerStory.Step.HEARD)
			|| PlayerStory.knows(player, who, PlayerStory.Kind.OUTLAW) == PlayerStory.Step.HEARD
			|| PlayerStory.knows(player, who, PlayerStory.Kind.BROKE_OUT) == PlayerStory.Step.HEARD;
	}

	/** A greedy or spiteful one close by, who knows such a thing, names a price. */
	private static void price(ServerLevel level, ServerPlayer player) {
		Map<String, Long> priced = player.getAttachedOrElse(PRICED, Map.of());
		long now = level.getGameTime();
		if (priced.values().stream().anyMatch(at -> now - at < PRICE_AGAIN && now >= at)) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(PRICE_NEAR), v -> StoryRemarks.speaks(v, player))) {
			Faction realm = Banners.owner(level.getServer(), ChunkPos.containing(v.blockPosition()));
			if (realm == null || realm.type() == FactionType.BARBARIAN || priced.containsKey(v.getUUID().toString())
				|| !(Temperaments.is(v, Temperaments.Temperament.GREEDY) || Temperaments.is(v, Temperaments.Temperament.SPITEFUL))
				|| !secret(player, v) || !Mentions.turn(level, v, player)) {
				continue;
			}
			Map<String, Long> next = new HashMap<>(priced);
			next.put(v.getUUID().toString(), now);
			player.setAttached(PRICED, Map.copyOf(next));
			int price = PRICE_LEAST + Math.floorMod(v.getUUID().hashCode(), PRICE_MORE);
			Component coin = Currencies.asked(level.getServer(), realm, price);
			String k = "story.jaymoskingdoms.own.price.";
			Component words = Component.translatable(k + "ask." + v.getRandom().nextInt(LINES), coin);
			Mentions.made(level, v, player, words);
			Menus.ask(player, v, words, List.of(
				Menus.Choice.of(Component.translatable(k + "pay", coin), Currencies.canPay(level.getServer(), player, realm, price), p -> {
					if (v.isAlive() && Currencies.canPay(level.getServer(), p, realm, price)) {
						Currencies.fine(level.getServer(), p, realm, price);
						Speech.tell(level, v, p, Component.translatable(k + "paid." + v.getRandom().nextInt(LINES)), Speech.WHITE);
					}
				}),
				Menus.Choice.of(Component.translatable(k + "refuse"), p -> {
					Faction f = Factions.get(level.getServer(), realm.id());
					if (v.isAlive() && f != null) {
						// (they tell it as it is, and it's round the realm in half a day)
						remember(p, v, TRUE);
						Reputation.change(p, f, PRICE_REP);
						Speech.tell(level, v, p, Component.translatable(k + "refused." + v.getRandom().nextInt(LINES)), Speech.RED);
					}
				})));
			return;
		}
	}
}
