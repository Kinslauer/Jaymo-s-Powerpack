package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * Rumour chains (Andy's pick B5, after Crimson Desert's rumour quests; his answer: two or three people, each in another
 * tavern or town, then a place, with no marker, and the journal's Secrets page keeping what each told you). Now and then
 * a rumour ({@link Rumours#tell}, a drunk's whisper in {@link Carousing}) is only half a story: the teller heard it from
 * someone of a trade in another town ("the fisher in Dunmore saw it"). Find them there and ask with the hail wheel's
 * {@link Hails.Act#ASK_HEARD} (anyone in that town will point you to them, or, if nobody of that trade lives there now,
 * tells you what they heard themselves). The last one tells where: a hoard, an old ruin, a tale's trouble
 * ({@link Tales#rumourHeard}) or a hard sort looking for work at the tavern ({@link Drifters#arrive}), a companion to
 * hire. Nothing marks the way; each step is written on the Secrets page ({@link Crumbs#SECRETS}).
 */
final class RumourChains {
	/** How often a rumour is half a story; how many a player follows at once; how long one keeps (days). */
	static final float CHAIN_CHANCE = 0.3F;
	static final int MOST_OPEN = 3;
	static final long KEEP_DAYS = 20L;
	/** How far off the next town may be (blocks, from the one telling it), and how many of the nearest are picked from. */
	static final double TOWN_LEAST = 200.0, TOWN_MOST = 1600.0;
	static final int TOWN_PICK = 4;
	/** In a town: within this of its seat (blocks). */
	static final double IN_TOWN = 128.0;
	/** How far out the place at the end is looked for (rings of the structure's spacing). */
	static final int RUIN_RINGS = 3;
	/** The end's odds (of 100, after a tale's trouble is tried): a drifter for hire, an old ruin, else a hoard. */
	static final int DRIFTER_ODDS = 25, RUIN_ODDS = 35;
	/** Lines for each step ({@code rumour.jaymoskingdoms.chain.<step>.<n>}). */
	static final int LINES = 3;
	/** The trades a chain names (a villager's profession), each said as {@code rumour.jaymoskingdoms.chain.job.<trade>}. */
	static final List<String> TRADES = List.of("farmer", "fisherman", "shepherd", "butcher", "leatherworker", "mason", "cartographer",
		"librarian", "cleric", "toolsmith", "fletcher", "nitwit");
	static final TagKey<Structure> OLD_RUINS = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("old_ruins"));

	/** One who knows more: someone of {@code trade} in town {@code town}; {@code who} once someone's been pointed to. */
	record Link(int town, String townName, String trade, String who, String whoName) {
		static final Codec<Link> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("town").forGetter(Link::town),
			Codec.STRING.fieldOf("townName").forGetter(Link::townName),
			Codec.STRING.fieldOf("trade").forGetter(Link::trade),
			Codec.STRING.optionalFieldOf("who", "").forGetter(Link::who),
			Codec.STRING.optionalFieldOf("whoName", "").forGetter(Link::whoName)).apply(i, Link::new));

		Link pointed(Villager v) {
			return new Link(this.town, this.townName, this.trade, v.getStringUUID(), v.getName().getString());
		}
	}

	/** A chain: its id, the day it began, the links still to find (the first is next), and what it's about (a line number). */
	record Chain(String id, long day, List<Link> links, int about) {
		static final Codec<Chain> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Chain::id),
			Codec.LONG.fieldOf("day").forGetter(Chain::day),
			Link.CODEC.listOf().fieldOf("links").forGetter(Chain::links),
			Codec.INT.fieldOf("about").forGetter(Chain::about)).apply(i, Chain::new));
	}

	/** On a player: the chains they're following. Saved, and kept through death. */
	static final AttachmentType<List<Chain>> CHAINS = AttachmentRegistry.create(JaymosKingdoms.id("rumour_chains"),
		builder -> builder.persistent(Chain.CODEC.listOf()).copyOnDeath());

	private RumourChains() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("rumour chains: {}", CHAINS);
	}

	private static long day(ServerLevel level) {
		return level.getGameTime() / 24000L;
	}

	private static List<Chain> chains(ServerPlayer player) {
		List<Chain> all = new ArrayList<>(player.getAttachedOrElse(CHAINS, List.of()));
		long today = day((ServerLevel)player.level());
		if (all.removeIf(c -> today - c.day() > KEEP_DAYS || c.links().isEmpty())) {
			player.setAttached(CHAINS, List.copyOf(all));
		}
		return all;
	}

	// ---- begun ---------------------------------------------------------------------------------------------------------

	/**
	 * Now and then, what {@code teller} has to tell {@code player} is only half of it: the start of a chain, and what they
	 * say of it (null: an ordinary rumour this time). Written on the Secrets page.
	 */
	static @Nullable Component begin(ServerLevel level, Entity teller, ServerPlayer player) {
		RandomSource random = level.getRandom();
		if (level != Factions.level(level.getServer()) || random.nextFloat() >= CHAIN_CHANCE || chains(player).size() >= MOST_OPEN) {
			return null;
		}
		Faction here = Scraps.nearestTown(level.getServer(), teller.blockPosition());
		int links = 1 + random.nextInt(2);
		List<Link> chain = new ArrayList<>();
		BlockPos from = teller.blockPosition();
		List<Integer> used = new ArrayList<>();
		if (here != null) {
			used.add(here.id());
		}
		for (int i = 0; i < links; i++) {
			Faction next = town(level.getServer(), from, used, random);
			if (next == null) {
				break;
			}
			used.add(next.id());
			chain.add(new Link(next.id(), next.name(), TRADES.get(random.nextInt(TRADES.size())), "", ""));
			from = next.seat();
		}
		if (chain.isEmpty()) {
			return null;
		}
		Chain c = new Chain(UUID.randomUUID().toString(), day(level), List.copyOf(chain), random.nextInt(LINES));
		List<Chain> all = chains(player);
		all.add(c);
		player.setAttached(CHAINS, List.copyOf(all));
		Link first = chain.getFirst();
		Component said = Component.translatable("rumour.jaymoskingdoms.chain.start." + c.about(), trade(first.trade()), first.townName());
		write(player, c, here == null ? Component.translatable("rumour.jaymoskingdoms.chain.title.road") : Component.translatable(
			"rumour.jaymoskingdoms.chain.title", here.name()), said, null);
		return said;
	}

	/** Another town {@link #TOWN_LEAST} to {@link #TOWN_MOST} from {@code from}, not one of {@code used}: one of the nearest few. */
	private static @Nullable Faction town(MinecraftServer server, BlockPos from, List<Integer> used, RandomSource random) {
		List<Faction> near = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			double d = Math.sqrt(f.seat().distSqr(from));
			if (!f.fallen() && f.type() != FactionType.BARBARIAN && !used.contains(f.id()) && d >= TOWN_LEAST && d <= TOWN_MOST) {
				near.add(f);
			}
		}
		if (near.isEmpty()) {
			return null;
		}
		near.sort(Comparator.comparingDouble(f -> f.seat().distSqr(from)));
		return near.get(random.nextInt(Math.min(TOWN_PICK, near.size())));
	}

	static Component trade(String trade) {
		return Component.translatable("rumour.jaymoskingdoms.chain.job." + trade);
	}

	private static String tradeOf(Villager v) {
		var key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value());
		return key == null ? "" : key.getPath();
	}

	/** {@code line} goes on the chain's own note in the Secrets page, under {@code title} (the first step's). */
	private static void write(ServerPlayer player, Chain c, Component title, Component line, @Nullable BlockPos pos) {
		Crumbs.note(player, Crumbs.SECRETS, "chain:" + c.id(), title, line, pos);
	}

	// ---- asked -----------------------------------------------------------------------------------------------------------

	/** The chain whose next link is in the town {@code mob} stands in, or null. */
	private static @Nullable Chain at(ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || v.isBaby() || !McaCompat.isMca(v)) {
			return null;
		}
		MinecraftServer server = player.level().getServer();
		for (Chain c : chains(player)) {
			Faction f = Factions.get(server, c.links().getFirst().town());
			if (f != null && f.seat().closerThan(v.blockPosition(), IN_TOWN)) {
				return c;
			}
		}
		return null;
	}

	/** Whether {@code player} can ask {@code mob} what they heard ({@link Hails.Act#ASK_HEARD}). */
	static boolean offered(ServerPlayer player, Mob mob) {
		return at(player, mob) != null;
	}

	/** {@code player} asks {@code mob} about the chain that led here. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		Chain c = at(player, mob);
		if (c == null || !(mob instanceof Villager v)) {
			return;
		}
		RandomSource random = level.getRandom();
		Link link = c.links().getFirst();
		boolean theOne = v.getStringUUID().equals(link.who()) || link.who().isEmpty() && tradeOf(v).equals(link.trade());
		if (!theOne) {
			// someone else in town: they point to the one, if one of that trade is about; else they heard it too
			Villager one = one(level, v, link);
			if (one != null) {
				Link pointed = link.pointed(one);
				List<Link> rest = new ArrayList<>(c.links());
				rest.set(0, pointed);
				replace(player, c, new Chain(c.id(), c.day(), List.copyOf(rest), c.about()));
				Component said = Component.translatable("rumour.jaymoskingdoms.chain.point." + random.nextInt(LINES), one.getName().getString(), trade(link.trade()));
				Speech.tell(level, v, player, said, Speech.WHITE);
				write(player, c, Component.empty(), Component.translatable("journal.jaymoskingdoms.chain.pointed", one.getName().getString(), trade(link.trade()),
					link.townName()), null);
				return;
			}
		}
		// the one who knows more (or whoever heard it in their stead)
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.7F, 0.9F);
		List<Link> rest = new ArrayList<>(c.links());
		rest.removeFirst();
		if (!rest.isEmpty()) {
			Link next = rest.getFirst();
			replace(player, c, new Chain(c.id(), c.day(), List.copyOf(rest), c.about()));
			Component said = Component.translatable("rumour.jaymoskingdoms.chain.next." + random.nextInt(LINES), trade(next.trade()), next.townName());
			Speech.tell(level, v, player, said, Speech.GOLD);
			write(player, c, Component.empty(), Component.translatable("journal.jaymoskingdoms.chain.heard", v.getName().getString(), link.townName(), said), null);
			return;
		}
		replace(player, c, null);
		end(level, player, v, c, link);
	}

	/** Someone of {@code link}'s trade about {@code asked}'s town (or the one already pointed to); null if none is. */
	private static @Nullable Villager one(ServerLevel level, Villager asked, Link link) {
		Faction f = Factions.get(level.getServer(), link.town());
		if (f == null) {
			return null;
		}
		if (!link.who().isEmpty() && level.getEntity(UUID.fromString(link.who())) instanceof Villager v && v.isAlive()) {
			return v;
		}
		Villager best = null;
		double bestSq = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, asked.getBoundingBox().inflate(IN_TOWN),
			v -> v != asked && v.isAlive() && !v.isBaby() && McaCompat.isMca(v) && tradeOf(v).equals(link.trade()) && f.seat().closerThan(v.blockPosition(), IN_TOWN))) {
			double d = v.distanceToSqr(asked);
			if (d < bestSq) {
				bestSq = d;
				best = v;
			}
		}
		return best;
	}

	private static void replace(ServerPlayer player, Chain was, @Nullable Chain now) {
		List<Chain> all = new ArrayList<>(chains(player));
		all.removeIf(c -> c.id().equals(was.id()));
		if (now != null) {
			all.add(now);
		}
		player.setAttached(CHAINS, List.copyOf(all));
	}

	/** The last one tells where it all leads: a tale's trouble, a hand for hire here, an old ruin or a hoard. */
	private static void end(ServerLevel level, ServerPlayer player, Villager v, Chain c, Link link) {
		RandomSource random = level.getRandom();
		Component tale = Tales.rumourHeard(level, v, player);
		if (tale != null) {
			Speech.tell(level, v, player, tale, Speech.GOLD);
			write(player, c, Component.empty(), Component.translatable("journal.jaymoskingdoms.chain.end", v.getName().getString(), link.townName(), tale), null);
			return;
		}
		int roll = random.nextInt(100);
		Faction f = Factions.get(level.getServer(), link.town());
		if (roll < DRIFTER_ODDS && f != null) {
			Villager hand = Drifters.arrive(level, f, level.getGameTime());
			if (hand != null) {
				Component said = Component.translatable("rumour.jaymoskingdoms.chain.end.drifter." + random.nextInt(LINES));
				Speech.tell(level, v, player, said, Speech.GOLD);
				write(player, c, Component.empty(), Component.translatable("journal.jaymoskingdoms.chain.end", v.getName().getString(), link.townName(), said), null);
				return;
			}
		}
		BlockPos at = roll < DRIFTER_ODDS + RUIN_ODDS ? Scout.nearest(level, OLD_RUINS, v.blockPosition(), RUIN_RINGS) : null;
		String kind = "ruin";
		if (at == null) {
			at = Rumours.place(level, v.blockPosition());
			kind = "hoard";
		}
		Component said;
		if (at == null) {
			said = Component.translatable("rumour.jaymoskingdoms.chain.end.nothing");
		} else {
			said = Component.translatable("rumour.jaymoskingdoms.chain.end." + kind + "." + random.nextInt(LINES), Rumours.words(v.position(), at));
		}
		Speech.tell(level, v, player, said, Speech.GOLD);
		write(player, c, Component.empty(), Component.translatable("journal.jaymoskingdoms.chain.end", v.getName().getString(), link.townName(), said), at);
	}
}
