package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Talk of the world falling on ours, and of what was done about it (Andy, 2026-12-27: "research the events that led to
 * battleworld and use the influence for our talk options and responses"). Only the shape of that story is used, in our own
 * words: two worlds and one sky, people on both; whether to kill one for the other, and who's to say; rulers who know what it
 * takes and keep it quiet; how folk mean to spend the last day; too few seats; and living with it afterwards.
 * <ul>
 * <li><b>Everybody has a mind about it</b> ({@link Stand}), by their temperament, and keeps it.</li>
 * <li><b>Asked</b> ({@link AskTopics}, or typed): what they see, whether there are people on it, what they'd do, their last
 * day, who'd have a seat. Tell them what you'd do, and they remember it ({@link #MEANT_BREAK}, {@link #MEANT_SPARE}).</li>
 * <li><b>What the patrons say</b>: nothing, but each faith has a tale of a man in a hood who swore himself to theirs
 * ({@link #patrons}), and somebody has seen him since. It's the Gatekeeper, who threw the worlds together
 * ({@code starlight/boss/GatekeeperTalk}).</li>
 * <li><b>A ruler</b> asks whether to tell the people what it takes to stop it. What you say is done in that realm ({@link #TOLD}).</li>
 * <li><b>Afterwards</b>, for {@link #DAYS}, those who know you had a hand in it say so, against what you'd told them.</li>
 * </ul>
 * <p>
 * Now and then a second falls on another world while the first is still coming at ours, and they can be asked about that.
 * <p>
 * They come sooner after each that lands, and people have noticed. With the Gatekeeper dead they still come, half as often, and
 * whoever's asked has heard why: it never was him that let them go (Powers' {@code farshore.ShoreCradle}). That's said until its
 * brake is held.
 * <p>
 * How the sky stands is Powers' to say ({@link PowersCompat#skyWord}); without it nothing here is ever said.
 */
public final class SkyTalk {
	// ---- tuning ----
	/** How many days it's talked of after, and how long before an ending what you'd said of it still counts. */
	static final int DAYS = 12, SAID_BEFORE = 8;
	private static final int DAY = 24000;
	/** Lines of each kind; the questions put at once. */
	static final int LINES = 3, REMARKS = 2, ASKS = 4;
	/** Hearts: of one mind, of two; your word kept; broken (and the trust that goes with it); thanks; a kind soul's horror. */
	static final int AGREED = 3, AT_ODDS = -2, KEPT = 8, BETRAYED = -10, BETRAYED_TRUST = -20, THANKS = 4, HORROR = -5;
	/** How near (blocks) kin must be to be spoken of. */
	private static final double KIN = 48.0;
	/** The Overworld, as Powers counts the worlds; what's falling; how it ended (Powers' {@code Incursion.Kind}, {@code Aftermath}). */
	private static final int HOME = -1, LIVING = 0, STRIPPED = 3, PUSHED = 1, BROKEN = 2, LANDED = 3;

	private static final String K = "talk.jaymoskingdoms.sky.";
	/** Keys in a villager's {@link Recollections.Bearing#talks}: what the player told them ought to be done; that they've had their say after. */
	static final String MEANT_BREAK = "sky/break", MEANT_SPARE = "sky/spare", AFTER = "sky/after";

	/** What someone thinks should be done about it. */
	enum Stand {
		/** Them or us. */
		BREAK,
		/** There are people on it, and there must be another way. */
		SPARE,
		/** It's meant. */
		FATE,
		/** There's bread to bake. */
		WORK;

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** How the sky stands ({@link PowersCompat#skyWord}). */
	record Sky(int stage, int target, int kind, int lost, int how, int lastTarget, int lastKind, int since, boolean joined, int left, int step, boolean gone, int many, int lastOne) {
		/** Another world is falling on ours. */
		boolean falling() {
			return this.stage > 0 && this.target == HOME;
		}

		/** One was, not long ago. */
		boolean after() {
			return !falling() && this.how > 0 && this.lastTarget == HOME && this.since <= DAYS * DAY;
		}

		/** {@code far}, {@code closing} or {@code last}: how near it is. */
		String near() {
			return this.stage >= 3 ? "last" : this.stage == 2 ? "closing" : "far";
		}

		/** How the last one ended: {@code pushed}, {@code broken} (with people on it), {@code dead} (broken, with none) or {@code landed}. */
		String ended() {
			return this.how == PUSHED ? "pushed" : this.how == LANDED ? "landed" : this.lastKind == LIVING ? "broken" : "dead";
		}
	}

	/** What a realm's people were told, on a player's word to their ruler, and the day. */
	record Told(boolean told, long day) {
		static final Codec<Told> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("told").forGetter(Told::told),
			Codec.LONG.fieldOf("day").forGetter(Told::day)).apply(i, Told::new));
	}

	/** On the Overworld: faction id → what its people were told of the falling world. Saved. */
	static final AttachmentType<Map<String, Told>> TOLD = AttachmentRegistry.create(JaymosKingdoms.id("sky_told"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Told.CODEC)));

	private SkyTalk() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("sky talk attachment: {}", TOLD);
	}

	// ---- how things stand ------------------------------------------------------------------------------------------------

	static @Nullable Sky sky(ServerLevel level) {
		int[] w = PowersCompat.skyWord(level.getServer());
		return w == null || w.length < 8 ? null : new Sky(w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[7], w.length > 8 && w[8] != 0,
			w.length > 9 ? w[9] : 0, w.length > 10 ? w[10] : 0, w.length > 11 && w[11] != 0,
			w.length > 12 ? w[12] : w[0] > 0 ? 1 : 0, w.length > 13 ? w[13] : 0);
	}

	/** How long the world falling on the Overworld has left (ticks somebody plays); -1 with none, or without Powers. */
	public static int left(ServerLevel level) {
		Sky sky = sky(level);
		return sky != null && sky.falling() ? sky.left() : -1;
	}

	/** The sky as {@code who} could speak of it: they live under it, and something is falling or lately was; else null. */
	private static @Nullable Sky over(LivingEntity who) {
		if (!(who instanceof Villager v) || v.isBaby() || !(v.level() instanceof ServerLevel level) || !Stacked.in(v, Level.OVERWORLD)) {
			return null;
		}
		Sky sky = sky(level);
		return sky != null && (sky.falling() || sky.after() || sky.joined() || sky.gone()) ? sky : null;
	}

	/** There's something in the sky, or lately was, for {@code who} to talk of. */
	static boolean about(LivingEntity who) {
		return over(who) != null;
	}

	/** What {@code who} thinks should be done: by their temperament, and always the same. */
	static Stand stand(LivingEntity who) {
		boolean even = (who.getUUID().hashCode() & 1) == 0;
		return switch (Temperaments.of(who)) {
			case KINDHEARTED -> Stand.SPARE;
			case CHEERFUL, DUTIFUL -> even ? Stand.SPARE : Stand.WORK;
			case GREEDY -> Stand.WORK;
			case DEVOUT, GLOOMY, TIMID -> even ? Stand.FATE : Stand.SPARE;
			case BRAVE, PROUD, SUSPICIOUS, HOTHEADED, SPITEFUL -> Stand.BREAK;
			case null -> Stand.values()[Math.floorMod(who.getUUID().hashCode(), Stand.values().length)];
		};
	}

	private static long today(LivingEntity who) {
		return Math.floorDiv(who.level().getGameTime(), (long)DAY);
	}

	private static @Nullable Faction realm(Villager v) {
		return v.level() instanceof ServerLevel level ? Factions.around(level.getServer(), level, v.blockPosition(), Villages.VILLAGE_RADIUS) : null;
	}

	private static boolean rules(Villager v, @Nullable Faction f) {
		return f != null && v.level() instanceof ServerLevel level && Rulers.of(level, f) == v;
	}

	/** What {@code f}'s people were told of the one that's falling, or null: nothing yet. */
	private static @Nullable Told told(ServerLevel level, @Nullable Faction f) {
		Told t = f == null ? null : Factions.level(level.getServer()).getAttachedOrElse(TOLD, Map.of()).get(Integer.toString(f.id()));
		return t != null && Math.floorDiv(level.getGameTime(), (long)DAY) - t.day() <= SAID_BEFORE ? t : null;
	}

	private static void tell(ServerLevel level, Faction f, boolean told) {
		ServerLevel store = Factions.level(level.getServer());
		Map<String, Told> next = new HashMap<>(store.getAttachedOrElse(TOLD, Map.of()));
		next.put(Integer.toString(f.id()), new Told(told, Math.floorDiv(level.getGameTime(), (long)DAY)));
		store.setAttached(TOLD, Map.copyOf(next));
	}

	private static Component line(Villager v, String key, int lines) {
		return Component.translatable(K + key + "." + v.getRandom().nextInt(lines));
	}

	/** What someone of {@code faith} has heard of the man who swore himself to every patron: the key after {@link #K}. */
	static String patrons(@Nullable Patron faith) {
		return "patrons." + (faith == null ? "none" : faith.key);
	}

	// ---- asked -----------------------------------------------------------------------------------------------------------

	/** What {@code v} says first when asked about the sky. */
	static Component first(ServerPlayer player, Villager v, RandomSource random) {
		Sky sky = over(v);
		if (sky == null) {
			return Component.translatable(K + "none." + random.nextInt(LINES));
		}
		if (sky.joined()) {
			return line(v, "joined", LINES);
		}
		if (sky.after()) {
			return line(v, "after." + sky.ended(), LINES);
		}
		if (!sky.falling()) {
			return line(v, "gone.first", LINES);
		}
		return rules(v, realm(v)) ? line(v, "ruler.first", LINES) : line(v, "first." + sky.near(), LINES);
	}

	/** {@code player} asked {@code v} about the sky: they say, and more can be asked. */
	static void open(ServerPlayer player, Villager v) {
		menu(player, v, first(player, v, v.getRandom()), Set.of());
	}

	private static void menu(ServerPlayer player, Villager v, Component words, Set<String> asked) {
		Sky sky = over(v);
		List<Menus.Choice> choices = new ArrayList<>();
		if (sky != null && player.entityTags().contains("jaymospowers_quiet_hand")) {
			ask(player, v, asked, choices, "unmarked", () -> Component.translatable(K + (sky.gone() ? "unmarked.gone" : "unmarked")));
		}
		if (sky != null && sky.falling()) {
			falling(player, v, sky, asked, choices);
		} else if (sky != null && sky.joined()) {
			joined(player, v, sky, asked, choices);
		} else if (sky != null && sky.after()) {
			after(player, v, sky, asked, choices);
		} else if (sky != null) {
			ask(player, v, asked, choices, "still", () -> line(v, "gone.why", LINES));
		}
		choices.add(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
		}));
		Menus.ask(player, v, words, choices);
	}

	/** {@code q} as a choice, answered by {@code words}, if it hasn't been asked yet and there's room for it. */
	private static void ask(ServerPlayer player, Villager v, Set<String> asked, List<Menus.Choice> choices, String q, java.util.function.Supplier<Component> words) {
		if (!asked.contains(q) && choices.size() < ASKS) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q." + q), p -> {
				if (v.isAlive()) {
					menu(p, v, words.get(), with(asked, q));
				}
			}));
		}
	}

	private static Set<String> with(Set<String> asked, String q) {
		Set<String> next = new HashSet<>(asked);
		next.add(q);
		return next;
	}

	private static void falling(ServerPlayer player, Villager v, Sky sky, Set<String> asked, List<Menus.Choice> choices) {
		ServerLevel level = player.level();
		Faction f = realm(v);
		if (rules(v, f)) {
			if (SkyCouncil.arming(level.getServer(), f)) {
				choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.sky_council.confront"), p -> SkyCouncil.confront(p, v, f)));
			}
			Told told = told(level, f);
			if (told == null) {
				if (!asked.contains("know")) {
					choices.add(Menus.Choice.of(Component.translatable(K + "q.know"), p -> counsel(p, v, asked)));
				}
			} else {
				ask(player, v, asked, choices, "know", () -> line(v, "ruler." + (told.told() ? "told" : "hushed"), REMARKS));
			}
			Component voteLine = SkyCouncil.voteLine(level.getServer(), v.getRandom());
			if (voteLine != null) {
				ask(player, v, asked, choices, "vote", () -> voteLine);
			}
			ask(player, v, asked, choices, "do", () -> line(v, "ruler.do." + (stand(v) == Stand.SPARE ? "spare" : "break"), REMARKS));
			ask(player, v, asked, choices, "seat", () -> line(v, "ruler.seat", REMARKS));
			return;
		}
		Component voteLine = SkyCouncil.voteLine(level.getServer(), v.getRandom());
		if (voteLine != null) {
			ask(player, v, asked, choices, "vote", () -> voteLine);
		}
		ask(player, v, asked, choices, "people", () -> line(v, "people." + (sky.kind() == LIVING ? "living" : sky.kind() == STRIPPED ? "stripped" : "dead"), LINES));
		if (!asked.contains("do")) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.do"), p -> views(p, v, asked)));
		}
		if (sky.many() > 1) {
			ask(player, v, asked, choices, "two", () -> line(v, "two", LINES));
		}
		if (sky.lastOne() == 1) {
			ask(player, v, asked, choices, "last_one", () -> line(v, "last_one", LINES));
		}
		if (sky.lost() > 0) {
			ask(player, v, asked, choices, "others", () -> line(v, "others", REMARKS));
		}
		Patron faith = Faiths.of(v);
		if (!asked.contains("patrons")) {
			ask(player, v, asked, choices, "patrons", () -> Component.translatable(K + patrons(faith)));
		} else if (faith != null) {
			ask(player, v, asked, choices, "hood", () -> line(v, sky.gone() ? "gone.hood" : "hood", LINES));
		}
		if (sky.stage() >= 2) {
			ask(player, v, asked, choices, "last", () -> line(v, "last." + (stand(v) == Stand.WORK ? "work" : kin(v) ? "kin" : "alone"), LINES));
		}
		ask(player, v, asked, choices, "seat", () -> line(v, "seat." + stand(v).key(), REMARKS));
		if (f != null && f.type().isRealm() && !f.fallen()) {
			ask(player, v, asked, choices, "ruler", () -> {
				Told told = told(level, f);
				return line(v, "rulers." + (told == null ? "silent" : told.told() ? "told" : "hushed"), REMARKS);
			});
		}
	}

	private static boolean kin(Villager v) {
		return !v.level().getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(KIN), o -> o != v && o.isAlive() && McaCompat.kin(v, o) != McaCompat.STRANGERS).isEmpty();
	}

	/** They say what they'd do, and wait to hear what {@code player} would. */
	private static void views(ServerPlayer player, Villager v, Set<String> asked) {
		Stand stand = stand(v);
		List<Menus.Choice> choices = new ArrayList<>();
		for (String view : List.of("break", "spare", "unsure")) {
			choices.add(Menus.Choice.of(Component.translatable(K + "view." + view), p -> {
				if (v.isAlive()) {
					meant(p, v, view);
					menu(p, v, line(v, "view." + stand.key() + "." + view, REMARKS), with(asked, "do"));
				}
			}));
		}
		Menus.ask(player, v, line(v, "do." + stand.key(), LINES), choices);
	}

	/** {@code player} told {@code v} what ought to be done: they remember it, and like it or don't (once for each world that falls). */
	static void meant(ServerPlayer player, Villager v, String view) {
		if (view.equals("unsure")) {
			return;
		}
		boolean breaks = view.equals("break");
		boolean before = recent(v, player, MEANT_BREAK) || recent(v, player, MEANT_SPARE);
		Recollections.bear(v, player, b -> {
			Map<String, Long> m = new HashMap<>(b.talks());
			m.remove(breaks ? MEANT_SPARE : MEANT_BREAK);
			m.put(breaks ? MEANT_BREAK : MEANT_SPARE, today(v));
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
		Stand stand = stand(v);
		if (!before && (stand == Stand.BREAK || stand == Stand.SPARE)) {
			McaCompat.hearts(v, player, (stand == Stand.BREAK) == breaks ? AGREED : AT_ODDS);
		}
	}

	private static boolean recent(LivingEntity who, ServerPlayer player, String key) {
		Long at = Recollections.bearingOf(who, player).talks().get(key);
		return at != null && today(who) - at <= SAID_BEFORE;
	}

	/** A ruler asks {@code player} whether the people should hear what it takes to stop it; what they say is done. */
	private static void counsel(ServerPlayer player, Villager v, Set<String> asked) {
		List<Menus.Choice> choices = new ArrayList<>();
		for (boolean told : new boolean[] {true, false}) {
			String way = told ? "tell" : "hush";
			choices.add(Menus.Choice.of(Component.translatable(K + "counsel." + way), p -> {
				Faction f = realm(v);
				if (v.isAlive() && rules(v, f) && f != null) {
					tell(p.level(), f, told);
					menu(p, v, line(v, "counsel." + way, REMARKS), with(asked, "know"));
				}
			}));
		}
		choices.add(Menus.Choice.of(Component.translatable(K + "counsel.leave"), p -> menu(p, v, line(v, "counsel.leave", REMARKS), with(asked, "know"))));
		Menus.ask(player, v, line(v, "ruler.asks", REMARKS), choices);
	}

	private static void after(ServerPlayer player, Villager v, Sky sky, Set<String> asked, List<Menus.Choice> choices) {
		String ended = sky.ended();
		if (sky.how() != LANDED) {
			ask(player, v, asked, choices, "them", () -> line(v, "them." + ended, REMARKS));
		}
		ask(player, v, asked, choices, "sleep", () -> line(v, "sleep", LINES));
		if (sky.lastOne() == 2) {
			ask(player, v, asked, choices, "again", () -> line(v, "again.done", REMARKS));
		} else if (sky.gone()) {
			ask(player, v, asked, choices, "still", () -> line(v, "gone.why", LINES));
		} else if (sky.lastOne() != 3) {
			ask(player, v, asked, choices, "again", () -> line(v, sky.step() > 0 ? "again.sooner" : "again", REMARKS));
		}
		if (ended.equals("broken")) {
			Faction culprit = SkyCouncil.culprit(player.level().getServer());
			if (culprit != null) {
				ask(player, v, asked, choices, "who_broke", () -> Component.translatable("talk.jaymoskingdoms.sky_council.after_culprit." + v.getRandom().nextInt(LINES), culprit.name()));
			}
		}
		if (ended.equals("broken") && !asked.contains("own") && Identities.maskedAs(player) == null && PowersCompat.skyHand(player.level().getServer(), player.getUUID())) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.own"), p -> own(p, v, asked)));
		}
	}

	/** On the joined land (Jaymo's Powers' {@code pangaea}), for good: everybody remembers how it was, and nobody much likes the borders. */
	private static void joined(ServerPlayer player, Villager v, Sky sky, Set<String> asked, List<Menus.Choice> choices) {
		for (String q : List.of("j_where", "j_before", "j_across", "j_neighbours", "j_wroth", "j_back")) {
			String key = q.equals("j_back") && sky.lastOne() == 3 ? "j_sealed" : q;
			ask(player, v, asked, choices, q, () -> line(v, key, LINES));
		}
	}

	/** {@code player} says they were one of those who broke it, with people on it: sorry for it, or not. */
	private static void own(ServerPlayer player, Villager v, Set<String> asked) {
		Stand stand = stand(v);
		List<Menus.Choice> choices = new ArrayList<>();
		for (String how : List.of("had_to", "sorry")) {
			choices.add(Menus.Choice.of(Component.translatable(K + "own." + how), p -> {
				if (v.isAlive()) {
					PlayerStory.tell(v, p, AFTER);
					menu(p, v, line(v, "own." + how + "." + (stand == Stand.SPARE ? "spare" : "other"), REMARKS), with(asked, "own"));
				}
			}));
		}
		Menus.ask(player, v, line(v, "own.heard", REMARKS), choices);
	}

	// ---- unasked --------------------------------------------------------------------------------------------------------

	/** {@code who} has something to say to {@code player}, unasked: of what's coming, or what the player did about it. */
	static boolean hasWord(LivingEntity who, ServerPlayer player) {
		return word(who, player) != null;
	}

	/** Which remark {@code who} has for {@code player} (a key after {@link #K}, without its number), or null. */
	static @Nullable String word(LivingEntity who, ServerPlayer player) {
		Sky sky = over(who);
		if (sky == null) {
			return null;
		}
		Map<String, Long> talks = Recollections.bearingOf(who, player).talks();
		if (sky.falling()) {
			Long said = talks.get("sky/" + sky.near());
			return said != null && today(who) - said <= SAID_BEFORE ? null : "remark." + sky.near() + "." + stand(who).key();
		}
		if (sky.joined()) {
			// (once each, and then they leave you to it)
			return talks.containsKey("sky/joined") ? null : "remark.joined." + stand(who).key();
		}
		if (!sky.after() || sky.how() == LANDED || Identities.hiddenFrom(player, who) || !PowersCompat.skyHand(player.level().getServer(), player.getUUID())) {
			return null;
		}
		long day = Math.floorDiv(who.level().getGameTime() - sky.since(), (long)DAY);
		Long said = talks.get(AFTER);
		return said != null && said >= day ? null : "hand." + verdict(sky.ended(), before(talks, MEANT_BREAK, day), before(talks, MEANT_SPARE, day), stand(who));
	}

	private static boolean before(Map<String, Long> talks, String key, long day) {
		Long at = talks.get(key);
		return at != null && at <= day && day - at <= SAID_BEFORE;
	}

	/** What {@code player}'s hand in it comes to, for someone of this {@code stand} who was told they'd break it, or spare it, or neither. */
	static String verdict(String ended, boolean meantBreak, boolean meantSpare, Stand stand) {
		return switch (ended) {
			case "pushed" -> meantSpare ? "kept" : meantBreak ? "better" : "pushed";
			case "broken" -> meantSpare ? "betrayed" : meantBreak ? "as_said" : stand == Stand.SPARE ? "horror" : "broken";
			default -> "dead";
		};
	}

	/** {@code who} says it, if there's anything to say, and thinks of {@code player} accordingly. False if there wasn't. */
	static boolean speak(ServerLevel level, ServerPlayer player, LivingEntity who) {
		String key = word(who, player);
		if (key == null || !(who instanceof Villager v)) {
			return false;
		}
		Component words = line(v, key, REMARKS);
		if (Mentions.again(player, words)) {
			return false;
		}
		Sky sky = over(who);
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.sayTo(level, v, player, words, Speech.WHITE);
		PlayerStory.tell(v, player, sky != null && sky.falling() ? "sky/" + sky.near() : sky != null && sky.joined() ? "sky/joined" : AFTER);
		int hearts = switch (key) {
			case "hand.kept", "hand.better" -> KEPT;
			case "hand.pushed", "hand.dead", "hand.broken" -> THANKS;
			case "hand.horror" -> HORROR;
			case "hand.betrayed" -> BETRAYED;
			default -> 0;
		};
		if (hearts != 0) {
			McaCompat.hearts(v, player, hearts);
		}
		if (key.equals("hand.betrayed")) {
			Recollections.bear(v, player, b -> new Recollections.Bearing(Math.max(-100, b.trust() + BETRAYED_TRUST), b.respect(), b.warmth(), b.settled(), b.talks(), b.quarrel()));
		}
		Mentions.made(level, v, player, words);
		return true;
	}
}
