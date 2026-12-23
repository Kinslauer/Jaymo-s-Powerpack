package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Offshore;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * Andy's island picks (2026-12-23: "I dont want to keep seeing these island kingdoms"): what becomes of a settlement
 * found on a small island ({@link #small}: the sea all round it, and under {@link #LEAST} blocks across).
 * <ul>
 * <li><b>No kingdom</b> is founded there: an Epic town at a player's feet ({@link KingdomEvents}), one woken in the
 * background ({@link TownWakes}), one looked for or raised for a story ({@link EpicTowns}, {@link StoryGround}), a castle
 * compound ({@link SeatCompounds}), a high citadel or crown castle ({@link HighCitadels}) and a walled capital that rises
 * near a player ({@link VillageStyles}). A bigger island is land like any other. A crown a player claims themselves, a
 * drawn card and an operator's command are left alone, and so is every kingdom that stands already.</li>
 * <li><b>A village there is free</b>: it sides with no kingdom ({@link Villages#ally}) and lives by the sea as a raft town
 * does ({@link TidalTowns}): a mooring off its shore where realms' merchantmen and traders call ({@link Navies},
 * {@link ShipRounds}), its own fishing smack ({@link Fishers}), its goods sent out by skiff ({@link TradeRoutes}).</li>
 * <li><b>A castle there is a fief</b> of the nearest mainland kingdom with room for one, as far off as a merchantman
 * sails ({@link #lord}), its tribute sent over by skiff ({@link Caravans}).</li>
 * </ul>
 * The ids of those settlements are in the Overworld attachment {@code isle_settlements}.
 */
final class Isles {
	/** An island may hold a kingdom from this far across (blocks, its longer way). */
	static final int LEAST = 500;
	/** A castle on an island swears to a kingdom this near at most (blocks): as far as a merchantman sails. */
	static final double LORD_REACH = Navies.MERCHANT_RANGE;
	/** How far round a village's bell its mooring is looked for (blocks): over a small island's half and its shallows. */
	static final int MOORING_REACH = 320;
	/** A town's bell or start may stand on a pier or over a pond: dry ground this near it is its island's (blocks, a step at a time). */
	static final int DRY_REACH = 64, DRY_STEP = 32;

	static final AttachmentType<List<Integer>> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("isle_settlements"),
		builder -> builder.persistent(Codec.INT.listOf()));

	/** Chunks looked at (packed) → on a small island: the ground's shape never changes, and it costs up to a few hundred height reads. */
	private static final Map<Long, Boolean> SMALL = new HashMap<>();

	private Isles() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SMALL.clear());
	}

	/** {@code pos} is on a small island of the Overworld's (never a sky island: those are another band of a stacked world). */
	static boolean small(ServerLevel level, BlockPos pos) {
		return EpicTowns.surface(level, pos) && small(level, pos.getX(), pos.getZ());
	}

	/** The Overworld's ground at (x, z) is a small island. Read from the ground's shape, so nothing is loaded. */
	static boolean small(ServerLevel level, int x, int z) {
		return SMALL.computeIfAbsent(ChunkPos.pack(x >> 4, z >> 4), k -> {
			Stacked.Ground ground = Stacked.overworldGround(level);
			Offshore.Dry dry = Offshore.dry(ground.generator(), ground.heights(), ground.randomState());
			for (int r = 0; r <= DRY_REACH; r += DRY_STEP) {
				for (int dx = -r; dx <= r; dx += DRY_STEP) {
					for (int dz = -r; dz <= r; dz += DRY_STEP) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) == r && dry.at(x + dx, z + dz)) {
							return Offshore.island(dry, x + dx, z + dz) && Offshore.narrow(dry, x + dx, z + dz, LEAST);
						}
					}
				}
			}
			return false;
		});
	}

	private static List<Integer> book(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(BOOK, List.of());
	}

	/** {@code f} was founded on a small island (as anything but a kingdom), and lives by the sea. */
	static boolean seaborne(MinecraftServer server, @Nullable Faction f) {
		return f != null && !f.fallen() && (book(server).contains(f.id()) || TidalTowns.is(server, f));
	}

	/** {@code f} is no realm but a port of call: a raft town ({@link TidalTowns}) or a small island's free village. */
	static boolean port(MinecraftServer server, @Nullable Faction f) {
		return f != null && !f.type().isRealm() && seaborne(server, f);
	}

	/** {@code f}'s mooring ({@link TidalTowns#moor}), looked for as far off as its island needs. */
	static Navies.@Nullable Harbour moor(ServerLevel level, Faction f) {
		return TidalTowns.moor(level, f, TidalTowns.is(level.getServer(), f) ? TidalTowns.MOORING_REACH : MOORING_REACH);
	}

	/** {@code f}, just founded, is noted as an island's if it stands on a small one. Returns whether it does. */
	static boolean settle(ServerLevel level, @Nullable Faction f) {
		if (f == null || !small(level, f.seat())) {
			return false;
		}
		List<Integer> book = new ArrayList<>(book(level.getServer()));
		if (!book.contains(f.id())) {
			book.add(f.id());
			Factions.level(level.getServer()).setAttached(BOOK, List.copyOf(book));
			JaymosKingdoms.LOGGER.info("{} at {} stands on a small island: {}", f.name(), f.seat(),
				f.type().isRealm() ? "a fief that sends its tribute by sea" : "a free village that trades by sea");
		}
		return true;
	}

	/** The kingdom a castle on the small island at {@code at} swears to: the nearest off the small islands, within {@link #LORD_REACH}, with room for a fief. */
	static @Nullable Faction lord(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		Faction best = null;
		double bestD = LORD_REACH * LORD_REACH;
		for (Faction f : Factions.all(server, FactionType.KINGDOM)) {
			double d = Raids.horizontal(f.seat(), at);
			if (f.fallen() || d > bestD || !EpicTowns.surface(level, f.seat()) || GrimSites.count(server, f, true) >= GrimSites.FIEFS_PER_KINGDOM
				|| small(level, f.seat())) {
				continue;
			}
			best = f;
			bestD = d;
		}
		return best;
	}
}
