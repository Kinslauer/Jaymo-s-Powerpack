package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.SailBlock;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.seas.SeaTop;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Village mods patch 7 (Andy's picks tt_ship, tt_tideborn, tt_sea): joshieman's Tidal Towns (all rights reserved, packs
 * welcome; shipped unchanged in the pack) floats driftwood raft villages out on the deep ocean. Nothing of it is copied
 * or changed: its structure is only known here by its id.
 * <ul>
 * <li>Its bell founds a village like any other mod's ({@link Seats#village}), but its set keeps its own spacing out of
 * the shared village pool ({@link SharedPools}), so the rafts stay as rare as their maker set them.</li>
 * <li>The town is a Tideborn haven always ({@link Havens#tidal}): its people standing are Tideborn and those born there
 * are too.</li>
 * <li>It is part of the sea's life: a mooring off the raft ({@link #moor}) where realms' merchantmen call to trade
 * ({@link Navies#destination}), its own fishing smack puts out ({@link Fishers}), its handcarts go as skiffs
 * ({@link TradeRoutes}), and pirate coves raid it from the sea as they do every coastal settlement ({@link Raids}).</li>
 * <li>Its ships have helms ({@link #rig}). Andy's picks (2026-12-11, after a town whose ships had none): every ship of
 * it with a sail gets one on her deck, like Moog's boats ({@link SeaSites#helm}), so she can be sailed like any other;
 * she casts off with only her own blocks, not the walks she's moored to ({@link Ship#boundTo}). Sailing one away is
 * theft from the town ({@link #sailedOff}), as taking from its chests is.</li>
 * </ul>
 * Inert while the mod is absent.
 */
public final class TidalTowns {
	/** Tidal Towns' village structure. */
	static final String ID = "joshie:village_ocean";
	/** Its mod id. */
	static final String MOD = "mr_tidal_towns";
	/** The key prefix of a raft town in {@link Havens#HAVENS}. */
	static final String KEY = "tidal:";
	/** How far round the town's bell open water is looked for, for its mooring (blocks). */
	static final int MOORING_REACH = 120;
	/**
	 * A piece of the town is a ship with a sail ({@link #sailed}) when this many columns of it hold a run of sailcloth
	 * (wool, or a ship's sail) this many blocks high, above her deck: an awning or a bed of wool is never that tall.
	 */
	static final int SAIL_COLUMNS = 2, SAIL_RUN = 4;

	/**
	 * On the Overworld: each piece of a raft town looked at so far ("start chunk, packed:piece") → the helm set on her
	 * (packed; none: not a ship with a sail, or no deck for one, or she has sailed). Saved, so none is rigged twice.
	 */
	static final AttachmentType<Map<String, List<Long>>> RIGGED = AttachmentRegistry.create(JaymosKingdoms.id("tidal_towns_rigged"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf())));
	/** Raft towns with chunks loaded this tick (start chunk, packed → structure), looked at at the tick's end. */
	private static final Map<Long, Structure> TO_RIG = new HashMap<>();

	private TidalTowns() {
	}

	static boolean loaded() {
		return FabricLoader.getInstance().isModLoaded(MOD);
	}

	static void register() {
		if (!loaded()) {
			return;
		}
		// a town's ship is rigged as soon as all of her is made: each of the town's chunks, as it loads, has it looked at
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (level != Factions.level(level.getServer())) {
				return;
			}
			var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
			for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
				Identifier id = registry.getKey(e.getKey());
				if (id != null && id.toString().equals(ID)) {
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

	/**
	 * The town started in the chunk {@code ref}: each piece of it all made and not looked at yet is looked at once. A ship
	 * with a sail ({@link #sailed}) gets a helm at her stern, facing her bow ({@link SeaSites#helm}), keeps the lines she
	 * lies on, and casts off with her own piece of the town only ({@link Ship#boundTo}); anything else (a walk, a raft, a
	 * house) gets none. A helm the old rule set is moved to her stern once ({@link SeaSites#restern}).
	 */
	static void rig(ServerLevel level, long ref, StructureStart start) {
		Map<String, List<Long>> all = level.getAttachedOrElse(RIGGED, Map.of());
		Map<String, List<Long>> next = null;
		List<StructurePiece> pieces = start.getPieces();
		for (int i = 0; i < pieces.size(); i++) {
			String key = ref + ":" + i, mark = "tidal:" + key;
			BoundingBox box = pieces.get(i).getBoundingBox();
			List<Long> had = all.get(key);
			if (had != null && (had.isEmpty() || SeaSites.astern(level, mark)) || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
				continue;
			}
			SeaSites.setAstern(level, mark);
			if (had != null) {
				// (a helm the old rule set, near either end facing the other: at her stern now, facing her bow, if nobody
				// has sailed her off)
				BlockPos moved = SeaSites.restern(level, BlockPos.of(had.getFirst()), box);
				if (moved != null) {
					if (next == null) {
						next = new HashMap<>(all);
					}
					next.put(key, List.of(moved.asLong()));
				}
				continue;
			}
			BlockPos helm = null;
			boolean ship = sailed(level, box, SeaTop.at(level, box));
			if (ship) {
				helm = SeaSites.helm(level, box);
				if (helm != null) {
					Ship.laidOn(level, helm, Ship.AS_SHE_LIES);
					Ship.boundTo(level, helm, box);
				}
				JaymosKingdoms.LOGGER.info("A raft town's ship at {} ({}): helm {}", box.getCenter().toShortString(), pieces.get(i),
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

	/**
	 * Whether the piece of a town in {@code box} is a ship with a sail: {@link #SAIL_COLUMNS} columns of it hold a run of
	 * {@link #SAIL_RUN} or more blocks of wool (or a ship's sail) one above another, higher than a block over the sea.
	 */
	static boolean sailed(ServerLevel level, BoundingBox box, int sea) {
		int columns = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				int run = 0;
				for (int y = Math.max(box.minY(), sea + 2); y <= box.maxY(); y++) {
					BlockState state = level.getBlockState(at.set(x, y, z));
					run = state.is(BlockTags.WOOL) || state.getBlock() instanceof SailBlock ? run + 1 : 0;
					if (run >= SAIL_RUN) {
						break;
					}
				}
				if (run >= SAIL_RUN && ++columns >= SAIL_COLUMNS) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * {@code player} cast off the ship whose helm stood at {@code helm}. If she was a raft town's own ({@link #rig}), she's
	 * off its books, and taking her is theft from the town ({@link Theft.Crime#TAKE}, as from its chests): seen, it thinks
	 * less of them and its guards go after them; unseen, it may be found out later. Nothing if the town has fallen, was
	 * never founded, or they may take from its stores.
	 */
	public static void sailedOff(ServerLevel level, BlockPos helm, ServerPlayer player) {
		if (!loaded() || level != Factions.level(level.getServer())) {
			return;
		}
		Map<String, List<Long>> all = level.getAttachedOrElse(RIGGED, Map.of());
		String key = null;
		for (Map.Entry<String, List<Long>> e : all.entrySet()) {
			if (e.getValue().contains(helm.asLong())) {
				key = e.getKey();
				break;
			}
		}
		if (key == null) {
			return;
		}
		Map<String, List<Long>> next = new HashMap<>(all);
		next.put(key, List.of());
		level.setAttached(RIGGED, Map.copyOf(next));
		Faction f = Theft.lawAt(level, helm);
		if (f == null || !is(level.getServer(), f) || Theft.exempt(player, f)) {
			return;
		}
		Theft.commit(player, level, f, Theft.Crime.TAKE, helm, null, true);
	}

	/** {@code holder} is the raft village. */
	static boolean is(Holder<Structure> holder) {
		return holder.unwrapKey().map(k -> k.identifier().toString().equals(ID)).orElse(false);
	}

	/** {@code f} was founded at a raft town's bell. */
	static boolean is(MinecraftServer server, @Nullable Faction f) {
		return f != null && !f.fallen() && Factions.level(server).getAttachedOrElse(Havens.HAVENS, Map.of()).containsKey(KEY + f.id());
	}

	/** {@code f} was just founded at a raft town's bell: marked as one, made a Tideborn haven, and moored. */
	static void found(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		ServerLevel store = Factions.level(server);
		Map<String, String> next = new HashMap<>(store.getAttachedOrElse(Havens.HAVENS, Map.of()));
		next.put(KEY + f.id(), "1");
		store.setAttached(Havens.HAVENS, Map.copyOf(next));
		Havens.tidal(level, f);
		moor(level, f);
	}

	/**
	 * {@code f}'s mooring: the nearest open sea a ship can lie in off the raft, kept as its harbour ({@link Navies.Harbour},
	 * the raft's bell its shore and pier), so ships can be bound for it and put out from it. A town has no warships: the
	 * navy's own rounds go by realms only. Null while no open water round it is loaded.
	 */
	static Navies.@Nullable Harbour moor(ServerLevel level, Faction f) {
		return moor(level, f, MOORING_REACH);
	}

	/** ({@code reach}: how far round its bell; a free island village's too, {@link Isles#moor}) */
	static Navies.@Nullable Harbour moor(ServerLevel level, Faction f, int reach) {
		MinecraftServer server = level.getServer();
		Navies.Harbour h = Navies.harbour(server, f.id());
		if (h != null) {
			return h;
		}
		BlockPos water = PirateCoves.sea(level, f.seat(), reach);
		if (water == null) {
			return null;
		}
		h = new Navies.Harbour(f.seat(), f.seat(), water, Optional.empty(), Optional.empty(), -1L, Optional.empty(), -1L, Optional.empty(), List.of());
		Navies.put(server, f.id(), h);
		JaymosKingdoms.LOGGER.info("{}, out at sea, moors its boats at {}", f.name(), water);
		return h;
	}
}
