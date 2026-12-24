package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * The high citadels of the warm coasts (Andy's grand castle pick w7, 2026-12-19: "a living capital for a warm-coast
 * realm"). PaleoTech's and SevenScroll's hill citadel of white temples, cut whole with its rock
 * ({@code PALEOTECH-HOMESTEADS-CREDITS.md}): the great columned temple, the gateway hall, the shrines and gardens on the
 * hilltop and its paths winding up the slopes, the hill standing solid under them ({@link ReadySteadings.Site} with
 * {@code underfill}). It rises in savannas and deserts, only where the sea or a shore lies close
 * ({@code jaymoskingdoms:high_citadel}: {@code coast}), and never by a village.
 * <ul>
 * <li><b>A living capital</b>: the first time a player comes near, a realm is founded there (no other within
 * {@link KingdomEvents#CAPITAL_SPACING}), its throne in the citadel's own halls (no castle raised beside it:
 * {@link KingdomEvents#foundIn}), its king, guards and archers, its storehouse and builders, who grow the realm's town
 * round the hill's foot as any other (their land's pattern books: the warm coasts' white houses).</li>
 * <li>Where a realm stands near already, the citadel is that kingdom's fiefdom ({@link GrimSites#foundFief}); where none
 * has room for one, it waits.</li>
 * <li>The whole hill is kept from the builders' tearing down ({@link Holds}).</li>
 * </ul>
 * State per citadel (by its start's chunk) in the level attachment {@code high_citadels}.
 * <p>The crown castles ({@link CrownCastles}) are founded the same way, the castle their seat: each kind of ready-made
 * capital is a {@link Kind}. So are the capitals cut from downloaded maps ({@link MapBuilds}): the port on its harbour,
 * the hill castle, and the old hill town, whose four quarters are four structures (the one with the great hall is founded,
 * the rest are guarded for whoever holds it), and TryzzMC's four, in quarters too, whose courts are {@link CastleCourts}', and those of {@link FarRealms}.
 */
final class HighCitadels {
	static final Identifier ID = JaymosKingdoms.id("high_citadel");

	/**
	 * A ready-made capital: its structure, the piece id that marks it ({@link #is}), its fiefdom's name and message, and
	 * the prefix of its starts' keys in {@link #STATE} (the citadels' keys have none), whether it is one of several structures
	 * that make up one build ({@code quarter}), and whether a court of its own is held there ({@code court}).
	 */
	record Kind(Identifier structure, String piece, String fief, String prefix, boolean quarter, boolean court) {
		/** An ordinary capital: one structure, and a fiefdom where a realm stands near already. */
		Kind(Identifier structure, String piece, String fief, String prefix) {
			this(structure, piece, fief, prefix, false, false);
		}

		/** One of the castles with a court of its own ({@link CastleCourts}), or a part ({@code _nw}, {@code _2_1}) of one. */
		static Kind court(String castle, String part) {
			return new Kind(JaymosKingdoms.id(castle + part), "download/" + castle + "/", castle, castle + part + ":", !part.isEmpty(), true);
		}

		boolean is(StructureStart start) {
			return start.getPieces().stream().anyMatch(p -> p instanceof ReadySteadings.Piece rp && rp.id().contains(this.piece)
				|| p instanceof MapBuilds.Piece mp && mp.id().contains(this.piece));
		}
	}

	static final Kind CITADEL = new Kind(ID, "high_citadel", "high_citadel", "");
	/** The capitals cut from downloaded maps ({@link MapBuilds}; the last two in their own jar, {@code ports/superfort}). */
	static final Kind PORT = new Kind(JaymosKingdoms.id("port_city"), "download/port_city", "port_city", "port:");
	static final Kind HILL_CASTLE = new Kind(Identifier.fromNamespaceAndPath("superfort", "hill_castle"), "superfort:castle", "hill_castle", "hill:");
	static final List<Kind> KINDS = kinds();
	/** A quarter of a town with no hall of its own is its realm's whose seat is this near (blocks). */
	static final double QUARTER_REACH = 320.0;

	private static List<Kind> kinds() {
		List<Kind> all = new java.util.ArrayList<>(List.of(CITADEL, CrownCastles.KIND, PORT, HILL_CASTLE));
		for (String quarter : List.of("nw", "ne", "sw", "se")) {
			all.add(new Kind(Identifier.fromNamespaceAndPath("superfort", "hill_town_" + quarter), "superfort:town", "hill_town", "town_" + quarter + ":", true, false));
			// (TryzzMC's castles, each with a court of its own: CastleCourts)
			for (String castle : List.of(CastleCourts.HAUNTED, CastleCourts.FANTASY, CastleCourts.ICE, CastleCourts.STONEHILL)) {
				all.add(Kind.court(castle, "_" + quarter));
			}
			for (String castle : List.of(FarRealms.GREAT, FarRealms.HILL, FarRealms.NOMPORT)) {
				all.add(Kind.court(castle, "_" + quarter));
			}
		}
		for (String castle : List.of(FarRealms.MAGES, FarRealms.HANGING, FarRealms.ERNMORE)) {
			all.add(Kind.court(castle, ""));
		}
		for (int i = 0; i < 9; i++) {
			all.add(Kind.court(FarRealms.CATHEDRAL, "_" + i / 3 + "_" + i % 3));
		}
		for (int i = 0; i < 16; i++) {
			all.add(Kind.court(FarRealms.HONOR, "_" + i / 4 + "_" + i % 4));
		}
		return List.copyOf(all);
	}

	/** A player this near the citadel's middle (blocks) founds it; starts are looked for this far round each player. */
	static final double WAKE = 112.0;
	static final int LOOK = 176, CHECK_TICKS = 40;
	static final int FOUNDED = -1, NO_SEAT = -2;

	static final AttachmentType<Map<String, Integer>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("high_citadels"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private HighCitadels() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HighCitadels::tick);
	}

	/** A high citadel's start (its seat is the citadel itself, no castle beside it). */
	static boolean is(StructureStart start) {
		return CITADEL.is(start);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % CHECK_TICKS != 0 || level.players().isEmpty()) {
			return;
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Map<Structure, Kind> sites = new HashMap<>();
		for (Kind kind : KINDS) {
			Structure site = structures.getValue(kind.structure());
			if (site != null) {
				sites.put(site, kind);
			}
		}
		Set<StructureStart> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4, r = LOOK >> 4;
			for (int cx = px - r; cx <= px + r; cx++) {
				for (int cz = pz - r; cz <= pz + r; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, sites::containsKey)) {
						if (seen.add(start)) {
							look(level, start, sites.get(start.getStructure()));
						}
					}
				}
			}
		}
	}

	private static void look(ServerLevel level, StructureStart start, Kind kind) {
		String key = kind.prefix() + start.getChunkPos().pack();
		if (level.getAttachedOrElse(STATE, Map.of()).containsKey(key)) {
			return;
		}
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		if (nearest(level, middle) > WAKE || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !level.isPositionEntityTicking(middle)) {
			return;
		}
		MinecraftServer server = level.getServer();
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle);
		Faction founded;
		if (kind.quarter() && MapBuilds.seat(start) == null) {
			// (a quarter with houses only: kept from the builders of the realm in the town's hall, once there is one)
			Faction holder = kind.court() ? FarRealms.holder(server, middle, kind.fief()) : Factions.realmNear(server, middle, QUARTER_REACH);
			if (holder != null) {
				for (StructurePiece piece : start.getPieces()) {
					Holds.guard(server, holder.id(), piece.getBoundingBox());
				}
				if (kind.court()) {
					CastleCourts.settle(level, holder, start, kind.fief());
				}
				put(level, key, FOUNDED);
			}
			return;
		}
		if (MapBuilds.seat(start) instanceof MapBuilds.Piece hall && hall.gate != null) {
			// (a port stands out in the harbour: the realm is founded at its gate, on the mainland)
			top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.gate);
		}
		if (kind.court() && FarRealms.aloft(kind.fief()) && MapBuilds.seat(start) instanceof MapBuilds.Piece hall) {
			// (in the air, or out at sea: no land lies about it, so its middle is its hall's floor)
			top = hall.seat.getCenter().atY(hall.seat.minY() + 1);
		}
		// (on a small island never a kingdom: a fief of the mainland's nearest, or it waits for one: Isles)
		boolean isle = !kind.court() && Isles.small(level, top);
		// (a court of its own bows to nobody standing near: it is a realm wherever the land under it is free)
		if (!isle && (kind.court() ? Factions.near(server, top, KingdomEvents.TOWN_RADIUS) : Factions.realmNear(server, top, KingdomEvents.CAPITAL_SPACING)) == null) {
			founded = FarRealms.found(level, top, start, kind);
		} else {
			Faction lord = isle ? Isles.lord(level, top) : lord(server, top);
			if (lord == null) {
				// (a realm stands near and none has room for a fiefdom: it waits, and is looked at again later)
				return;
			}
			founded = GrimSites.foundFief(level, start, kind.fief(), lord, "message.jaymoskingdoms." + kind.fief() + ".fiefdom");
			Isles.settle(level, founded);
		}
		if (founded == null) {
			JaymosKingdoms.LOGGER.info("The {} at {} has no hall fit for a seat", kind.fief(), middle);
			put(level, key, NO_SEAT);
			return;
		}
		for (StructurePiece piece : start.getPieces()) {
			Holds.guard(server, founded.id(), piece.getBoundingBox());
		}
		if (kind.court()) {
			CastleCourts.settle(level, founded, start, kind.fief());
		}
		put(level, key, FOUNDED);
		JaymosKingdoms.LOGGER.info("The {} at {} is {}'s ({})", kind.fief(), middle, founded.name(), founded.type());
	}

	/** The nearest kingdom within {@link GrimSites#RANGE} with room for another fiefdom, or null. */
	private static @Nullable Faction lord(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = GrimSites.RANGE * GrimSites.RANGE;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() != FactionType.KINGDOM || GrimSites.count(server, f, true) >= GrimSites.FIEFS_PER_KINGDOM) {
				continue;
			}
			double d = f.seat().distSqr(at);
			if (d <= bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	private static void put(ServerLevel level, String key, int state) {
		Map<String, Integer> states = new HashMap<>(level.getAttachedOrElse(STATE, Map.of()));
		states.put(key, state);
		level.setAttached(STATE, Map.copyOf(states));
	}

	private static double nearest(ServerLevel level, BlockPos at) {
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - at.getX(), dz = p.getZ() - at.getZ();
			best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
		}
		return best;
	}
}
