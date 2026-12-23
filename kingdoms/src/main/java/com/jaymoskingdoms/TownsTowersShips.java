package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.seas.SeaTop;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Towns and Towers' ships (CC BY-NC-ND 4.0; shipped unchanged, known here only by their structure ids): the pillagers'
 * ship out on the deep ocean and the ship village's mothership, escorts and small ships. Andy (2026-11-26): every ship
 * should have a helm; (2026-12-17, spawned by the pillagers' ship) "there was no helm". Each of their boats ({@link #boat})
 * gets one at her stern, facing her bow ({@link SeaSites#helm}), the moment all of her is made, keeps the lines she lies
 * on and casts off with her own piece only ({@link Ship#boundTo}), as Tidal Towns' ships do. Inert while the mod is
 * absent. Their height under the higher sea is seen to where they are placed ({@code HighSeaStructureMixin}).
 */
public final class TownsTowersShips {
	/** Towns and Towers' mod id, and the structures of its with ships in them. */
	static final String MOD = "t_and_t";
	static final String PILLAGER_SHIP = "towns_and_towers:pillager_outpost_ocean";
	static final Set<String> IDS = Set.of(PILLAGER_SHIP, "towns_and_towers:village_ocean");
	/**
	 * The pillagers' ship's guns: this many a side (Andy's pick, 2026-12-23), of the cannon their builder made her of
	 * other blocks ({@link #mock}).
	 */
	static final int GUNS_A_SIDE = 4;

	/**
	 * On the Overworld: each piece of one of these looked at so far ("start chunk, packed:piece") → the helm set on her
	 * (packed; none: not a ship with a sail, or no deck for one). Saved, so none is rigged twice.
	 */
	static final AttachmentType<Map<String, List<Long>>> RIGGED = AttachmentRegistry.create(JaymosKingdoms.id("towns_towers_ships_rigged"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf())));
	/** Starts with chunks loaded this tick (start chunk, packed → structure), looked at at the tick's end. */
	private static final Map<Long, Structure> TO_RIG = new HashMap<>();

	private TownsTowersShips() {
	}

	static void register() {
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (level != Factions.level(level.getServer())) {
				return;
			}
			var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
			for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
				Identifier id = registry.getKey(e.getKey());
				if (id != null && IDS.contains(id.toString())) {
					for (long ref : e.getValue()) {
						TO_RIG.put(ref, e.getKey());
					}
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (TO_RIG.isEmpty()) {
				return;
			}
			ServerLevel level = Factions.level(server);
			Map<Long, Structure> due = Map.copyOf(TO_RIG);
			TO_RIG.clear();
			for (Map.Entry<Long, Structure> e : due.entrySet()) {
				ChunkPos from = ChunkPos.unpack(e.getKey());
				ChunkAccess startChunk = level.getChunkSource().getChunkNow(from.x(), from.z());
				StructureStart start = startChunk == null ? null : startChunk.getStartForStructure(e.getValue());
				if (start != null && start.isValid()) {
					rig(level, e.getKey(), start);
					if (PILLAGER_SHIP.equals(String.valueOf(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(e.getValue())))) {
						arm(level, e.getKey(), start);
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TO_RIG.clear());
	}

	/**
	 * Each piece of the start in chunk {@code ref}, all made and not looked at yet, looked at once: each of its boats gets a
	 * helm at her stern, facing her bow ({@link SeaSites#helm}). Andy (2026-12-23), at the ship village: "i put a helm on one
	 * of these many boats still without one"; the small boats, with a lugsail too small to count as a sail
	 * ({@link TidalTowns#sailed}), had none. A helm the old rule set (near either end, facing the other) is moved to her
	 * stern once ({@link SeaSites#restern}), if nobody has cast her off.
	 */
	static void rig(ServerLevel level, long ref, StructureStart start) {
		Map<String, List<Long>> all = level.getAttachedOrElse(RIGGED, Map.of());
		Map<String, List<Long>> next = null;
		List<StructurePiece> pieces = start.getPieces();
		for (int i = 0; i < pieces.size(); i++) {
			String key = ref + ":" + i, mark = "tt:" + key;
			BoundingBox box = pieces.get(i).getBoundingBox();
			List<Long> had = all.get(key);
			if (had != null && SeaSites.astern(level, mark) || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
				continue;
			}
			SeaSites.setAstern(level, mark);
			List<Long> now;
			if (had != null && !had.isEmpty()) {
				BlockPos moved = SeaSites.restern(level, BlockPos.of(had.getFirst()), box);
				if (moved == null) {
					// (cast off and sailed, or her helm broken: left as she is)
					continue;
				}
				now = List.of(moved.asLong());
			} else {
				BlockPos helm = null;
				if (boat(level, pieces.get(i))) {
					helm = SeaSites.helm(level, box);
					if (helm != null) {
						Ship.laidOn(level, helm, Ship.AS_SHE_LIES);
						Ship.boundTo(level, helm, box);
					}
					JaymosKingdoms.LOGGER.info("A Towns and Towers ship at {} ({}): helm {}", box.getCenter().toShortString(), pieces.get(i),
						helm == null ? "none, no deck takes one" : helm.toShortString());
				}
				now = helm == null ? List.of() : List.of(helm.asLong());
			}
			if (next == null) {
				next = new HashMap<>(all);
			}
			next.put(key, now);
		}
		if (next != null) {
			level.setAttached(RIGGED, Map.copyOf(next));
		}
	}

	/** The pillagers' ship's mark in {@link SeaSites#rigs}, beside the long ships' (hers started in chunk {@code ref}). */
	private static String armed(long ref) {
		return "tt:" + ref;
	}

	/** Her helm (the pillagers' ship started in chunk {@code ref}) where it stands; null if she has none, or has sailed. */
	static @Nullable BlockPos helmOf(ServerLevel level, long ref) {
		for (Map.Entry<String, List<Long>> e : level.getAttachedOrElse(RIGGED, Map.of()).entrySet()) {
			if (e.getKey().startsWith(ref + ":") && !e.getValue().isEmpty()) {
				BlockPos at = BlockPos.of(e.getValue().getFirst());
				if (level.getBlockState(at).is(com.jaymoskingdoms.sailing.Sailing.HELM)) {
					return at;
				}
			}
		}
		return null;
	}

	/** The pillagers' ship given her guns ({@link #guns}), once, when all of her is made and her helm still stands. */
	private static void arm(ServerLevel level, long ref, StructureStart start) {
		if (SeaSites.rigs(level.getServer()).containsKey(armed(ref))) {
			return;
		}
		BlockPos helm = helmOf(level, ref);
		BoundingBox box = helm == null ? null : pieceAt(level, helm);
		if (box == null || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
			return;
		}
		List<Long> guns = guns(level, box);
		SeaSites.record(level, armed(ref), new SeaSites.Rig(java.util.Optional.of(helm), guns));
		JaymosKingdoms.LOGGER.info("The pillagers' ship at {}: {} guns", helm.toShortString(), guns.size());
	}

	/**
	 * Real guns for the mock ones along the sides of the ship in {@code box}: each a ship's cannon where its barrel stood,
	 * facing out through the port the builder left it (opened), with a barrel of powder and round shot in place of its
	 * breech ({@link SeaSites#gun}) and its cheeks cleared away for the gunner. At most {@link #GUNS_A_SIDE} a side, on
	 * the lowest deck that has them. Where they went (packed).
	 */
	static List<Long> guns(ServerLevel level, BoundingBox box) {
		Map<net.minecraft.core.Direction, List<BlockPos>> found = new java.util.EnumMap<>(net.minecraft.core.Direction.class);
		for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			net.minecraft.core.Direction way = mock(level, at);
			if (way != null) {
				found.computeIfAbsent(way, d -> new java.util.ArrayList<>()).add(at.immutable());
			}
		}
		List<Long> out = new java.util.ArrayList<>();
		for (Map.Entry<net.minecraft.core.Direction, List<BlockPos>> side : found.entrySet()) {
			net.minecraft.core.Direction way = side.getKey(), along = way.getClockWise();
			side.getValue().stream().sorted(java.util.Comparator.comparingInt(BlockPos::getY)).limit(GUNS_A_SIDE).forEach(at -> {
				BlockPos breech = at.relative(way.getOpposite()), port = at.relative(way, 2);
				for (BlockPos cheek : new BlockPos[] {breech.relative(along), breech.relative(along.getOpposite())}) {
					if (level.getBlockState(cheek).is(net.minecraft.tags.BlockTags.TRAPDOORS)) {
						level.setBlockAndUpdate(cheek, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
					}
				}
				var gate = level.getBlockState(port);
				level.setBlockAndUpdate(port, gate.setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, true));
				SeaSites.gun(level, at, breech, way);
				out.add(at.asLong());
			});
		}
		return out;
	}

	/**
	 * The way the mock cannon whose barrel is at {@code at} points, or null if there isn't one: polished deepslate, a stair
	 * for its breech behind it, and a fence gate for its port two blocks ahead.
	 */
	static net.minecraft.core.@Nullable Direction mock(ServerLevel level, BlockPos at) {
		if (!level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.POLISHED_DEEPSLATE)) {
			return null;
		}
		for (net.minecraft.core.Direction way : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			var breech = level.getBlockState(at.relative(way.getOpposite()));
			if (breech.getBlock() instanceof net.minecraft.world.level.block.StairBlock
				&& breech.getValue(net.minecraft.world.level.block.StairBlock.FACING) == way
				&& level.getBlockState(at.relative(way, 2)).getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock) {
				return way;
			}
		}
		return null;
	}

	/**
	 * Whether {@code piece} is one of their boats: any piece of their ships' ({@code kaisyn:ships/...}), but the ship
	 * village's base plate (the sea floor under it) and the villagers stood on the decks; or any piece with a sail.
	 */
	static boolean boat(ServerLevel level, StructurePiece piece) {
		String name = Seats.name(piece);
		if (name.contains("ships/") && !name.contains("village_ocean/base_plate")) {
			return true;
		}
		BoundingBox box = piece.getBoundingBox();
		return !name.contains("villagers") && TidalTowns.sailed(level, box, SeaTop.at(level, box));
	}

	/**
	 * The box of the world's own boat {@code helm} stands on: one of Towns and Towers' ({@link #boat}) or a raft town's
	 * ship ({@link TidalTowns#sailed}), the smallest piece holding it; null if it isn't on one. A helm someone sets there
	 * casts off with that boat only, not the one moored alongside, whose sails may touch hers ({@link Ship#castOff}).
	 */
	public static @Nullable BoundingBox pieceAt(ServerLevel level, BlockPos helm) {
		boolean ours = FabricLoader.getInstance().isModLoaded(MOD);
		if (!ours && !TidalTowns.loaded()) {
			return null;
		}
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		BoundingBox best = null;
		for (Map.Entry<Structure, LongSet> e : level.getChunk(helm).getAllReferences().entrySet()) {
			Identifier id = registry.getKey(e.getKey());
			String key = String.valueOf(id);
			boolean theirs = ours && IDS.contains(key), tidal = key.equals(TidalTowns.ID);
			if (!theirs && !tidal) {
				continue;
			}
			for (long ref : e.getValue()) {
				ChunkPos from = ChunkPos.unpack(ref);
				ChunkAccess startChunk = level.getChunkSource().getChunkNow(from.x(), from.z());
				StructureStart start = startChunk == null ? null : startChunk.getStartForStructure(e.getKey());
				if (start == null || !start.isValid()) {
					continue;
				}
				for (StructurePiece piece : start.getPieces()) {
					BoundingBox box = piece.getBoundingBox();
					if (!box.isInside(helm) || best != null && volume(box) >= volume(best)) {
						continue;
					}
					if (theirs ? boat(level, piece) : TidalTowns.sailed(level, box, SeaTop.at(level, box))) {
						best = box;
					}
				}
			}
		}
		return best;
	}

	private static long volume(BoundingBox box) {
		return (long) box.getXSpan() * box.getYSpan() * box.getZSpan();
	}
}
