package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Farmsteads out in the wilds, and the households that live in them (Andy's pick w2, 2026-12-10: "give farmstead
 * households the same day as town folk"). Homesteads' farmsteads and prospector camps, Moog's barns, Structory's outcast
 * barns and the other lone houses of the {@link #TAG} tag each come with their villagers, and they belong to no town:
 * the day plans, meals, needs and neighbourly talk of {@link Routines}, {@link Meals}, {@link Needs}, {@link Neighbours}
 * and {@link SitDownTalks} all go by a {@link Faction}, so they had none of it.
 * <p>Each lone home near a player is a steading: a small household of its own, given a faction that's never stored
 * (a {@link FactionType#VILLAGE} with an id below {@link #ID_BASE}, its seat the middle of the structure, its storehouse the
 * chests and barrels the structure came with). Those loops take the steadings in with the realms ({@link #withAll}), and
 * their folk are whoever lives in the structure ({@link #folk}). A steading has no market, no shop, no temple, no treasury
 * and no quests: {@link Routines} turns those parts of their day into the household's own work. Nothing near a town's seat
 * or in its land is a steading (the town's own loops have those folk).
 */
final class Steadings {
	/** The lone homes whose households are steadings. */
	static final TagKey<Structure> TAG = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("steadings"));
	/** Steading ids are this and below (no stored faction's id is ever below 1). */
	static final int ID_BASE = -1000;
	/** How often the steadings near players are looked for (ticks). */
	static final int SCAN_EVERY = 100;
	/** Villagers this near a player are looked at (blocks). */
	static final double SCAN = 128.0;
	/** A household's folk: whoever lives in the structure, or stands within this of its bounds (blocks). */
	static final int REACH = 16;
	/** A steading not seen for this long (ticks) is let go. */
	static final long FORGET = 1200L;
	/** At most this many of its chests and barrels are its storehouse. */
	static final int STORES_MOST = 8;

	/** One lone home: its faction (never stored), its bounds, and when it was last seen. */
	record Steading(Faction faction, BoundingBox box, long seen) {
	}

	private static final Map<Integer, Steading> NEAR = new HashMap<>();
	/** Who lives in which steading (by its id), as of the last look. */
	private static final Map<UUID, Integer> MEMBERS = new HashMap<>();

	private Steadings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Steadings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NEAR.clear();
			MEMBERS.clear();
		});
	}

	/** {@code f} is a steading's faction, not a stored one. */
	static boolean is(@Nullable Faction f) {
		return f != null && f.id() <= ID_BASE;
	}

	/** {@code f}'s folk have a town's day: a realm's, or a steading's. */
	static boolean lived(Faction f) {
		return f.type().isRealm() || is(f);
	}

	/** Every stored faction, then the steadings near players: for the loops that give folk their day. */
	static List<Faction> withAll(MinecraftServer server) {
		List<Faction> all = Factions.all(server);
		if (NEAR.isEmpty()) {
			return all;
		}
		List<Faction> out = new ArrayList<>(all.size() + NEAR.size());
		out.addAll(all);
		for (Steading s : NEAR.values()) {
			out.add(s.faction());
		}
		return out;
	}

	/** The steadings near players just now. */
	static List<Steading> all() {
		return List.copyOf(NEAR.values());
	}

	static @Nullable Steading get(int id) {
		return NEAR.get(id);
	}

	/** The steading {@code v} lives in, or null. */
	static @Nullable Steading of(Villager v) {
		Integer id = MEMBERS.get(v.getUUID());
		return id == null ? null : NEAR.get(id);
	}

	/** {@code f}'s folk: a steading's household, else every villager within {@code watched} of its seat. */
	static List<Villager> folk(ServerLevel level, Faction f, double watched) {
		Steading s = is(f) ? NEAR.get(f.id()) : null;
		if (s == null) {
			return level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(watched), Villager::isAlive);
		}
		return level.getEntitiesOfClass(Villager.class, AABB.of(s.box()).inflate(REACH),
			v -> v.isAlive() && Integer.valueOf(f.id()).equals(MEMBERS.get(v.getUUID())) && !SteadingTrips.away(v));
	}

	// ---- finding them ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		Map<Integer, List<UUID>> found = new HashMap<>();
		Map<Integer, StructureStart> starts = new HashMap<>();
		java.util.Set<UUID> looked = new java.util.HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SCAN), Villager::isAlive)) {
				if (!looked.add(v.getUUID()) || Visitors.is(v) || Envoys.is(v)) {
					continue;
				}
				StructureStart start = home(level, v);
				if (start == null) {
					continue;
				}
				int id = id(start);
				found.computeIfAbsent(id, k -> new ArrayList<>()).add(v.getUUID());
				starts.putIfAbsent(id, start);
			}
		}
		MEMBERS.clear();
		for (Map.Entry<Integer, List<UUID>> e : found.entrySet()) {
			int id = e.getKey();
			StructureStart start = starts.get(id);
			BoundingBox box = start.getBoundingBox();
			Steading was = NEAR.get(id);
			Faction f = was != null ? was.faction() : make(level, id, box);
			// (its larder looked over again now and then: a chest set down, one broken)
			if (was == null || server.getTickCount() % (SCAN_EVERY * 12L) == 0) {
				f = f.withHoldings(holdings(level, box, e.getValue().size()));
			}
			NEAR.put(id, new Steading(f, box, now));
			for (UUID member : e.getValue()) {
				MEMBERS.put(member, id);
			}
		}
		NEAR.values().removeIf(s -> now - s.seen() > FORGET);
	}

	/** The lone home {@code v} lives in (their bed's, else where they stand), if it's one, and no town's. */
	private static @Nullable StructureStart home(ServerLevel level, Villager v) {
		BlockPos at = McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(GlobalPos::pos).orElse(v.blockPosition());
		if (Factions.around(level.getServer(), level, at, Routines.WATCHED) != null) {
			return null;
		}
		StructureStart start = Loaded.structureWithPieceAt(level, at, h -> h.is(TAG));
		if (!start.isValid() && !at.equals(v.blockPosition())) {
			start = Loaded.structureWithPieceAt(level, v.blockPosition(), h -> h.is(TAG));
		}
		return start.isValid() ? start : null;
	}

	/** A steading's id, from the chunk its structure starts in (always at or below {@link #ID_BASE}). */
	private static int id(StructureStart start) {
		long chunk = net.minecraft.world.level.ChunkPos.pack(start.getChunkPos().x(), start.getChunkPos().z());
		int h = (int) (chunk ^ (chunk >>> 32)) & 0x3FFFFFFF;
		return ID_BASE - h;
	}

	private static Faction make(ServerLevel level, int id, BoundingBox box) {
		BlockPos centre = box.getCenter();
		BlockPos seat = Loaded.made(level, centre) ? Loaded.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre) : centre;
		return Faction.create(id, FactionType.VILLAGE, "Steading", DyeColor.BROWN, seat, List.of());
	}

	/** The chests and barrels the structure came with (none a player set down, none with loot still to roll). */
	private static Faction.Holdings holdings(ServerLevel level, BoundingBox box, int population) {
		List<BlockPos> stores = new ArrayList<>();
		BlockPos min = new BlockPos(box.minX(), box.minY(), box.minZ()), max = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
		if (Loaded.made(level, min, max)) {
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				var state = level.getBlockState(p);
				if ((state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ChestBlock) && !Placed.any(level, p)
					&& level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity box2 && box2.getLootTable() == null) {
					stores.add(p.immutable());
					if (stores.size() >= STORES_MOST) {
						break;
					}
				}
			}
		}
		return new Faction.Holdings(List.copyOf(stores), Optional.empty(), -1L, population, 0, 50, Map.of(), Map.of(), 0L);
	}
}
