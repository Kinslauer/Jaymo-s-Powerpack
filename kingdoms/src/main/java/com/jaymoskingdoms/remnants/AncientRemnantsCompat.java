package com.jaymoskingdoms.remnants;

import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.145) Ancient Remnants' own monoliths (Obscuria's mod; the pack ships our 26.3 port of it, ports/ancient-remnants,
 * with Obscuria's permission): each of its monoliths found in the loaded chunks round a player is remembered as an Aether
 * monolith, its element by its biome, and wakes a Giant like ours ({@link Monoliths}). Its monuments wake none.
 * <p>
 * Andy, when the port went in: its monoliths replace ours (none of ours are raised while it is loaded; ones already
 * standing stay), the Giant guards its monolith's Elderheart (no blessing while the Giant lives,
 * {@code ElderheartGuardMixin}), and its monolith blocks break only to a diamond-tier Tinkers tool, like ours. Nothing of
 * the mod's is changed for this: its structures are read by id, and its Elderheart is only hooked from our side.
 */
public final class AncientRemnantsCompat {
	static final String MOD = "ancient_remnants";
	static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);
	/** How often the chunks round each player are looked over (ticks), and how far (chunks). */
	static final int SCAN_TICKS = 600, SCAN_CHUNKS = 5;
	/** A structure of the mod's whose id ends with this is a monolith (its monuments aren't). */
	static final String MONOLITH_SUFFIX = "_monolith";
	/** One of its monoliths this near a known one (blocks) is that one. */
	static final double SAME_RANGE = 48.0;
	/** Finding the ground under one of its floating monoliths: how far past its edge to look (blocks), and how many places. */
	static final int GROUND_MARGIN = 6, GROUND_SAMPLES = 12;

	private AncientRemnantsCompat() {
	}

	static void register() {
		if (LOADED) {
			JaymosKingdoms.LOGGER.info("Ancient Remnants is loaded: its monoliths wake the Aether's Giants");
		}
	}

	/** Remembers every Ancient Remnants monolith in the loaded chunks round the Overworld's players. */
	static void scan(ServerLevel level) {
		if (!LOADED) {
			return;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			ChunkPos middle = player.chunkPosition();
			for (int dx = -SCAN_CHUNKS; dx <= SCAN_CHUNKS; dx++) {
				for (int dz = -SCAN_CHUNKS; dz <= SCAN_CHUNKS; dz++) {
					int cx = middle.x() + dx, cz = middle.z() + dz;
					ChunkAccess chunk = level.getChunkSource().getChunkNow(cx, cz);
					if (chunk == null) {
						continue;
					}
					for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
						Identifier id = registry.getKey(e.getKey());
						if (id == null || !id.getNamespace().equals(MOD) || !id.getPath().endsWith(MONOLITH_SUFFIX)) {
							continue;
						}
						for (long ref : e.getValue()) {
							ChunkPos from = ChunkPos.unpack(ref);
							ChunkAccess startChunk = level.getChunkSource().getChunkNow(from.x(), from.z());
							if (startChunk == null) {
								continue;
							}
							StructureStart start = startChunk.getStartForStructure(e.getKey());
							if (start != null && start.isValid()) {
								found(level, start);
							}
						}
					}
				}
			}
		}
	}

	private static Monoliths.@Nullable Monolith found(ServerLevel level, StructureStart start) {
		BlockPos centre = start.getBoundingBox().getCenter();
		Monoliths.Monolith known = Monoliths.nearest(level, centre, SAME_RANGE);
		if (known != null) {
			return known;
		}
		BlockPos foot = ground(level, start.getBoundingBox());
		Element element = Element.of(level.getBiome(foot));
		Monoliths.Monolith m = new Monoliths.Monolith(foot.immutable(), element, Monoliths.AWAKE, false, Monoliths.HEART_NONE);
		Monoliths.remember(level, m);
		JaymosKingdoms.LOGGER.info("Ancient Remnants' monolith at {} carries the {} remnant", foot, element.key());
		return m;
	}

	/**
	 * The ground under one of its monoliths, which float some way over it: the lowest surface on a ring just outside the
	 * structure, under its middle. A Giant rises from ground near this height ({@link Monoliths#rise}).
	 */
	private static BlockPos ground(ServerLevel level, BoundingBox box) {
		BlockPos centre = box.getCenter();
		int reach = Math.max(box.getXSpan(), box.getZSpan()) / 2 + GROUND_MARGIN;
		int lowest = Integer.MAX_VALUE;
		for (int i = 0; i < GROUND_SAMPLES; i++) {
			double angle = Math.PI * 2.0 * i / GROUND_SAMPLES;
			BlockPos column = centre.offset((int) Math.round(Math.cos(angle) * reach), 0, (int) Math.round(Math.sin(angle) * reach));
			lowest = Math.min(lowest, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).getY());
		}
		return new BlockPos(centre.getX(), lowest, centre.getZ());
	}

	/** Whether {@code holder} is one of its monoliths (not a monument). */
	private static boolean monolith(Holder<Structure> holder) {
		return holder.unwrapKey().map(key -> key.identifier().getNamespace().equals(MOD) && key.identifier().getPath().endsWith(MONOLITH_SUFFIX))
			.orElse(false);
	}

	/** The monolith of its that has a piece at {@code pos}, remembered if it wasn't yet; null if none. */
	static Monoliths.@Nullable Monolith at(ServerLevel level, BlockPos pos) {
		if (!LOADED || level != Factions.level(level.getServer()) || !level.isLoaded(pos)) {
			return null;
		}
		StructureStart start = level.structureManager().getStructureWithPieceAt(pos, AncientRemnantsCompat::monolith);
		return start.isValid() ? found(level, start) : null;
	}

	/**
	 * Whether the Elderheart {@code heart} still has a living Giant to guard it: its monolith's Giant hasn't fallen. Its
	 * monuments' Elderhearts are never guarded.
	 */
	public static boolean guarded(ServerLevel level, Entity heart) {
		Monoliths.Monolith m = at(level, heart.blockPosition());
		return m != null && m.state() == Monoliths.AWAKE;
	}

	/**
	 * Whether {@code state} at {@code pos} is part of one of its monoliths, so only a high Tinkers tool breaks it: any
	 * block inside one of its pieces but the loose ground, plants and liquids that were there before it.
	 */
	static boolean protects(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty() || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)
			|| state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(Blocks.GRAVEL) || state.is(Blocks.SNOW_BLOCK)) {
			return false;
		}
		return at(level, pos) != null;
	}
}
