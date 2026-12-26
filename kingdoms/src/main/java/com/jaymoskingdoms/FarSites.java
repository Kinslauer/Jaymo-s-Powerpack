package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The downloaded builds that are nobody's capital but somebody's home: when a player first comes near one its people move in
 * ({@link Keeper#settle}, once for good), and while one is about they live there ({@link Keeper#live}, every two seconds). What
 * each place is, and who lives in it, is its keeper's: {@link SwordSchool}, {@link QuietPlaces}, {@link Agnoia}, {@link FarTowns},
 * {@link GuardianMonks}.
 * <p>
 * Cost: every two seconds, the starts of the chunks round each player are looked through for these (as {@link MapHolds} does), and
 * each settled place with a player within {@link #WAKE} blocks is seen to. Kept in the Overworld attachment {@code far_sites}.
 */
final class FarSites {
	static final double WAKE = 128.0;
	/** Nobody moves in while a player is this near, but once a place has waited {@link #PATIENCE} looks they do anyway. */
	private static final double HIDE = 32.0;
	private static final int LOOK = 144, TICK = 40, PATIENCE = 30;

	/** One of them: which it is, its box, its ground, the faction in it (or -1), the day its people came, and what its keeper keeps. */
	record Site(String name, List<Integer> box, int ground, int faction, long day, Map<String, Long> notes) {
		static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Site::name),
			Codec.INT.listOf(6, 6).fieldOf("box").forGetter(Site::box),
			Codec.INT.fieldOf("ground").forGetter(Site::ground),
			Codec.INT.optionalFieldOf("faction", -1).forGetter(Site::faction),
			Codec.LONG.fieldOf("day").forGetter(Site::day),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("notes", Map.of()).forGetter(Site::notes)).apply(i, Site::new));

		AABB around() {
			return new AABB(this.box.get(0), this.box.get(1), this.box.get(2), this.box.get(3) + 1.0, this.box.get(4) + 1.0, this.box.get(5) + 1.0);
		}

		boolean inside(Entity e) {
			return this.around().contains(e.position());
		}

		/** Its middle, at its ground. */
		BlockPos middle() {
			return new BlockPos((this.box.get(0) + this.box.get(3)) / 2, this.ground + 1, (this.box.get(2) + this.box.get(5)) / 2);
		}

		Site held(int faction) {
			return new Site(this.name, this.box, this.ground, faction, this.day, this.notes);
		}

		long note(String what, long none) {
			return this.notes.getOrDefault(what, none);
		}

		Site noted(String what, long n) {
			Map<String, Long> next = new HashMap<>(this.notes);
			next.put(what, n);
			return new Site(this.name, this.box, this.ground, this.faction, this.day, Map.copyOf(next));
		}
	}

	/** Who sees to one kind of place. */
	interface Keeper {
		/** Its people move in; null leaves it for another look (its water or its beds not loaded yet). */
		@Nullable Site settle(ServerLevel level, StructureStart start, String key, Site site);

		/** Two seconds of it, with {@code here} (never empty) within {@link FarSites#WAKE} blocks of its walls. */
		default void live(ServerLevel level, String key, Site site, List<ServerPlayer> here, long now) {
		}
	}

	static final AttachmentType<Map<String, Site>> SITES = AttachmentRegistry.create(JaymosKingdoms.id("far_sites"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Site.CODEC)));
	private static final Map<String, Keeper> KEEPERS = new LinkedHashMap<>();
	private static final Map<String, Integer> LOOKS = new HashMap<>();

	private FarSites() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FarSites::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> LOOKS.clear());
	}

	/** The structure {@code name} of ours (or a quarter of one) is {@code keeper}'s. */
	static void keep(String name, Keeper keeper) {
		KEEPERS.put(name, keeper);
	}

	static Map<String, Site> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(SITES, Map.of());
	}

	static void put(MinecraftServer server, String key, UnaryOperator<Site> change) {
		Site had = all(server).get(key);
		if (had != null) {
			put(server, key, change.apply(had));
		}
	}

	static void put(MinecraftServer server, String key, Site site) {
		Map<String, Site> next = new HashMap<>(all(server));
		next.put(key, site);
		server.overworld().setAttached(SITES, Map.copyOf(next));
	}

	/** The settled place {@code e} is in, of those named {@code name}, or null. */
	static Map.@Nullable Entry<String, Site> at(MinecraftServer server, Entity e, String name) {
		for (Map.Entry<String, Site> s : all(server).entrySet()) {
			if (s.getValue().name().equals(name) && s.getValue().inside(e)) {
				return s;
			}
		}
		return null;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (now % TICK != 31 || level.players().isEmpty()) {
			return;
		}
		find(level);
		for (Map.Entry<String, Site> e : all(server).entrySet()) {
			AABB wake = e.getValue().around().inflate(WAKE);
			List<ServerPlayer> here = level.players().stream().filter(p -> !p.isSpectator() && p.isAlive() && wake.contains(p.position())).toList();
			Keeper keeper = here.isEmpty() ? null : KEEPERS.get(e.getValue().name());
			if (keeper != null) {
				keeper.live(level, e.getKey(), e.getValue(), here, now);
			}
		}
	}

	private static void find(ServerLevel level) {
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Map<Structure, String> ours = new HashMap<>();
		for (String name : KEEPERS.keySet()) {
			Structure s = structures.getValue(JaymosKingdoms.id(name));
			if (s != null) {
				ours.put(s, name);
			}
		}
		Map<String, Site> had = all(level.getServer());
		Set<String> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4, r = LOOK >> 4;
			for (int cx = px - r; cx <= px + r; cx++) {
				for (int cz = pz - r; cz <= pz + r; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, ours::containsKey)) {
						String name = ours.get(start.getStructure()), key = name + ":" + start.getChunkPos().pack();
						if (seen.add(key) && !had.containsKey(key)) {
							settle(level, start, name, key);
						}
					}
				}
			}
		}
	}

	private static void settle(ServerLevel level, StructureStart start, String name, String key) {
		BoundingBox box = start.getBoundingBox();
		if (!Raids.playerNear(level, box.getCenter(), WAKE) || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())
			|| !level.isPositionEntityTicking(box.getCenter()) || Raids.playerNear(level, box.getCenter(), HIDE) && LOOKS.merge(key, 1, Integer::sum) < PATIENCE) {
			return;
		}
		settleNow(level, start, name, key);
	}

	/** The people of {@code start} move in now. */
	static @Nullable Site settleNow(ServerLevel level, StructureStart start, String name, String key) {
		BoundingBox box = null;
		int ground = 0;
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof MapBuilds.Piece p) {
				box = box == null ? p.getBoundingBox() : BoundingBox.encapsulating(box, p.getBoundingBox());
				ground = p.ground();
			} else if (piece instanceof ReadySteadings.Piece r && !r.id().endsWith("bamboo_patch")) {
				// (a build placed as a ready steading: the build itself, not the bamboo planted about it)
				box = box == null ? r.getBoundingBox() : BoundingBox.encapsulating(box, r.getBoundingBox());
				ground = r.getBoundingBox().minY();
			}
		}
		if (box == null) {
			return null;
		}
		Site site = new Site(name, List.of(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()), ground, -1, Production.day(level.getServer()), Map.of());
		site = KEEPERS.get(name).settle(level, start, key, site);
		if (site != null) {
			put(level.getServer(), key, site);
			JaymosKingdoms.LOGGER.info("The {} at {} has its people", name, box.getCenter());
		}
		return site;
	}

	/** The beds within {@code site}, nearest {@code to} first. */
	static List<BlockPos> beds(ServerLevel level, Site site, BlockPos to) {
		AABB box = site.around();
		return Homes.loadedHomes(level, BlockPos.containing(box.getCenter()), (int)Math.max(Math.max(box.getXsize(), box.getZsize()), box.getYsize()), PoiManager.Occupancy.ANY)
			.map(PoiRecord::getPos).filter(p -> box.contains(Vec3.atCenterOf(p))).map(BlockPos::immutable).distinct()
			.sorted(Comparator.comparingDouble(p -> p.distSqr(to))).toList();
	}

	/** Someone for {@code site}: by bed {@code i} of {@code beds}, theirs from now on, or on their feet about {@code else_}. */
	static @Nullable Villager lodge(ServerLevel level, List<BlockPos> beds, int i, BlockPos else_, String role,
		net.minecraft.resources.@Nullable ResourceKey<net.minecraft.world.entity.npc.villager.VillagerProfession> job, @Nullable Boolean female) {
		Villager v = i < beds.size() ? FarFolk.person(level, beds.get(i), 3, role, job, female) : null;
		if (v == null) {
			return FarFolk.person(level, else_, 12, role, job, female);
		}
		McaCompat.homeAt(v, level, beds.get(i));
		return v;
	}
}
