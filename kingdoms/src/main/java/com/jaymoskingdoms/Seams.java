package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * A prospector's find becomes a town's mine (Andy's Homesteads pick p3, 2026-12-10). On a market trip
 * ({@link SteadingTrips}) a farmstead prospector sells word of a good seam they've seen ({@link Prospectors.Sighting}: at
 * least {@link #GOOD} blocks of ore showing together, within {@link #REACH} of the town's seat) to the town, which pays from
 * its treasury. The town keeps the word ({@link #WORD}); once its own mine isn't being dug (none yet, or the old one done)
 * and the seam's ground is loaded, its builders begin a mine there ({@link Mines#siteNear}, {@link Mines#begin}), which
 * is the town's mine from then on: its miners work it. A town whose mine is already near the seam doesn't buy word of it.
 */
final class Seams {
	/** A good seam: this many blocks of ore showing together. */
	static final int GOOD = 4;
	/** A seam this far from a town's seat at most for it to buy word of it; a town's mine within this of the seam already has it. */
	static final double REACH = 128.0, NEAR_MINE = 32.0;
	/** What word of a seam fetches (thousandths of an emerald). */
	static final long PRICE = 2000L;
	/** Word kept this many days, waiting for the town's builders, before it's forgotten. */
	static final long KEEP_DAYS = 12L;
	static final int EVERY = 400;

	/** Word of a seam a town bought: where, and the day it was bought. */
	record Word(BlockPos seam, long day) {
		static final Codec<Word> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("seam").forGetter(Word::seam),
			Codec.LONG.fieldOf("day").forGetter(Word::day)).apply(i, Word::new));
	}

	/** On the Overworld: the word of a seam each town is holding, by faction id. Saved. */
	static final AttachmentType<Map<String, Word>> WORD = AttachmentRegistry.create(JaymosKingdoms.id("seam_word"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Word.CODEC)));

	private Seams() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Seams::tick);
	}

	/** A town whose builders dig mines, with its seat near {@code town}; null if there's none. */
	private static @Nullable Faction town(ServerLevel level, BlockPos town) {
		for (Faction f : Factions.all(level.getServer())) {
			if (!f.fallen() && f.id() > 0 && f.type() != FactionType.BARBARIAN && !Blueprint.catalogue(f.type()).isEmpty()
				&& f.seat().distSqr(town) <= Routines.WATCHED * Routines.WATCHED) {
				return f;
			}
		}
		return null;
	}

	/** {@code faction} holds word of a seam it means to mine (so it doesn't site a mine of its own meanwhile). */
	static boolean waiting(MinecraftServer server, int faction) {
		return words(server).containsKey(Integer.toString(faction));
	}

	private static Map<String, Word> words(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(WORD, Map.of());
	}

	private static void put(MinecraftServer server, int faction, @Nullable Word word) {
		Map<String, Word> all = new HashMap<>(words(server));
		if (word == null) {
			all.remove(Integer.toString(faction));
		} else {
			all.put(Integer.toString(faction), word);
		}
		Factions.level(server).setAttached(WORD, Map.copyOf(all));
	}

	/**
	 * (SteadingTrips' market) {@code prospector}, at the town at {@code at}, sells word of their best unsold good seam near
	 * it, if the town hasn't word of one already and its mine isn't near it. What they're paid (thousandths), or 0.
	 */
	static long sell(ServerLevel level, Villager prospector, BlockPos at) {
		Faction f = town(level, at);
		if (f == null || words(level.getServer()).containsKey(Integer.toString(f.id()))) {
			return 0L;
		}
		Mines.Mine mine = Mines.of(level.getServer(), f.id());
		Prospectors.Sighting best = null;
		for (Prospectors.Sighting s : Prospectors.sightings(level.getServer(), prospector.getUUID())) {
			if (s.sold() || s.size() < GOOD || s.pos().distSqr(f.seat()) > REACH * REACH
				|| mine != null && mine.entrance().distSqr(s.pos()) <= NEAR_MINE * NEAR_MINE) {
				continue;
			}
			if (best == null || s.size() > best.size()) {
				best = s;
			}
		}
		if (best == null) {
			return 0L;
		}
		Prospectors.sold(level.getServer(), prospector.getUUID(), best);
		put(level.getServer(), f.id(), new Word(best.pos(), Festivals.day(level)));
		long whole = PRICE / com.jaymoskingdoms.money.Money.UNIT;
		if (whole > 0 && f.treasury() >= whole) {
			Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() - whole));
		}
		return PRICE;
	}

	/** Every so often: a town holding word of a seam, its own mine not being dug, begins one there once the ground is loaded. */
	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % EVERY != 0) {
			return;
		}
		long day = Festivals.day(level);
		for (Map.Entry<String, Word> e : Map.copyOf(words(server)).entrySet()) {
			int id = Integer.parseInt(e.getKey());
			Word w = e.getValue();
			Faction f = Factions.get(server, id);
			if (f == null || f.fallen() || day - w.day() > KEEP_DAYS) {
				put(server, id, null);
				continue;
			}
			if (Mines.digging(server, f) || !level.isPositionEntityTicking(w.seam()) || Builders.crew(level, f).isEmpty()) {
				continue;
			}
			Mines.Mine mine = Mines.siteNear(level, w.seam());
			if (mine == null) {
				continue;
			}
			Mines.begin(server, f, mine);
			put(server, id, null);
		}
	}
}
