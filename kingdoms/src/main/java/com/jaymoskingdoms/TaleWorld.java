package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * What a tale does to the places it's about. A step or an ending may have {@code "effects": ["towns_friends"]}: done once, as
 * the step opens or the tale ends, whoever is there to see it. First written for What Came Over The Hill (Andy's comic
 * story picks, 2026-12-28), where two towns stand or fall out by what one person says.
 * <ul>
 * <li>{@code goblins_burned}, {@code goblins_left}: the tale's goblin village (its {@code goblins} place) is burned, or its
 * people have gone: either way it stands empty and rots, as a cleared camp does ({@link Camps#clearCamp}).</li>
 * <li>{@code towns_friends}, {@code towns_rivals}: the tale's town and its {@code other_town} are allied, or fall out. Never
 * a player's own realm, a lord and their vassal, or two at war: those answer to their own rules.</li>
 * <li>{@code well_kept}, {@code well_full}: what's left at the Marlows' well ({@link Steading#ends}).</li>
 * </ul>
 */
final class TaleWorld {
	private static final String LEFT = "message.jaymoskingdoms.goblin_village.left", BURNED = "message.jaymoskingdoms.goblin_village.burned";

	private TaleWorld() {
	}

	/** What {@code from} (a step or an ending of {@code run}'s tale) does to the world. */
	static void run(ServerLevel level, Tales.Run run, JsonObject from) {
		if (!run.taken) {
			// (only offered yet)
			return;
		}
		for (String what : Tale.strings(from.get("effects"))) {
			switch (what) {
				case "goblins_burned" -> empty(level, run, BURNED);
				case "goblins_left" -> empty(level, run, LEFT);
				case "towns_friends" -> towns(level.getServer(), run, Relation.ALLIED);
				case "towns_rivals" -> towns(level.getServer(), run, Relation.RIVAL);
				case "well_kept", "well_full" -> Steading.ends(level, run, what);
				default -> JaymosKingdoms.LOGGER.warn("Tale {}: nothing is called {}", run.tale, what);
			}
		}
	}

	/** Whether there's a {@code goblins} or an {@code other_town} near enough to {@code player} to be in a tale begun here. */
	static @Nullable Boolean near(ServerPlayer player, String what) {
		MinecraftServer server = player.level().getServer();
		BlockPos at = player.blockPosition();
		return switch (what) {
			case "goblins" -> goblins(server, at) != null;
			case "other_town" -> Tales.nearest(server, at, Banners.owner(server, ChunkPos.containing(at)), false) != null;
			default -> null;
		};
	}

	/** The goblin village nearest {@code from}, within a tale's reach; none that a player leads. */
	static @Nullable Faction goblins(MinecraftServer server, BlockPos from) {
		Faction best = null;
		double bestD = 2000.0 * 2000.0;
		int band = Stacked.band(server, from.getY());
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() != FactionType.BARBARIAN || playerLed(f) || !GoblinVillages.is(server, f.id())
				|| Stacked.band(server, f.seat().getY()) != band) {
				continue;
			}
			double d = f.seat().distSqr(from);
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		return best;
	}

	private static boolean playerLed(Faction f) {
		return f.leader().isPresent() && f.members().containsKey(f.leader().get());
	}

	/** {@code run}'s goblin village stands empty. The one the tale found, and no other that has risen or is nearer since. */
	private static void empty(ServerLevel level, Tales.Run run, String word) {
		MinecraftServer server = level.getServer();
		Faction village = seatedAt(server, run, "goblins");
		if (village != null && village.type() == FactionType.BARBARIAN && !playerLed(village)) {
			Camps.clearCamp(Factions.level(server), null, village.id(), null, word);
		}
	}

	private static void towns(MinecraftServer server, Tales.Run run, Relation to) {
		Faction one = run.faction < 0 ? null : Factions.get(server, run.faction), other = seatedAt(server, run, "other_town");
		if (one == null || other == null || one.id() == other.id() || one.fallen() || other.type() == FactionType.BARBARIAN || playerLed(one) || playerLed(other)
			|| one.overlord() == other.id() || other.overlord() == one.id() || Relations.atWar(one, other)) {
			return;
		}
		Relations.set(server, one.id(), other.id(), to);
	}

	/** The settlement whose seat is the tale's place of that kind ({@code at}), or null if there's none, or it's gone. */
	private static @Nullable Faction seatedAt(MinecraftServer server, Tales.Run run, String at) {
		Tale tale = Tale.get(run.tale);
		if (tale == null) {
			return null;
		}
		for (String key : tale.places()) {
			JsonObject p = tale.place(key);
			if (p != null && Tale.string(p, "at", "").equals(at)) {
				BlockPos seat = Tales.place(Factions.level(server), run, tale, key);
				for (Faction f : Factions.all(server)) {
					if (!f.fallen() && f.seat().equals(seat)) {
						return f;
					}
				}
			}
		}
		return null;
	}
}
