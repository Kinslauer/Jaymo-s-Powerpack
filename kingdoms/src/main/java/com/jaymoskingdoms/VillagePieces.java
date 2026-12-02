package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Goes over the village pieces round each player, once each, as soon as the piece is loaded: an Epic town's houses are
 * fitted out ({@link Interiors}: each trade building's own job block where its worker can stand, the job blocks a plain
 * home holds as ornaments swapped for furniture, a home short of a stove, a table or a chest given one), and a
 * Hearthstead village's homes and workshops are settled with its people ({@link HearthVillages#settle}). Which pieces
 * are done is kept on the structure's start chunk ({@link #DONE}), so each happens once per world.
 */
final class VillagePieces {
	/** How often (ticks) the land round each player is looked over; how far (chunks) and in what step. */
	static final int EVERY = 40, REACH = 8, STEP = 2;
	/** At most this many pieces are worked on in one look (a great town is done over a few seconds, not in one tick). */
	static final int PER_LOOK = 6;

	/** The pieces done, as {@code structure id#piece number}, on the structure's start chunk. */
	static final AttachmentType<List<String>> DONE = AttachmentRegistry.create(JaymosKingdoms.id("village_pieces_done"),
		b -> b.persistent(Codec.STRING.listOf()));

	private VillagePieces() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(VillagePieces::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			int budget = PER_LOOK;
			Set<String> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				budget = look(level, player, seen, budget);
				if (budget <= 0) {
					return;
				}
			}
		}
	}

	private static int look(ServerLevel level, ServerPlayer player, Set<String> seen, int budget) {
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		ChunkPos here = player.chunkPosition();
		for (int dx = -REACH; dx <= REACH; dx += STEP) {
			for (int dz = -REACH; dz <= REACH; dz += STEP) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(here.x() + dx, here.z() + dz);
				if (chunk == null) {
					continue;
				}
				for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
					Holder<Structure> holder = registry.wrapAsHolder(e.getKey());
					boolean epic = Seats.epic(holder), hearth = HearthVillages.is(holder);
					if (!epic && !hearth) {
						continue;
					}
					for (long ref : e.getValue()) {
						ChunkPos from = ChunkPos.unpack(ref);
						LevelChunk origin = level.getChunkSource().getChunkNow(from.x(), from.z());
						String id = String.valueOf(registry.getKey(e.getKey()));
						if (origin == null || !seen.add(id + "@" + ref)) {
							continue;
						}
						StructureStart start = origin.getStartForStructure(e.getKey());
						if (start == null || !start.isValid()) {
							continue;
						}
						budget = work(level, origin, start, id, epic, budget);
						if (budget <= 0) {
							return 0;
						}
					}
				}
			}
		}
		return budget;
	}

	/** The starts of the structures {@code which} takes whose land reaches within {@link #REACH} chunks of {@code player}, by id. */
	static Map<String, StructureStart> starts(ServerLevel level, ServerPlayer player, java.util.function.Predicate<Holder<Structure>> which) {
		Map<String, StructureStart> out = new java.util.HashMap<>();
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		ChunkPos here = player.chunkPosition();
		for (int dx = -REACH; dx <= REACH; dx += STEP) {
			for (int dz = -REACH; dz <= REACH; dz += STEP) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(here.x() + dx, here.z() + dz);
				if (chunk == null) {
					continue;
				}
				for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
					Holder<Structure> holder = registry.wrapAsHolder(e.getKey());
					if (!which.test(holder)) {
						continue;
					}
					for (long ref : e.getValue()) {
						String key = registry.getKey(e.getKey()) + "@" + ref;
						if (out.containsKey(key)) {
							continue;
						}
						ChunkPos from = ChunkPos.unpack(ref);
						LevelChunk origin = level.getChunkSource().getChunkNow(from.x(), from.z());
						StructureStart start = origin == null ? null : origin.getStartForStructure(e.getKey());
						if (start != null && start.isValid()) {
							out.put(key, start);
						}
					}
				}
			}
		}
		return out;
	}

	/** Works on the loaded pieces of {@code start} not done yet; the budget left. */
	private static int work(ServerLevel level, LevelChunk origin, StructureStart start, String id, boolean epic, int budget) {
		List<String> done = origin.getAttachedOrElse(DONE, List.of());
		List<StructurePiece> pieces = start.getPieces();
		List<String> now = null;
		for (int i = 0; i < pieces.size() && budget > 0; i++) {
			String key = id + "#" + i;
			if (done.contains(key)) {
				continue;
			}
			StructurePiece piece = pieces.get(i);
			BoundingBox box = piece.getBoundingBox();
			if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
				continue;
			}
			String name = Seats.name(piece);
			// (an Epic town's streets, squares and decor have nothing to fit out: done at no cost)
			boolean nothing = epic && !name.contains("/houses/");
			if (!nothing) {
				budget--;
			}
			boolean finished = nothing || (epic ? Interiors.outfit(level, box, name) : HearthVillages.settle(level, start, id, box, name));
			if (finished) {
				if (now == null) {
					now = new ArrayList<>(done);
				}
				now.add(key);
			}
		}
		if (now != null) {
			origin.setAttached(DONE, now);
		}
		return budget;
	}
}
