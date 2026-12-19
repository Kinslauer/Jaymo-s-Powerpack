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
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The old jungle cities (Andy's grand castle pick w6, 2026-12-19: "an ancient ruined jungle city with heirs who want it
 * cleared, and its own name in our lore"). Four buildings of PaleoTech's and SevenScroll's jungle city map, cut whole
 * ({@code PALEOTECH-HOMESTEADS-CREDITS.md}): the great stepped pyramid in the middle, the colonnaded temple, the ball
 * court and a hamlet of round houses round its shrine, set round the pyramid as they stood, mossed, cracked and fallen
 * in ({@link ReadySteadings.Site} with parts and integrity), in jungles, only where a living town (the heirs) is within
 * a few hundred blocks ({@code ruins_with_heirs}). Its name in the lore is our own; the map's real-world name is never
 * used.
 * <ul>
 * <li><b>Its dead</b>: the first time a player comes near, out of sight, the city's dead rise in its buildings
 * ({@link #REVENANTS} revenants and {@link #GHOULS} ghouls, The Graveyard's) and keep to them.</li>
 * <li><b>Cleared</b>: once none is left within reach, the city is clear, and when nobody is near the heirs' kingdom (the
 * nearest with room for a fief) moves in: the city's best building is a fiefdom's seat ({@link GrimSites#foundFief}).</li>
 * </ul>
 * State per city (by its start's chunk) in the level attachment {@code jungle_cities}.
 */
final class JungleCities {
	static final Identifier ID = JaymosKingdoms.id("old_jungle_city");
	static final int REVENANTS = 6, GHOULS = 4;
	static final double WAKE = 80.0, HIDE = 96.0, GONE_REACH = 32.0;
	static final int LOOK = 176, CHECK_TICKS = 40;
	static final String DEAD_TAG = "jaymoskingdoms_city_dead";
	static final int RISEN = -1, CLEARED = -2, TAKEN = -3;

	static final AttachmentType<Map<String, Integer>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("jungle_cities"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private JungleCities() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(JungleCities::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % CHECK_TICKS != 0 || level.players().isEmpty()) {
			return;
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Structure city = structures.getValue(ID);
		if (city == null) {
			return;
		}
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4, r = LOOK >> 4;
			for (int cx = px - r; cx <= px + r; cx++) {
				for (int cz = pz - r; cz <= pz + r; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, s -> s == city)) {
						if (seen.add(start.getChunkPos().pack())) {
							look(level, start);
						}
					}
				}
			}
		}
	}

	private static void look(ServerLevel level, StructureStart start) {
		String key = Long.toString(start.getChunkPos().pack());
		Integer state = level.getAttachedOrElse(STATE, Map.of()).get(key);
		BoundingBox middle = start.getPieces().getFirst().getBoundingBox();
		BlockPos at = middle.getCenter();
		if (!Loaded.made(level, middle.minX(), middle.minZ(), middle.maxX(), middle.maxZ()) || !level.isPositionEntityTicking(at)) {
			return;
		}
		if (state == null) {
			if (nearest(level, at) <= WAKE) {
				put(level, key, rise(level, start) > 0 ? RISEN : CLEARED);
			}
			return;
		}
		if (state == RISEN) {
			for (StructurePiece piece : start.getPieces()) {
				AABB reach = AABB.of(piece.getBoundingBox()).inflate(GONE_REACH);
				if (!level.getEntitiesOfClass(Mob.class, reach, m -> m.isAlive() && m.entityTags().contains(DEAD_TAG)).isEmpty()) {
					return;
				}
			}
			JaymosKingdoms.LOGGER.info("The old jungle city at {} is cleared of its dead", at);
			put(level, key, CLEARED);
			return;
		}
		if (state == CLEARED && nearest(level, at) > HIDE) {
			Faction heirs = heirs(level.getServer(), at);
			if (heirs != null && GrimSites.foundFief(level, start, "old_jungle_city", heirs, "message.jaymoskingdoms.jungle_city.fiefdom") != null) {
				GrandSeats.empty(level, start.getBoundingBox());
				put(level, key, TAKEN);
			}
		}
	}

	/** The city's dead, through its buildings' roofed rooms, each kept to its building. How many rose (none on Peaceful). */
	private static int rise(ServerLevel level, StructureStart start) {
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return 0;
		}
		RandomSource random = level.getRandom();
		List<StructurePiece> pieces = start.getPieces();
		int risen = 0;
		for (int i = 0; i < REVENANTS + GHOULS; i++) {
			EntityType<? extends Mob> type = i < REVENANTS ? com.jaymoskingdoms.graveyard.init.TGEntities.REVENANT.get()
				: com.jaymoskingdoms.graveyard.init.TGEntities.GHOUL.get();
			BoundingBox box = pieces.get(i % pieces.size()).getBoundingBox();
			List<BlockPos> rooms = HauntedManors.rooms(level, box);
			if (rooms.isEmpty()) {
				continue;
			}
			BlockPos spot = rooms.get(random.nextInt(rooms.size()));
			Mob dead = type.spawn(level, spot, EntitySpawnReason.STRUCTURE);
			if (dead != null) {
				dead.setPersistenceRequired();
				dead.addTag(DEAD_TAG);
				dead.setHomeTo(spot, 24);
				risen++;
			}
		}
		JaymosKingdoms.LOGGER.info("The dead of the old jungle city at {} rise: {}", start.getBoundingBox().getCenter(), risen);
		return risen;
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

	/** The heirs: the nearest standing kingdom within {@link GrimSites#RANGE} with room for another fief, or null. */
	private static @Nullable Faction heirs(MinecraftServer server, BlockPos at) {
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
}
