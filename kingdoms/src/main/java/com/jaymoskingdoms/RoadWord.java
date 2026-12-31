package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's A-Life picks w1-w2, 2026-12-18) Word from the road. What happens out on the {@link Board} (a fight nobody saw,
 * {@link Meetings}; a band or caravan that never came home; monsters seen near a town; a camp cleared; someone of name dead;
 * a caravan come in with its goods) is word ({@link #WORDS}), and it travels as people do: a town within {@link #REACH}
 * blocks hears it once a traveller could have walked it there ({@link #delay}); an innkeeper or a tavern's keeper hears it
 * in half the time (everyone stops there). Those who were there, survivors found where it happened, know it at once
 * ({@link #SAW}).
 * <ul>
 * <li>Ask anyone who's heard it on the hail wheel ({@link Hails.Act#ASK_NEWS}, "Any news?"): they tell you the newest you
 * haven't heard from them, else the newest.</li>
 * <li>Townsfolk tell each other, in their chat boxes, now and then where a player can hear ({@link #CHATS_EVERY}).</li>
 * <li>Someone pins it up on the town board ({@link TownNotices}, {@code town|word.<id>|<board>|<at>}), as the world's news is.</li>
 * </ul>
 * Kept a few days ({@link #LIFE}) and saved (w3).
 */
public final class RoadWord {
	/** How far word travels (blocks), how long it's kept (ticks), and how many pieces at most. */
	static final double REACH = 900.0;
	static final long LIFE = 24000L * 3;
	static final int MOST = 48;
	/** Word takes this long to start out, and this long a block more to get anywhere (ticks): a walker's pace. */
	static final long SETS_OUT = 1200L, PER_BLOCK = 10L;
	/** A town's name stands for a place within this of its seat (blocks). */
	static final double NEAR_TOWN = 600.0;
	/** Townsfolk tell each other the word this often near a player (ticks), within this of each other (blocks); heard this far. */
	static final int CHATS_EVERY = 1800;
	static final double CHAT_NEAR = 6.0, CHAT_HEARD = 12.0;
	/** The one told answers this long after (ticks). */
	static final int ANSWER_AFTER = 50;
	/** A monster pack out on the board this near a town (blocks) is seen, once a day each. */
	static final double MONSTERS_SEEN = 250.0;
	/** Lines a piece of word has, and answers. */
	static final int LINES = 3, ANSWERS = 6;
	/** Pieces of word a player remembers being told (so they hear something new next). */
	static final int HEARD_MOST = 32;
	/** A chat box's tint for word passed between townsfolk. */
	static final int TINT = 0xD8C9A6;

	/**
	 * A piece of word: what ({@code ambush}, {@code bandits_hunted}, {@code border_clash}, {@code mauled},
	 * {@code beasts_slain}, {@code never_back}, {@code monsters_seen}, {@code camp_cleared}, {@code named_dead},
	 * {@code caravan_in}; of {@link NamedParties}: {@code party_in}, {@code made_name}, {@code made_name_war}, {@code party_wiped}; of the Unlit: {@code unlit_missing}, {@code candles_seen},
	 * {@code grave_robbed}, {@code unlit_master}, {@code unlit_master_fallen}), who (a board kind or a name) and where they're from, the other side and where they're from, the
	 * place it's near (a town's name, or empty: the open road), where and when, and how many fell.
	 */
	record Word(String id, String what, String who, String whoFrom, String other, String otherFrom, String near, BlockPos at, long time,
		int fell) {
		static final Codec<Word> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Word::id),
				Codec.STRING.fieldOf("what").forGetter(Word::what),
				Codec.STRING.optionalFieldOf("who", "").forGetter(Word::who),
				Codec.STRING.optionalFieldOf("who_from", "").forGetter(Word::whoFrom),
				Codec.STRING.optionalFieldOf("other", "").forGetter(Word::other),
				Codec.STRING.optionalFieldOf("other_from", "").forGetter(Word::otherFrom),
				Codec.STRING.optionalFieldOf("near", "").forGetter(Word::near),
				BlockPos.CODEC.fieldOf("at").forGetter(Word::at),
				Codec.LONG.fieldOf("time").forGetter(Word::time),
				Codec.INT.optionalFieldOf("fell", 0).forGetter(Word::fell))
			.apply(i, Word::new));

		/** How it's told: line {@code n} of its kind, with who, the other side, the place and how many fell. */
		Component line(int n) {
			Component place = this.near.isEmpty() ? Component.translatable("word.jaymoskingdoms.near.road") : Component.translatable("word.jaymoskingdoms.near.town",
				this.near);
			return Component.translatable("word.jaymoskingdoms." + this.what + "." + Math.floorMod(n, LINES), RoadWord.who(this.who, this.whoFrom),
				RoadWord.who(this.other, this.otherFrom), place, Integer.toString(this.fell));
		}
	}

	/** On the Overworld: the word, oldest first. Saved. */
	static final AttachmentType<List<Word>> WORDS = AttachmentRegistry.create(JaymosKingdoms.id("road_word"),
		builder -> builder.persistent(Word.CODEC.listOf()));
	/** On one who was there (found where it happened): the word they were in. Saved with them. */
	static final AttachmentType<String> SAW = AttachmentRegistry.create(JaymosKingdoms.id("road_word_saw"),
		builder -> builder.persistent(Codec.STRING));
	/** On a player: the word they've been told, newest last. Saved. */
	static final AttachmentType<List<String>> HEARD = AttachmentRegistry.create(JaymosKingdoms.id("road_word_heard"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** One told something who answers soon: who, what, when. */
	private record Answer(Villager who, Component words, long at) {
	}

	private static final List<Answer> ANSWERING = new ArrayList<>();
	/** Monster bands seen near a town, and the day. */
	private static final Map<String, Long> SEEN = new HashMap<>();

	/** The server running, for reading the word back where no level is to hand (a notice's paper). */
	private static @Nullable MinecraftServer current;

	private RoadWord() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RoadWord::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = server);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ANSWERING.clear();
			SEEN.clear();
			current = null;
		});
	}

	/** The word {@code id}, if it's still about (null with no server running). */
	static @Nullable Word get(String id) {
		return current == null ? null : get(current, id);
	}

	/** (From {@link TownNotices}) a piece of word the town of the board at {@code board} has heard and hasn't up yet, the newest first. */
	static @Nullable Word postable(MinecraftServer server, long board, java.util.Set<String> up) {
		for (Word w : known(server, BlockPos.of(board), false)) {
			String mark = "|word." + w.id() + "|";
			if (up.stream().noneMatch(k -> k.contains(mark))) {
				return w;
			}
		}
		return null;
	}

	// ---- making word ----------------------------------------------------------------------------------------------------

	/** Word of {@code what} at {@code at}; its id. */
	public static String word(ServerLevel level, String what, String who, String whoFrom, String other, String otherFrom, BlockPos at, int fell) {
		ServerLevel overworld = Factions.level(level.getServer());
		long now = overworld.getGameTime();
		String id = Long.toString(now, 36) + Integer.toString(overworld.getRandom().nextInt(1296), 36);
		Faction town = Tales.nearest(level.getServer(), at, null, false);
		String near = town != null && Math.sqrt(town.seat().distSqr(at)) <= NEAR_TOWN ? town.name() : "";
		List<Word> all = new ArrayList<>(overworld.getAttachedOrElse(WORDS, List.of()));
		all.removeIf(w -> now - w.time() > LIFE);
		all.add(new Word(id, what, who, whoFrom, other, otherFrom, near, at.immutable(), now, fell));
		while (all.size() > MOST) {
			all.removeFirst();
		}
		overworld.setAttached(WORDS, List.copyOf(all));
		return id;
	}

	/** (From {@link Meetings}) word of a fight: who won, who lost, where, how many fell. */
	static String fight(ServerLevel level, String what, Board.Unseen winner, Board.Unseen loser, String beast, BlockPos at, int fell) {
		MinecraftServer server = level.getServer();
		String w = kindOf(server, winner, beast), l = kindOf(server, loser, beast);
		return word(level, what, w, from(server, winner.side()), l, from(server, loser.side()), at, fell);
	}

	/** What {@code u} is called in word: its board kind, a band by its own kind, a pack of beasts by theirs, a named party by its name. */
	static String kindOf(MinecraftServer server, Board.Unseen u, String beast) {
		String named = u.by().kind().equals("band") ? NamedParties.wordName(server, u.id()) : null;
		if (named != null) {
			return named;
		}
		String name = Meetings.name(server, u);
		if (name.equals("band:monsters")) {
			return beasts(beast);
		}
		return name.startsWith("band:") ? name.substring(5) : name;
	}

	/** What a pack of {@code beast} (a member kind: wolf, cat, zombie, skeleton) is called in word. */
	static String beasts(String beast) {
		return switch (beast) {
			case "wolf" -> "wolves";
			case "cat" -> "big_cats";
			default -> "dead";
		};
	}

	/** The faction a side ({@code "f:3"}, {@code "camp:7"}) is from, by name; empty for none. */
	static String from(MinecraftServer server, String side) {
		int id = Meetings.home(side);
		Faction f = id >= 0 ? Factions.get(server, id) : null;
		return f == null ? "" : f.name();
	}

	/** Who, as told: {@code word.jaymoskingdoms.who.<kind>} (and {@code .of} with where they're from); a name as it is. */
	static Component who(String kind, String from) {
		if (kind.isEmpty()) {
			return Component.empty();
		}
		if (kind.startsWith("@")) {
			return Component.literal(kind.substring(1));
		}
		return from.isEmpty() ? Component.translatable("word.jaymoskingdoms.who." + kind) : Component.translatable("word.jaymoskingdoms.who." + kind + ".of", from);
	}

	/** (From {@link Bands}, {@link Caravans}) one of {@code kind} from {@code home} never came back: word starts at home. */
	static void neverBack(ServerLevel level, String kind, int home, BlockPos homePos) {
		Faction f = home >= 0 ? Factions.get(level.getServer(), home) : null;
		if (f != null && !f.fallen()) {
			word(level, "never_back", kind, f.name(), "", "", homePos, 0);
		}
	}

	/** (From {@link Camps}) camp {@code camp} cleared. */
	static void campCleared(ServerLevel level, Faction camp, BlockPos at) {
		word(level, "camp_cleared", "@" + camp.name(), "", "", "", at, 0);
	}

	/** (From {@link Meetings}) {@code name}, someone of name, dead on the road at {@code at}. */
	static void namedDead(ServerLevel level, String name, String killers, BlockPos at) {
		word(level, "named_dead", "@" + name, "", killers, "", at, 1);
	}

	/** (From {@link Caravans}) a caravan from {@code home} come in to {@code town} with {@code load}: what there's plenty of, cheap. */
	static void caravanIn(ServerLevel level, Faction home, Faction town, BlockPos at, List<java.util.Map<String, Integer>> carts) {
		Map<String, Integer> all = new HashMap<>();
		for (Map<String, Integer> cart : carts) {
			cart.forEach((k, v) -> all.merge(k, v, Integer::sum));
		}
		String most = all.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
		net.minecraft.world.item.Item item = most.isEmpty() ? null : Caravans.item(most);
		if (item == null) {
			return;
		}
		word(level, "caravan_in", "caravan", home.name(), "@" + new ItemStack(item).getHoverName().getString(), town.name(), at, 0);
	}

	// ---- who knows it ------------------------------------------------------------------------------------------------------

	/** How long word takes to travel {@code blocks} (ticks). */
	static long delay(double blocks) {
		return SETS_OUT + Math.round(blocks * PER_BLOCK);
	}

	/** The word heard at {@code where} by now, newest first ({@code inn}: by one everyone stops with, in half the time). */
	static List<Word> known(MinecraftServer server, BlockPos where, boolean inn) {
		long now = Factions.level(server).getGameTime();
		List<Word> out = new ArrayList<>();
		for (Word w : Factions.level(server).getAttachedOrElse(WORDS, List.of())) {
			double d = Math.sqrt(w.at().distSqr(where));
			if (now - w.time() <= LIFE && d <= REACH && now - w.time() >= delay(d) / (inn ? 2 : 1)) {
				out.add(w);
			}
		}
		out.sort(Comparator.comparingLong(Word::time).reversed());
		return out;
	}

	static @Nullable Word get(MinecraftServer server, String id) {
		for (Word w : Factions.level(server).getAttachedOrElse(WORDS, List.of())) {
			if (w.id().equals(id)) {
				return w;
			}
		}
		return null;
	}

	/** Whether {@code e} keeps an inn or a tavern: everyone stops with them. */
	static boolean innkeeper(Entity e) {
		return e.entityTags().contains(WaysideInns.TAG) || e.entityTags().contains(TavernStaff.BARKEEP);
	}

	/** What {@code teller} has to tell, newest first: what they saw themselves, then what's reached them. */
	static List<Word> tellable(ServerLevel level, LivingEntity teller) {
		List<Word> out = new ArrayList<>();
		String saw = teller.getAttached(SAW);
		Word own = saw == null ? null : get(level.getServer(), saw);
		if (own != null) {
			out.add(own);
		}
		for (Word w : known(level.getServer(), teller.blockPosition(), innkeeper(teller))) {
			if (own == null || !w.id().equals(own.id())) {
				out.add(w);
			}
		}
		return out;
	}

	// ---- telling (w1) ----------------------------------------------------------------------------------------------------

	/** (From {@link Hails}) "Any news?" offered to anyone grown who has word to tell. */
	static long offered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || v.isBaby() || !(player.level() instanceof ServerLevel level) || Captives.bound(v)) {
			return 0L;
		}
		return tellable(level, v).isEmpty() ? 0L : Hails.Act.ASK_NEWS.hiBit();
	}

	/** {@code player} asks {@code who} for news: the newest they haven't told this player, else the newest. */
	static void tell(ServerLevel level, ServerPlayer player, LivingEntity who) {
		List<Word> words = tellable(level, who);
		if (words.isEmpty()) {
			Speech.tell(level, who, player, Component.translatable("word.jaymoskingdoms.none." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			return;
		}
		List<String> heard = new ArrayList<>(player.getAttachedOrElse(HEARD, List.of()));
		Word w = words.getFirst();
		for (Word each : words) {
			if (!heard.contains(each.id())) {
				w = each;
				break;
			}
		}
		boolean own = w.id().equals(who.getAttached(SAW));
		Component line = w.line(level.getRandom().nextInt(LINES));
		Speech.tell(level, who, player, own ? Component.translatable("word.jaymoskingdoms.saw", line) : line, Speech.WHITE);
		heard.remove(w.id());
		heard.add(w.id());
		while (heard.size() > HEARD_MOST) {
			heard.removeFirst();
		}
		player.setAttached(HEARD, List.copyOf(heard));
	}

	// ---- the tick: townsfolk passing it on, monsters seen ------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!ANSWERING.isEmpty() && now % 10 == 0) {
			for (java.util.Iterator<Answer> it = ANSWERING.iterator(); it.hasNext();) {
				Answer a = it.next();
				if (now < a.at()) {
					continue;
				}
				it.remove();
				if (a.who().isAlive() && !a.who().isRemoved() && !Conversations.hushed(a.who())) {
					Speech.chat(level, a.who(), a.words(), TINT, CHAT_HEARD);
				}
			}
		}
		if (now % CHATS_EVERY == 31) {
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator()) {
					chatNear(level, p, now);
				}
			}
		}
		if (now % 1200 == 47) {
			monstersSeen(level, now);
		}
	}

	/** Two townsfolk near {@code player} pass on a piece of word the town has heard. */
	private static void chatNear(ServerLevel level, ServerPlayer player, long now) {
		RandomSource random = level.getRandom();
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CHAT_HEARD * 2),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !Captives.bound(v) && !Conversations.hushed(v) && !McaCompat.busy(v));
		if (near.size() < 2) {
			return;
		}
		Villager teller = near.get(random.nextInt(near.size()));
		Villager told = null;
		for (Villager v : near) {
			if (v != teller && v.distanceTo(teller) <= CHAT_NEAR && (told == null || v.distanceTo(teller) < told.distanceTo(teller))) {
				told = v;
			}
		}
		List<Word> words = told == null ? List.of() : tellable(level, teller);
		if (words.isEmpty()) {
			return;
		}
		Word w = words.get(random.nextInt(Math.min(3, words.size())));
		teller.getLookControl().setLookAt(told);
		told.getLookControl().setLookAt(teller);
		Speech.chat(level, teller, w.line(random.nextInt(LINES)), TINT, CHAT_HEARD);
		level.playSound(null, teller.getX(), teller.getY(), teller.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.6F, 1.0F);
		ANSWERING.add(new Answer(told, Component.translatable("word.jaymoskingdoms.answer." + answer(w) + "." + random.nextInt(ANSWERS / 2)),
			now + ANSWER_AFTER));
	}

	/** Whether word is good news or bad to a town's folk. */
	private static String answer(Word w) {
		return switch (w.what()) {
			case "bandits_hunted", "beasts_slain", "camp_cleared", "caravan_in", "made_name", "made_name_war", "party_in", "unlit_master_fallen" -> "good";
			default -> "bad";
		};
	}

	/** (w2) Monster packs out on the board near a town are seen: word, once a day each. */
	private static void monstersSeen(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		long day = now / 24000L;
		SEEN.values().removeIf(d -> d < day);
		for (Bands.Band b : Bands.bands(server).values()) {
			if (b.kindOf() != Bands.BandKind.MONSTERS || SEEN.containsKey(b.id()) || !b.out()) {
				continue;
			}
			Faction town = Tales.nearest(server, b.at(), null, false);
			if (town != null && Math.sqrt(town.seat().distSqr(b.at())) <= MONSTERS_SEEN) {
				SEEN.put(b.id(), day);
				word(level, "monsters_seen", beasts(b.members().isEmpty() ? "" : b.members().getFirst().kind()), "", "", "", b.at(), b.members().size());
			}
		}
	}
}
