package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.DhBand;
import com.jaymospowers.power.zfighter.mixin.PangaeaChunkMapAccessor;
import com.jaymospowers.power.zfighter.pangaea.PangaeaDisk;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jspecify.annotations.Nullable;

/**
 * Puts a past day's land together again, a chunk at a time as somebody comes near ({@link PastVisits} says which day). A chunk
 * nobody had found by then is left empty. The rest is the Overworld's as it is now, wherever nothing has changed since, and the
 * copies {@link PastDays} kept wherever something has. All of it is read and laid off the server's own thread, but for what's in
 * the chests of land that's loaded in the Overworld right now ({@link #loaded}).
 */
public final class PastLand extends ChunkGenerator {
	public static final MapCodec<PastLand> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
		Codec.INT.fieldOf("slot").forGetter(g -> g.slot),
		Biome.CODEC.fieldOf("biome").forGetter(g -> g.empty)).apply(in, in.stable(PastLand::new)));

	/** What the Overworld is like now at one chunk: its sections (lowest first, from height -64), and what they hold; {@code live}: its chests are still to be asked. */
	private record Now(@Nullable LevelChunkSection[] sections, List<CompoundTag> holders, boolean live) {
	}

	/** Chunks laid from land that was loaded: which of their sections are as they are now, so want what's in the Overworld's chests. */
	private static final Map<String, boolean[]> ASK = new ConcurrentHashMap<>();

	private final int slot;
	private final Holder<Biome> empty;

	private PastLand(int slot, Holder<Biome> empty) {
		super(new FixedBiomeSource(empty));
		this.slot = slot;
		this.empty = empty;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Left for {@link #buildTerrain}. */
	@Override
	public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structures, ChunkAccess chunk) {
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
		BiomeManager manager, WorldGenRegion region, Set<Holder<Biome>> possibleBiomes) {
		long pos = chunk.getPos().pack();
		int day = PastVisits.day(this.slot);
		ServerLevel home = PastVisits.home();
		if (day == PastVisits.NONE || home == null || !PastDays.found(pos, day)) {
			return CompletableFuture.completedFuture(this.bare(chunk));
		}
		int shift = shift(home), many = chunk.getSectionsCount(), low = chunk.getMinSectionY();
		CompletableFuture<Now> as = PastAges.same(pos, day, PastDays.today()) ? now(home, chunk.getPos(), low + shift, many)
			: CompletableFuture.supplyAsync(() -> lying(home, chunk.getPos(), PastAges.land(pos, day), low + shift, many), net.minecraft.util.Util.ioPool());
		return as.thenCompose(now -> {
			// (looked for after the land as it is now was read: what changes in between is copied before it does)
			List<CompletableFuture<@Nullable PastSection>> was = new ArrayList<>(many);
			for (int i = 0; i < many; i++) {
				was.add(PastDays.stood(pos, low + i + shift, day));
			}
			return CompletableFuture.allOf(was.toArray(CompletableFuture[]::new)).thenApplyAsync(done -> {
				this.lay(chunk, now, was.stream().map(CompletableFuture::join).toList(), shift);
				return chunk;
			}, net.minecraft.util.Util.backgroundExecutor());
		}).exceptionally(e -> {
			JaymosPowers.LOGGER.error("Day {} couldn't be put together at {}", day, chunk.getPos(), e);
			return this.bare(chunk);
		});
	}

	/** How many sections higher the Overworld's own land lies in its (stacked) level than here. */
	static int shift(ServerLevel home) {
		int[] band = DhBand.of(home);
		return band == null ? 0 : (band[0] >> 4) - (-64 >> 4);
	}

	private ChunkAccess bare(ChunkAccess chunk) {
		chunk.fillBiomesFromNoise((qx, qy, qz) -> this.empty);
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
		return chunk;
	}

	private void lay(ChunkAccess chunk, Now now, List<@Nullable PastSection> was, int shift) {
		LevelChunkSection[] sections = chunk.getSections();
		boolean[] same = new boolean[sections.length];
		for (LevelChunkSection section : sections) {
			section.acquire();
		}
		try {
			for (int s = 0; s < sections.length; s++) {
				PastSection then = was.get(s);
				LevelChunkSection as = now.sections()[s], to = sections[s];
				same[s] = then == null;
				if (then != null) {
					for (int i = 0; i < PastSection.SIZE; i++) {
						BlockState state = then.blocks()[i];
						if (!state.isAir()) {
							to.setBlockState(i & 15, i >> 8, i >> 4 & 15, state, false);
						}
					}
					then.holders().forEach(tag -> hold(chunk, tag, shift));
				} else if (as != null && !as.hasOnlyAir()) {
					for (int i = 0; i < PastSection.SIZE; i++) {
						BlockState state = as.getBlockState(i & 15, i >> 8, i >> 4 & 15);
						if (!state.isAir()) {
							to.setBlockState(i & 15, i >> 8, i >> 4 & 15, state, false);
						}
					}
				}
				to.fillBiomesFromNoise((qx, qy, qz) -> as == null ? this.empty : as.getNoiseBiome(qx & 3, qy & 3, qz & 3),
					chunk.getPos().getMinBlockX() >> 2, chunk.getMinSectionY() + s << 2, chunk.getPos().getMinBlockZ() >> 2);
			}
		} finally {
			for (LevelChunkSection section : sections) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		for (CompoundTag tag : now.holders()) {
			int s = SectionPos.blockToSectionCoord(tag.getIntOr("y", 0)) - shift - chunk.getMinSectionY();
			if (s >= 0 && s < same.length && same[s]) {
				hold(chunk, tag, shift);
			}
		}
		if (now.live()) {
			ASK.put(this.key(chunk.getPos().pack()), same);
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
	}

	private static void hold(ChunkAccess chunk, CompoundTag tag, int shift) {
		CompoundTag here = tag;
		if (shift != 0) {
			here = tag.copy();
			here.putInt("y", tag.getIntOr("y", 0) - (shift << 4));
		}
		chunk.setBlockEntityNbt(here);
	}

	private String key(long chunk) {
		return this.slot + " " + chunk;
	}

	/** The Overworld's {@code many} sections from {@code low} up (counted from height 0) of one chunk, as they are now: from the level if it's loaded, else off the disk. */
	private static CompletableFuture<Now> now(ServerLevel home, ChunkPos pos, int low, int many) {
		var map = home.getChunkSource().chunkMap;
		ChunkHolder holder = ((PangaeaChunkMapAccessor) map).jaymospowers$visible().get(pos.pack());
		if (holder != null && holder.getLatestChunk() instanceof LevelChunk live) {
			LevelChunkSection[] sections = new LevelChunkSection[many];
			for (int i = 0; i < many; i++) {
				int at = live.getSectionIndexFromSectionY(low + i);
				if (at >= 0 && at < live.getSectionsCount()) {
					sections[i] = live.getSection(at).copy();
				}
			}
			return CompletableFuture.completedFuture(new Now(sections, List.of(), true));
		}
		return map.read(pos).thenApplyAsync(saved -> saved(home, saved.orElse(null), low, many), net.minecraft.util.Util.backgroundExecutor());
	}

	/** The same of a chunk of another land than the one that's there now ({@link PastAges}): it lies on the disk as it was left. */
	private static Now lying(ServerLevel home, ChunkPos pos, int land, int low, int many) {
		try {
			return saved(home, PangaeaDisk.read(home.getServer(), pos, land), low, many);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static Now saved(ServerLevel home, @Nullable CompoundTag tag, int low, int many) {
		LevelChunkSection[] sections = new LevelChunkSection[many];
		if (tag == null || !tag.getStringOr("Status", "").equals("minecraft:full")
			|| NbtUtils.getDataVersion(tag, 0) != SharedConstants.getCurrentVersion().dataVersion().version()) {
			return new Now(sections, List.of(), false);
		}
		SerializableChunkData chunk = SerializableChunkData.parse(home, PalettedContainerFactory.create(home.registryAccess()), tag);
		if (chunk == null) {
			return new Now(sections, List.of(), false);
		}
		for (SerializableChunkData.SectionData part : chunk.sectionData()) {
			if (part.y() >= low && part.y() < low + many) {
				sections[part.y() - low] = part.chunkSection();
			}
		}
		return new Now(sections, chunk.blockEntities(), false);
	}

	static void forget(int slot) {
		ASK.keySet().removeIf(key -> key.startsWith(slot + " "));
	}

	/** {@code chunk} of a past day has come to life: its chests get what the Overworld's hold now, where nothing has changed since; and none is left without its insides. */
	static void loaded(int slot, ServerLevel home, LevelChunk chunk) {
		boolean[] same = ASK.remove(slot + " " + chunk.getPos().pack());
		int shift = shift(home);
		LevelChunk live = same == null ? null : home.getChunkSource().getChunkNow(chunk.getPos().x(), chunk.getPos().z());
		for (int s = 0; s < chunk.getSectionsCount(); s++) {
			LevelChunkSection section = chunk.getSection(s);
			if (section.hasOnlyAir() || !section.maybeHas(BlockState::hasBlockEntity)) {
				continue;
			}
			int base = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(s));
			for (int i = 0; i < PastSection.SIZE; i++) {
				BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
				if (!state.hasBlockEntity()) {
					continue;
				}
				BlockPos at = new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), base + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15));
				BlockEntity now = live == null || !same[s] ? null : live.getBlockEntities().get(at.above(shift << 4));
				if (now != null) {
					BlockEntity then = BlockEntity.loadStatic(at, state, now.saveWithFullMetadata(home.registryAccess()), home.registryAccess());
					if (then != null) {
						chunk.addAndRegisterBlockEntity(then);
					}
				} else {
					// (asked for, it's made if it isn't there)
					chunk.getBlockEntity(at, LevelChunk.EntityCreationType.IMMEDIATE);
				}
			}
		}
	}

	// ---------------------------------------------------------------- nothing grows, nothing's built, nobody's put there

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState randomState, long seed) {
		return ChunkGeneratorStructureState.createForFlat(randomState, seed, this.getOrigin(randomState), this.getBiomeSource(), Stream.empty());
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getSeaLevel() {
		return 63;
	}

	@Override
	public int getMinY() {
		return -64;
	}

	@Override
	public int getGenDepth() {
		return 384;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState randomState) {
		return heights.getMinY();
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState randomState) {
		BlockState[] column = new BlockState[heights.getHeight()];
		Arrays.fill(column, Blocks.AIR.defaultBlockState());
		return new NoiseColumn(heights.getMinY(), column);
	}

	@Override
	public void addDebugScreenInfo(List<String> lines, RandomState randomState, BlockPos pos, SamplerContext context) {
		lines.add("Day " + PastVisits.day(this.slot));
	}
}
