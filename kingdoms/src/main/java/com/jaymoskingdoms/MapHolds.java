package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Who lives in the castles that are nobody's capital (Andy's placement picks, 2026-12-23):
 * <ul>
 * <li><b>The cliff haven</b> ({@link MapBuilds}; "a pirate or smuggler haven"): pirates, a cove in its houses with a ship off
 * it ({@link PirateCoves#foundHaven}).</li>
 * <li><b>The old fallen castle</b> on its sea rock (TryzzMC's; Andy: "on its sea cliff, held by pirates"): the same.</li>
 * <li><b>Castle Shift's castles</b> (ksoichiro's mod, LGPL-3.0, unchanged; "much rarer, with bandits or lords living in
 * them": {@link PlacementReasons} thins them): where a kingdom with room for another fief stands near, one time in two its
 * lord ({@link GrimSites#foundFief}); otherwise bandits ({@link GrimSites#foundCamp}).</li>
 * </ul>
 * Each is settled once, the first time a player comes near, out of sight of everyone. State per building (its structure and
 * its start's chunk) in the Overworld attachment {@code map_holds}.
 */
final class MapHolds {
	private static final Identifier HAVEN = JaymosKingdoms.id("cliff_haven"), FALLEN = JaymosKingdoms.id("old_fallen"), SHIFT = Identifier.fromNamespaceAndPath("castleshift", "castle");
	/** A player this near (blocks) has it settled, none nearer than this; starts are looked for this far round each player. */
	private static final double WAKE = 128.0, HIDE = 40.0;
	private static final int LOOK = 144, CHECK_TICKS = 40;
	/** It may take this many looks to find it fit (its ship's water not loaded yet) before it is left empty. */
	private static final int TRIES = 30;
	private static final int EMPTY = -1;

	static final AttachmentType<Map<String, Integer>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("map_holds"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	private static final Map<String, Integer> MISSES = new HashMap<>();

	private MapHolds() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MapHolds::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> MISSES.clear());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % CHECK_TICKS != 20 || level.players().isEmpty()) {
			return;
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Structure haven = structures.getValue(HAVEN), fallen = structures.getValue(FALLEN), shift = structures.getValue(SHIFT);
		Structure pink = structures.getValue(PinkCastle.LAND), candy = structures.getValue(PinkCastle.CAVE);
		Set<String> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4, r = LOOK >> 4;
			for (int cx = px - r; cx <= px + r; cx++) {
				for (int cz = pz - r; cz <= pz + r; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, s -> s != null && (s == haven || s == fallen || s == shift || s == pink || s == candy))) {
						if (start.getStructure() == pink || start.getStructure() == candy) {
							String castle = (start.getStructure() == pink ? "pink:" : "candy:") + start.getChunkPos().pack();
							if (seen.add(castle) && !PinkCastle.all(level.getServer()).containsKey(castle) && ready(level, start)) {
								PinkCastle.settle(level, start, castle, start.getStructure() == candy);
							}
							continue;
						}
						String key = (start.getStructure() == haven ? "haven:" : start.getStructure() == fallen ? "fallen:" : "shift:") + start.getChunkPos().pack();
						if (seen.add(key)) {
							look(level, start, key, start.getStructure() != shift);
						}
					}
				}
			}
		}
	}

	/** A player is near, none too near, and all of it is made. */
	private static boolean ready(ServerLevel level, StructureStart start) {
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		return Raids.playerNear(level, middle, WAKE) && !Raids.playerNear(level, middle, HIDE) && Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())
			&& level.isPositionEntityTicking(middle);
	}

	private static void look(ServerLevel level, StructureStart start, String key, boolean haven) {
		if (level.getAttachedOrElse(STATE, Map.of()).containsKey(key)) {
			return;
		}
		BlockPos middle = start.getBoundingBox().getCenter();
		if (!ready(level, start)) {
			return;
		}
		Faction taken = haven ? PirateCoves.foundHaven(level, start) : castle(level, start);
		if (taken != null) {
			for (StructurePiece piece : start.getPieces()) {
				Holds.guard(level.getServer(), taken.id(), piece.getBoundingBox());
			}
			JaymosKingdoms.LOGGER.info("The {} at {} is {}'s ({})", haven ? "cliff haven" : "castle", middle, taken.name(), taken.type());
			put(level, key, taken.id());
		} else if (MISSES.merge(key, 1, Integer::sum) >= TRIES) {
			JaymosKingdoms.LOGGER.info("The {} at {} is left empty: nobody could settle in it", haven ? "cliff haven" : "castle", middle);
			put(level, key, EMPTY);
		}
	}

	/** One of Castle Shift's castles: a lord of the nearest kingdom with room for one, or bandits. */
	private static @Nullable Faction castle(ServerLevel level, StructureStart start) {
		MinecraftServer server = level.getServer();
		BlockPos middle = start.getBoundingBox().getCenter();
		if (Factions.at(server, level, middle) != null) {
			// (somebody's land already: it's theirs to look at)
			return null;
		}
		Faction lord = null;
		double best = GrimSites.RANGE * GrimSites.RANGE;
		for (Faction f : Factions.all(server, FactionType.KINGDOM)) {
			double d = Raids.horizontal(f.seat(), middle);
			if (!f.fallen() && d <= best && GrimSites.count(server, f, true) < GrimSites.FIEFS_PER_KINGDOM) {
				lord = f;
				best = d;
			}
		}
		if (lord != null && level.getRandom().nextBoolean()) {
			Faction fief = GrimSites.foundFief(level, start, "castle_shift", lord, "message.jaymoskingdoms.castle_shift.fiefdom");
			if (fief != null) {
				return fief;
			}
		}
		return GrimSites.foundCamp(level, start, "castle_shift", null);
	}

	private static void put(ServerLevel level, String key, int state) {
		Map<String, Integer> states = new HashMap<>(level.getAttachedOrElse(STATE, Map.of()));
		states.put(key, state);
		level.setAttached(STATE, Map.copyOf(states));
	}
}
