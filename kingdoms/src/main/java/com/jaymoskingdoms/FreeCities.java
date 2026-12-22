package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * Andy's walled-city pick c4 (2026-12-22): "a rare free walled city in every land, which any realm at war may try to take".
 * <ul>
 * <li><b>Free</b>: now and then ({@link #CHANCE}) a walled town that would have become a kingdom's capital (an Epic town
 * far from any realm, ringed by its city wall: {@link KingdomEvents}) stays a free city instead, if no other free city
 * stands within {@link #SPACING}: its own ruler, guards, archers, wall and gates as a capital has, but it answers to no
 * crown and plays no part in the realms' rivalries, alliances and wars of its own: it's left out of the kingdoms that
 * stir rivalries, declare wars, send envoys and take sides ({@link Wars#heads}).</li>
 * <li><b>Coveted</b>: once a day, a realm at war with anyone, within {@link Wars#DECLARE_RANGE} of a free city and
 * strong enough ({@link Wars#ARMY_EDGE} its army), may ({@link #WAR_CHANCE}) declare on it too, and its war parties
 * march on it and besiege its wall as any. A player's realm at war may do the same from its ruler's desk.</li>
 * <li><b>Taken</b>: its seat taken, the war ends with it a vassal of the taker (as any seat taken: {@link Wars#terms}),
 * and it's free no more. If it falls into ruin it's a fallen city ({@link FallenCities}).</li>
 * </ul>
 * The free cities' ids in the Overworld attachment {@code free_cities}.
 */
final class FreeCities {
	static final float CHANCE = 0.25F;
	static final double SPACING = 1600.0;
	static final float WAR_CHANCE = 0.15F;
	static final int CHECK_TICKS = 1200;

	static final AttachmentType<List<Integer>> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("free_cities"),
		builder -> builder.persistent(Codec.INT.listOf()));

	private FreeCities() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % CHECK_TICKS == 0) {
				tick(level);
			}
		});
	}

	private static List<Integer> book(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(BOOK, List.of());
	}

	/** {@code faction} is a free city (standing, under no crown). */
	static boolean free(MinecraftServer server, int faction) {
		return book(server).contains(faction);
	}

	/** (from {@link KingdomEvents}) {@code founded} was just made a capital: it may be a free city instead. */
	static void consider(ServerLevel level, @Nullable Faction founded) {
		MinecraftServer server = level.getServer();
		if (founded == null || founded.type() != FactionType.KINGDOM || founded.overlord() >= 0 || !CityWalls.ringed(level, founded)
			|| level.getRandom().nextFloat() >= CHANCE) {
			return;
		}
		for (int id : book(server)) {
			Faction other = Factions.get(server, id);
			if (other != null && !other.fallen() && Raids.horizontal(other.seat(), founded.seat()) < SPACING * SPACING) {
				return;
			}
		}
		List<Integer> book = new ArrayList<>(book(server));
		book.add(founded.id());
		Factions.level(server).setAttached(BOOK, List.copyOf(book));
		JaymosKingdoms.LOGGER.info("{} at {} is a free city", founded.name(), founded.seat());
	}

	private static void tick(ServerLevel level) {
		MinecraftServer server = level.getServer();
		List<Integer> book = book(server);
		if (book.isEmpty()) {
			return;
		}
		List<Integer> still = new ArrayList<>();
		for (int id : book) {
			Faction city = Factions.get(server, id);
			// (taken, a vassal now, or fallen: free no more)
			if (city != null && !city.fallen() && city.overlord() < 0) {
				still.add(id);
			}
		}
		if (still.size() != book.size()) {
			Factions.level(server).setAttached(BOOK, List.copyOf(still));
		}
		long day = Production.day(server);
		long now = level.getGameTime();
		for (int id : still) {
			Faction city = Factions.get(server, id);
			// (once a day per city, at the check nearest its own hour)
			if (city == null || (now / CHECK_TICKS + id) % (Camps.DAY_TICKS / CHECK_TICKS) != 0 || !Wars.warsOf(server, id).isEmpty()) {
				continue;
			}
			covet(server, city, now);
		}
	}

	/** A realm at war near {@code city}, strong enough, may declare on it. */
	private static void covet(MinecraftServer server, Faction city, long now) {
		ServerLevel level = Factions.level(server);
		int theirs = Wars.army(server, city.id());
		Faction best = null;
		double bestD = Wars.DECLARE_RANGE * Wars.DECLARE_RANGE;
		for (Faction realm : Wars.heads(server)) {
			if (Wars.warsOf(server, realm.id()).isEmpty() || WarData.truce(server, realm.id(), city.id(), now)
				|| Wars.army(server, realm.id()) < theirs * Wars.ARMY_EDGE || Crowns.sovereign(server, realm) != null) {
				// (a player's realm chooses its own wars: from its ruler's desk)
				continue;
			}
			double d = Raids.horizontal(realm.seat(), city.seat());
			if (d < bestD) {
				best = realm;
				bestD = d;
			}
		}
		if (best != null && level.getRandom().nextFloat() < WAR_CHANCE && Wars.declare(server, best, city, false) == null) {
			JaymosKingdoms.LOGGER.info("{}, at war, turns on the free city of {}", best.name(), city.name());
		}
	}
}
