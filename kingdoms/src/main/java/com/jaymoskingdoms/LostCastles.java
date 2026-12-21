package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.InfestedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The wild lost castle (Andy's castle picks c4, 2026-12-19: "rare, far out in plains, taiga and snow, held by a garrison
 * (illagers, or bandits where illagers can't be), and sold as a map by cartographers. Clear it and a realm moves in and
 * takes it as a fief, or you claim it with a crown"). The pattern books' Lost Castle (jack-bagel's, LGPL-3.0) stands whole,
 * as its builders left it: its portal room's frames still in their ring, silverfish in its stone, its chests full
 * ({@link #LOOT}). The world makes one now and then ({@code jaymoskingdoms:lost_castles}: one in 64 chunks at most, only in
 * the plains', taiga's and snow's land, never within {@link #SPAWN_CLEAR} blocks of the world's middle), and cartographers
 * sell a map to the nearest at their third level.
 * <p>
 * When a player first comes within {@link #WAKE_RANGE} of one, its garrison is there: a war band of illagers held to the
 * castle, their captain (an evoker) in its great hall ({@link #garrison}). On Peaceful, where no illager may stand,
 * bandits hold it instead: a barbarian camp in the castle ({@link GrimSites#foundCamp}). It is cleared when none of the
 * garrison is left in or round it (the camp fallen, for bandits). Then the nearest kingdom within {@link GrimSites#RANGE}
 * that has room for another fief moves in once nobody is watching ({@link GrimSites#foundFief}), and the castle becomes
 * a lived-in seat ({@link #settle}: its portal room a vault). Until then a player may claim it with a crown
 * ({@link Crowns}): the new kingdom's throne is in its hall ({@link KingdomEvents#found}).
 */
public final class LostCastles {
	/** The structure type's id (and the structure's). */
	static final Identifier ID = JaymosKingdoms.id("lost_castle");
	/** The pattern book it is drawn from. */
	static final String BOOK = "lost_castle";
	/** Never this near the world's middle (blocks): the mod's own stands thousands of blocks out. */
	static final int SPAWN_CLEAR = 1500;
	/** Its chests' loot. */
	static final ResourceKey<LootTable> LOOT = BuiltInLootTables.WOODLAND_MANSION;
	/** On every one of the garrison. */
	static final String GARRISON_TAG = "jaymoskingdoms.lost_castle_garrison";
	/** How often (ticks) the castles round players are looked at, how far round each player (blocks). */
	static final int CHECK_TICKS = 40, LOOK = 112;
	/** The garrison comes when a player is this near the castle's middle; it counts as gone when none of it is within this of its walls. */
	static final int WAKE_RANGE = 112, GONE_REACH = 48;
	/** The garrison: vindicators, pillagers and their captain. */
	static final int VINDICATORS = 8, PILLAGERS = 5;
	/** Nobody this near the castle's middle when a realm moves in (they'd see the folk appear). */
	static final double HIDE_RANGE = 64.0;
	/** A castle's state (by its start chunk, packed, as text): a camp's id (bandits), or one of these. */
	static final int GARRISONED = -1, CLEARED = -2, TAKEN = -3;
	static final AttachmentType<Map<String, Integer>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("lost_castles"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	public static StructureType<Wild> TYPE;

	private LostCastles() {
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, ID, () -> Wild.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(LostCastles::tick);
	}

	/** A wild lost castle. */
	static boolean is(Holder<Structure> holder) {
		return holder.unwrapKey().map(k -> k.identifier().equals(ID)).orElse(false);
	}

	// ---- the structure ----------------------------------------------------------------------------------------------

	public static final class Wild extends Structure {
		public static final MapCodec<Wild> CODEC = simpleCodec(Wild::new);

		public Wild(StructureSettings settings) {
			super(settings);
		}

		@Override
		protected java.util.Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			ChunkPos middle = context.chunkPos();
			int mx = middle.getMiddleBlockX(), mz = middle.getMiddleBlockZ();
			if ((long)mx * mx + (long)mz * mz < (long)SPAWN_CLEAR * SPAWN_CLEAR) {
				return java.util.Optional.empty();
			}
			int my = context.chunkGenerator().getFirstOccupiedHeight(mx, mz, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(),
				context.randomState());
			Holder<Biome> biome = context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(mx), QuartPos.fromBlock(my), QuartPos.fromBlock(mz));
			if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)) {
				return java.util.Optional.empty();
			}
			Palette land = Palette.of(biome);
			if (land != Palette.PLAINS && land != Palette.TAIGA && land != Palette.SNOWY) {
				return java.util.Optional.empty();
			}
			Library.Book book = null;
			for (Library.Book b : Library.shipped()) {
				if (b.id().equals(BOOK)) {
					book = b;
				}
			}
			if (book == null) {
				return java.util.Optional.empty();
			}
			RandomSource random = context.random();
			SeatCompounds.BookCastle castle = SeatCompounds.BookCastle.at(context, book, middle, random.nextDouble() * Math.PI * 2.0, false);
			if (castle == null) {
				return java.util.Optional.empty();
			}
			StructurePiecesBuilder pieces = new StructurePiecesBuilder();
			pieces.addPiece(castle);
			BoundingBox core = castle.castle();
			return java.util.Optional.of(new GenerationStub(new BlockPos(core.getCenter().getX(), core.minY(), core.getCenter().getZ()),
				com.mojang.datafixers.util.Either.right(pieces)));
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	// ---- the garrison, and who takes it after ----------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % CHECK_TICKS != 0 || level.players().isEmpty()) {
			return;
		}
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Structure wild = structures.getValue(ID);
		if (wild == null) {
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
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, s -> s == wild)) {
						if (seen.add(start.getChunkPos().pack())) {
							look(level, start);
						}
					}
				}
			}
		}
	}

	/** One castle near a player: its garrison come, its clearing seen, its new lords moved in. */
	private static void look(ServerLevel level, StructureStart start) {
		String key = Long.toString(start.getChunkPos().pack());
		Map<String, Integer> states = level.getAttachedOrElse(STATE, Map.of());
		Integer state = states.get(key);
		BoundingBox box = start.getBoundingBox();
		BlockPos middle = box.getCenter();
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !level.isPositionEntityTicking(middle)) {
			return;
		}
		if (state == null) {
			if (nearest(level, middle) <= WAKE_RANGE) {
				put(level, key, garrison(level, start));
			}
			return;
		}
		if (state == GARRISONED) {
			AABB reach = AABB.of(box).inflate(GONE_REACH);
			if (level.getEntitiesOfClass(Mob.class, reach, m -> m.isAlive() && m.entityTags().contains(GARRISON_TAG)).isEmpty()) {
				JaymosKingdoms.LOGGER.info("The lost castle at {} is cleared of its garrison", middle);
				put(level, key, CLEARED);
			}
			return;
		}
		if (state >= 0) {
			Faction camp = Factions.get(level.getServer(), state);
			if (camp == null || camp.fallen()) {
				JaymosKingdoms.LOGGER.info("The lost castle at {} is cleared of its bandits", middle);
				put(level, key, CLEARED);
			}
			return;
		}
		if (state == CLEARED && nearest(level, middle) > HIDE_RANGE) {
			Faction lord = nearestKingdom(level.getServer(), middle);
			if (lord != null) {
				settle(level, start);
				if (GrimSites.foundFief(level, start, "lost_castle", lord, "message.jaymoskingdoms.lost_castle.fiefdom") != null) {
					put(level, key, TAKEN);
				}
			}
		}
	}

	/** The castle's bounds with its buried rows ({@link SeatCompounds.BookCastle#whole}). */
	private static BoundingBox whole(StructureStart start) {
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof SeatCompounds.BookCastle castle) {
				return castle.whole();
			}
		}
		return start.getBoundingBox();
	}

	/**
	 * The castle's garrison, out of sight of the player coming: {@link #VINDICATORS} vindicators and {@link #PILLAGERS}
	 * pillagers through its main floor and an evoker, their captain, in its great hall, kept to the castle. On Peaceful,
	 * a bandits' camp in it instead. Returns the castle's new state.
	 */
	private static int garrison(ServerLevel level, StructureStart start) {
		BoundingBox box = start.getBoundingBox();
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			Faction camp = GrimSites.foundCamp(level, start, "lost_castle", null);
			JaymosKingdoms.LOGGER.info("Bandits hold the lost castle at {}", box.getCenter());
			return camp != null ? camp.id() : CLEARED;
		}
		Seats.Room hall = Seats.room(level, new Seats.Building(whole(start), "jaymoskingdoms:castle/" + BOOK), box.getCenter());
		RandomSource random = level.getRandom();
		List<BlockPos> cells = hall != null ? hall.cells() : List.of();
		int spawned = 0;
		for (int i = 0; i < VINDICATORS + PILLAGERS + 1; i++) {
			EntityType<? extends Mob> type = i == 0 ? EntityTypes.EVOKER : i <= VINDICATORS ? EntityTypes.VINDICATOR : EntityTypes.PILLAGER;
			BlockPos at = i == 0 && hall != null ? hall.middle()
				: !cells.isEmpty() ? cells.get(random.nextInt(cells.size()))
				: Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					box.getCenter().offset(random.nextInt(33) - 16, 0, random.nextInt(33) - 16)), 8);
			Mob mob = type.spawn(level, at, EntitySpawnReason.STRUCTURE);
			if (mob != null) {
				mob.setPersistenceRequired();
				mob.addTag(GARRISON_TAG);
				mob.setHomeTo(at, 40);
				spawned++;
			}
		}
		JaymosKingdoms.LOGGER.info("The lost castle at {} holds a garrison of {}", box.getCenter(), spawned);
		return spawned > 0 ? GARRISONED : CLEARED;
	}

	/**
	 * The castle made a lived-in seat as a realm or a crowned player moves in ({@link Library#lived}): its portal frames
	 * carved stone with a chest in the ring's middle, its silverfish stone plain, its chests' unopened loot left to the
	 * old lords (as any seat's: {@link GrandSeats#empty}).
	 */
	static void settle(ServerLevel level, StructureStart start) {
		BoundingBox box = whole(start);
		List<BlockPos> frames = new java.util.ArrayList<>();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = box.minY(); y <= box.maxY(); y++) {
					at.set(x, y, z);
					BlockState state = level.getBlockState(at);
					if (state.is(Blocks.END_PORTAL_FRAME)) {
						frames.add(at.immutable());
					}
					if (state.is(Blocks.END_PORTAL_FRAME) || state.getBlock() instanceof InfestedBlock) {
						level.setBlock(at, Library.lived(state), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		Library.vault(level, frames);
		GrandSeats.empty(level, box);
	}

	/**
	 * The cleared lost castle (no realm in it yet) whose bounds hold {@code at}, for a player's crown
	 * ({@link KingdomEvents#found}); null if there's none, or it isn't cleared.
	 */
	static @Nullable StructureStart claimable(ServerLevel level, BlockPos at) {
		StructureStart start = Loaded.structureAt(level, at, LostCastles::is);
		if (start == StructureStart.INVALID_START || !start.isValid()) {
			return null;
		}
		Integer state = level.getAttachedOrElse(STATE, Map.of()).get(Long.toString(start.getChunkPos().pack()));
		return state != null && state == CLEARED ? start : null;
	}

	/** A player's crown took {@code start}: it is theirs now, and a lived-in seat. */
	static void crowned(ServerLevel level, StructureStart start) {
		put(level, Long.toString(start.getChunkPos().pack()), TAKEN);
	}

	private static void put(ServerLevel level, String key, int state) {
		Map<String, Integer> states = new HashMap<>(level.getAttachedOrElse(STATE, Map.of()));
		states.put(key, state);
		level.setAttached(STATE, Map.copyOf(states));
	}

	/** How far the nearest player is from {@code at} (flat). */
	private static double nearest(ServerLevel level, BlockPos at) {
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - at.getX(), dz = p.getZ() - at.getZ();
			best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
		}
		return best;
	}

	/** The nearest standing kingdom within {@link GrimSites#RANGE} with room for another fief, or null. */
	private static @Nullable Faction nearestKingdom(MinecraftServer server, BlockPos at) {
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
