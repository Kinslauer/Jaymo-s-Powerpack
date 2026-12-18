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

/**
 * Towns and Towers' ships (CC BY-NC-ND 4.0; shipped unchanged, known here only by their structure ids): the pillagers'
 * ship out on the deep ocean and the ship village's mothership, escorts and small ships. Andy (2026-11-26): every ship
 * should have a helm; (2026-12-17, spawned by the pillagers' ship) "there was no helm". Each of their ships with a sail
 * ({@link TidalTowns#sailed}) gets one on her deck ({@link SeaSites#helm}) the moment all of her is made, keeps the lines she
 * lies on and casts off with her own piece only ({@link Ship#boundTo}), as Tidal Towns' ships do. Inert while the mod is
 * absent. Their height under the higher sea is seen to where they are placed ({@code HighSeaStructureMixin}).
 */
public final class TownsTowersShips {
	/** Towns and Towers' mod id, and the structures of its with ships in them. */
	static final String MOD = "t_and_t";
	static final Set<String> IDS = Set.of("towns_and_towers:pillager_outpost_ocean", "towns_and_towers:village_ocean");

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
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TO_RIG.clear());
	}

	/** Each piece of the start in chunk {@code ref}, all made and not looked at yet, looked at once: a ship with a sail gets a helm. */
	static void rig(ServerLevel level, long ref, StructureStart start) {
		Map<String, List<Long>> all = level.getAttachedOrElse(RIGGED, Map.of());
		Map<String, List<Long>> next = null;
		List<StructurePiece> pieces = start.getPieces();
		for (int i = 0; i < pieces.size(); i++) {
			String key = ref + ":" + i;
			BoundingBox box = pieces.get(i).getBoundingBox();
			if (all.containsKey(key) || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
				continue;
			}
			BlockPos helm = null;
			if (TidalTowns.sailed(level, box, SeaTop.at(level, box))) {
				helm = SeaSites.helm(level, box);
				if (helm != null) {
					Ship.laidOn(level, helm, Ship.AS_SHE_LIES);
					Ship.boundTo(level, helm, box);
				}
				JaymosKingdoms.LOGGER.info("A Towns and Towers ship at {} ({}): helm {}", box.getCenter().toShortString(), pieces.get(i),
					helm == null ? "none, no deck takes one" : helm.toShortString());
			}
			if (next == null) {
				next = new HashMap<>(all);
			}
			next.put(key, helm == null ? List.of() : List.of(helm.asLong()));
		}
		if (next != null) {
			level.setAttached(RIGGED, Map.copyOf(next));
		}
	}
}
