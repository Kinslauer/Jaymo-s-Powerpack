package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.mojang.serialization.MapCodec;
import com.jaymoskingdoms.spirits.SpiritVoice;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.HangingMossBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jspecify.annotations.Nullable;

/**
 * The Devil's Palm and the Devil's Hole (Jung's idea from his forum post of 2026-10-26, a desert place where monsters come
 * thicker; Andy's picks of 2026-12-17; Lore.md "The Devil's Hole and the Devil's Palm").
 * <p>
 * <b>The story.</b> Somewhere in the deserts the ground has fallen in over a deep, warm spring: a narrow limestone throat
 * going down to still water, with one lit shelf of rock just under the surface. Palms grew round it once, the only shade for
 * days; they died where they stood and nobody cut them, because nobody stays. The desert folk call the ring the Devil's
 * Palm. They left a little shrine by it, a basin and candles, and stopped tending it long ago: the basin is dry and the
 * candles are cold. Bones lie half under the sand, of the things that came to drink at night and met what comes through
 * there. The world is worn thin in that place, and too much comes through it after dark ({@link #again}: twice the night's
 * monster spawns within {@link #NIGHT_REACH} blocks of the pool).
 * <p>
 * <b>Where</b> ({@link Layout}, Andy's picks p3, p4, r1, r5). One per region of {@link #REGION} by {@link #REGION}
 * spread cells (the structure set's spacing, 32 chunks: about 3000 blocks a side), in the region's deserts, and at least
 * {@link #APART} blocks from any other. Only the first, the one nearest the world's middle (where spawn is), holds the
 * living pool, the Devil's Hole, where the pupfish live ({@link DevilsHole}); every other Palm's hole is dry, with sand
 * and bones where the water stood. Every Palm draws the night's monsters (pick r4). Being an ordinary random-spread
 * structure, {@code /locate} and our {@link com.jaymoskingdoms.Scout} find it; desert folk point the way to it in their
 * rumours ({@link #hint}).
 * <p>
 * <b>The build</b> is one piece laid out when the start is found (heights from the generator, so every chunk agrees):
 * the funnel and shaft ({@link #HOLE_RADIUS}, water {@link #WATER_DOWN} under the rim, {@link #DEPTH} deep, the shelf a
 * block under the water on one side), a ring of {@link #PALMS_MIN} to {@link #PALMS_MAX} dead palms (bent pale-oak trunks,
 * stripped arms with grey hanging moss for the dead fronds; they never grow), bone blocks half buried, and the dry shrine.
 * Palette: calcite and tuff (limestone) in the hole, sandstone above, pale oak for the palms. Nothing is lit: the dark is
 * the point.
 */
public final class DevilsPalm extends Structure {
	// ---- tuning ----
	/** A region is this many spread cells a side; one Palm at most in each. */
	static final int REGION = 6;
	/** The funnel's radius at the rim, and the shaft's under the water (blocks). */
	static final float HOLE_RADIUS = 4.2F, SHAFT_RADIUS = 2.8F;
	/** The limestone wall round the hole (blocks thick). */
	static final int WALL = 2;
	/** How far under the rim the water stands, and how deep it goes under that. */
	static final int WATER_DOWN = 8, DEPTH = 12;
	/** A dry hole's floor lies this far under where the water would stand. */
	static final int DRY_DOWN = 3;
	/** The ring of dead palms: how many, and how far out from the hole's middle (blocks). */
	static final int PALMS_MIN = 6, PALMS_MAX = 8, RING_NEAR = 9, RING_FAR = 13;
	/** A palm's trunk height (blocks). */
	static final int TRUNK_MIN = 6, TRUNK_MAX = 9;
	/** Bones half under the sand, and how far out they lie. */
	static final int BONES_MIN = 4, BONES_MAX = 7, BONES_FAR = 15;
	/** How far from the hole's middle the shrine stands. */
	static final int SHRINE_AT = 17;
	/** Night monsters come twice as thick this near the pool (blocks); the piece's box reaches this far so every chunk in it knows. */
	public static final int NIGHT_REACH = 48;
	/** Two Palms stand at least this far apart (blocks); the first is looked for this many rings of regions out. */
	static final int APART = 3000, FIRST_RINGS = 40;
	/** The most the rim's ground may fall below the sea before the hole won't fit there. */
	static final int RIM_OVER_SEA = 2;
	/** Rumours: the chance a desert teller's rumour is the Palm, how far it's looked for (rings of the spread), and how many lines there are. */
	static final float HINT_CHANCE = 0.35F;
	static final int HINT_RINGS = 6, HINT_LINES = 3;

	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, JaymosKingdoms.id("devils_palm"));
	public static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET, JaymosKingdoms.id("devils_palm"));
	/** {@code #jaymoskingdoms:devils_palm}, for the rumour search. */
	public static final TagKey<Structure> TAG = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("devils_palm"));
	/** The deserts it stands in ({@code #jaymoskingdoms:has_structure/devils_palm}): a teller standing in one is desert folk. */
	public static final TagKey<Biome> DESERTS = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_structure/devils_palm"));

	public static final MapCodec<DevilsPalm> CODEC = simpleCodec(DevilsPalm::new);
	public static StructureType<DevilsPalm> TYPE;
	public static StructurePieceType PIECE;

	public DevilsPalm(StructureSettings settings) {
		super(settings);
	}

	public static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("devils_palm"), () -> CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("devils_palm"), (StructurePieceType.ContextlessType) Piece::new);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % VISIT_EVERY == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					if (!Loaded.under(player)) {
						continue;
					}
					visit(player);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			VISITED.clear();
			POOLS.clear();
		});
		DevilsHole.register();
	}

	// ---- the spirit's word ----

	/** How often players are looked at (ticks); how near the pool the spirit speaks, and how far off before it may again (blocks). */
	static final int VISIT_EVERY = 40, SPEAK_NEAR = 24, LEAVE_FAR = 96;
	/** The pool each player's spirit last spoke of, until they leave it. */
	private static final Map<UUID, BlockPos> VISITED = new HashMap<>();

	/**
	 * (Andy's pick f5) A mana spirit says one line of the place ({@code spirit.jaymoskingdoms.<id>.devils_palm.<n>}) when its
	 * keeper first comes near the pool; not again until they've gone well away and come back.
	 */
	static void visit(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
			return;
		}
		UUID id = player.getUUID();
		BlockPos spoken = VISITED.get(id);
		if (spoken != null) {
			if (horizontal(spoken, player.blockPosition()) > (long) LEAVE_FAR * LEAVE_FAR) {
				VISITED.remove(id);
			} else {
				return;
			}
		}
		if (!level.hasChunkAt(player.blockPosition())) {
			return;
		}
		BlockPos pool = near(level, level.getChunkAt(player.blockPosition()));
		if (pool != null && horizontal(pool, player.blockPosition()) <= (long) SPEAK_NEAR * SPEAK_NEAR
			&& SpiritVoice.say(player, "devils_palm")) {
			VISITED.put(id, pool);
		}
	}

	private static long horizontal(BlockPos a, BlockPos b) {
		long dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	@Override
	public StructureType<?> type() {
		return TYPE;
	}

	// ---- where ----

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		Layout layout = Layout.of(context);
		if (layout == null) {
			return Optional.empty();
		}
		ChunkPos here = context.chunkPos();
		long region = layout.regionOf(here);
		Candidate candidate = layout.candidate(region);
		if (candidate == null || !candidate.chunk().equals(here) || !layout.standing(region)) {
			return Optional.empty();
		}
		boolean living = here.equals(layout.first());
		int cx = here.getMiddleBlockX(), cz = here.getMiddleBlockZ();
		int rim = candidate.rim();
		RandomSource random = context.random();
		long seed = random.nextLong();
		int turn = random.nextInt(4);
		// the ring of palms, leaving a gap where the shrine stands
		double shrineAngle = random.nextDouble() * Math.PI * 2.0;
		int count = PALMS_MIN + random.nextInt(PALMS_MAX - PALMS_MIN + 1);
		List<BlockPos> palms = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			double a = shrineAngle + Math.PI * 2.0 * (i + 0.5) / count + (random.nextDouble() - 0.5) * 0.35;
			double r = RING_NEAR + random.nextDouble() * (RING_FAR - RING_NEAR);
			int x = cx + (int) Math.round(Math.cos(a) * r), z = cz + (int) Math.round(Math.sin(a) * r);
			palms.add(new BlockPos(x, layout.ground(x, z), z));
		}
		List<BlockPos> bones = new ArrayList<>();
		int boneCount = BONES_MIN + random.nextInt(BONES_MAX - BONES_MIN + 1);
		for (int i = 0; i < boneCount; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double r = HOLE_RADIUS + WALL + 1.5 + random.nextDouble() * (BONES_FAR - HOLE_RADIUS - WALL - 1.5);
			int x = cx + (int) Math.round(Math.cos(a) * r), z = cz + (int) Math.round(Math.sin(a) * r);
			bones.add(new BlockPos(x, layout.ground(x, z), z));
		}
		int sx = cx + (int) Math.round(Math.cos(shrineAngle) * SHRINE_AT), sz = cz + (int) Math.round(Math.sin(shrineAngle) * SHRINE_AT);
		BlockPos shrine = new BlockPos(sx, layout.ground(sx, sz), sz);
		int low = rim - WATER_DOWN - DEPTH - 2, high = rim;
		for (BlockPos p : palms) {
			high = Math.max(high, p.getY() + TRUNK_MAX + 3);
			low = Math.min(low, p.getY() - 2);
		}
		for (BlockPos p : bones) {
			low = Math.min(low, p.getY() - 2);
		}
		high = Math.max(high, shrine.getY() + 4);
		low = Math.min(low, shrine.getY() - 2);
		BlockPos middle = new BlockPos(cx, rim, cz);
		BoundingBox box = new BoundingBox(cx - NIGHT_REACH, low, cz - NIGHT_REACH, cx + NIGHT_REACH, high, cz + NIGHT_REACH);
		Piece piece = new Piece(middle, turn, seed, living, palms, bones, shrine, box);
		return Optional.of(new GenerationStub(middle, builder -> builder.addPiece(piece)));
	}

	/** One region's Palm, if it has one: its chunk, its draw ({@link #hash}), and where the rim of its hole stands. */
	record Candidate(ChunkPos chunk, long hash, int rim) {
	}

	/**
	 * Where the Palms are, worked out from the seed and the ground's own generator without making any chunk: the same
	 * answers whether a chunk is being made ({@link #of(GenerationContext)}) or the running game asks
	 * ({@link #of(ServerLevel)}, the Overworld's band in a stacked world). Answers are kept per seed and generator.
	 * <ul>
	 * <li>A region ({@link #REGION} by {@link #REGION} spread cells, about 3000 blocks) draws among its cells whose start
	 * chunk lies in a desert and whose ground takes a hole there ({@link #rim}); the lowest {@link #hash} wins
	 * ({@link #candidate}).</li>
	 * <li>A region's Palm stands unless a neighbouring region's lies nearer than {@link #APART} blocks and drew lower
	 * ({@link #standing}): at least 3000 blocks between any two (Andy's pick r5).</li>
	 * <li>The first Palm is the standing one nearest the world's middle, where spawn is ({@link #first}): only it has the
	 * living pool and the pupfish; the others are dry holes (Andy's pick r1).</li>
	 * </ul>
	 */
	static final class Layout {
		private static final Map<Key, Layout> KEPT = new ConcurrentHashMap<>();

		private record Key(long seed, ChunkGenerator generator) {
		}

		final long seed;
		final RandomSpreadStructurePlacement spread;
		final net.minecraft.world.level.biome.BiomeResolver biomes;
		final ChunkGenerator generator;
		final net.minecraft.world.level.levelgen.RandomState randomState;
		final net.minecraft.world.level.LevelHeightAccessor heights;
		private final Map<Long, Optional<Candidate>> candidates = new ConcurrentHashMap<>();
		private final Map<Long, Boolean> standing = new ConcurrentHashMap<>();
		private volatile @Nullable Optional<ChunkPos> first;

		private Layout(long seed, RandomSpreadStructurePlacement spread, net.minecraft.world.level.biome.BiomeResolver biomes, ChunkGenerator generator,
				net.minecraft.world.level.levelgen.RandomState randomState, net.minecraft.world.level.LevelHeightAccessor heights) {
			this.seed = seed;
			this.spread = spread;
			this.biomes = biomes;
			this.generator = generator;
			this.randomState = randomState;
			this.heights = heights;
		}

		static @Nullable Layout of(GenerationContext context) {
			return of(context.registryAccess(), context.seed(), context.chunkGenerator(), context.randomState(), context.heightAccessor());
		}

		/** The layout of the Palms in this level's Overworld ground (its band, in a stacked world). */
		static @Nullable Layout of(ServerLevel level) {
			com.jaymoskingdoms.Stacked.Ground ground = com.jaymoskingdoms.Stacked.overworldGround(level);
			return of(level.registryAccess(), ground.structures().getLevelSeed(), ground.generator(), ground.randomState(), ground.heights());
		}

		private static @Nullable Layout of(net.minecraft.core.RegistryAccess registries, long seed, ChunkGenerator generator,
				net.minecraft.world.level.levelgen.RandomState randomState, net.minecraft.world.level.LevelHeightAccessor heights) {
			Optional<Holder.Reference<StructureSet>> set = registries.lookupOrThrow(Registries.STRUCTURE_SET).get(SET);
			if (set.isEmpty() || !(set.get().value().placement() instanceof RandomSpreadStructurePlacement spread)) {
				return null;
			}
			return KEPT.computeIfAbsent(new Key(seed, generator),
				k -> new Layout(seed, spread, generator.getBiomeSource().createResolver(randomState.createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED)), generator, randomState, heights));
		}

		int sea() {
			return this.generator.getSeaLevel();
		}

		int ground(int x, int z) {
			return this.generator.getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, this.heights, this.randomState);
		}

		/** A region's key, from one of its chunks. */
		long regionOf(ChunkPos chunk) {
			int spacing = this.spread.spacing();
			return ChunkPos.pack(Math.floorDiv(Math.floorDiv(chunk.x(), spacing), REGION), Math.floorDiv(Math.floorDiv(chunk.z(), spacing), REGION));
		}

		/**
		 * Where a hole fits at this chunk: the rim stands at the lowest ground round it (so the funnel never opens in the air
		 * on a dune's side), at least {@link #RIM_OVER_SEA} over the sea and with room under it; else none
		 * ({@link Integer#MIN_VALUE}).
		 */
		int rim(ChunkPos chunk) {
			int cx = chunk.getMiddleBlockX(), cz = chunk.getMiddleBlockZ();
			int rim = this.ground(cx, cz);
			for (int i = 0; i < 8; i++) {
				double a = i * Math.PI / 4.0;
				rim = Math.min(rim, this.ground(cx + (int) Math.round(Math.cos(a) * (HOLE_RADIUS + WALL)), cz + (int) Math.round(Math.sin(a) * (HOLE_RADIUS + WALL))));
			}
			if (rim < this.sea() + RIM_OVER_SEA || rim - WATER_DOWN - DEPTH - 2 < this.heights.getMinY() + 4) {
				return Integer.MIN_VALUE;
			}
			return rim;
		}

		/** This region's Palm before spacing: the lowest draw among its desert cells that take a hole. */
		@Nullable Candidate candidate(long region) {
			return this.candidates.computeIfAbsent(region, r -> Optional.ofNullable(this.draw(ChunkPos.getX(r), ChunkPos.getZ(r)))).orElse(null);
		}

		private @Nullable Candidate draw(int rx, int rz) {
			int spacing = this.spread.spacing();
			int sampleY = QuartPos.fromBlock(this.sea() + 8);
			List<Candidate> deserts = new ArrayList<>();
			for (int i = 0; i < REGION; i++) {
				for (int j = 0; j < REGION; j++) {
					int x = rx * REGION + i, z = rz * REGION + j;
					ChunkPos chunk = this.spread.getPotentialStructureChunk(this.seed, x * spacing, z * spacing);
					Holder<Biome> biome = this.biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), sampleY, QuartPos.fromBlock(chunk.getMiddleBlockZ()));
					if (biome.is(DESERTS)) {
						deserts.add(new Candidate(chunk, hash(this.seed, x, z), 0));
					}
				}
			}
			deserts.sort(java.util.Comparator.comparingLong(Candidate::hash));
			for (Candidate c : deserts) {
				int rim = this.rim(c.chunk());
				// (the game checks the biome where the hole's middle stands, at the rim: it must be desert there too)
				if (rim != Integer.MIN_VALUE && this.biomes.getNoiseBiome(QuartPos.fromBlock(c.chunk().getMiddleBlockX()), QuartPos.fromBlock(rim),
					QuartPos.fromBlock(c.chunk().getMiddleBlockZ())).is(DESERTS)) {
					return new Candidate(c.chunk(), c.hash(), rim);
				}
			}
			return null;
		}

		/** Whether this region's Palm stands: none in a neighbouring region within {@link #APART} blocks drew lower. */
		boolean standing(long region) {
			return this.standing.computeIfAbsent(region, r -> {
				Candidate c = this.candidate(r);
				if (c == null) {
					return false;
				}
				int rx = ChunkPos.getX(r), rz = ChunkPos.getZ(r);
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dz == 0) {
							continue;
						}
						Candidate other = this.candidate(ChunkPos.pack(rx + dx, rz + dz));
						if (other != null && other.hash() < c.hash() && apart(c.chunk(), other.chunk()) < (long) APART * APART) {
							return false;
						}
					}
				}
				return true;
			});
		}

		/**
		 * The first Palm: the standing one nearest the world's middle, looked for ring by ring of regions out to
		 * {@link #FIRST_RINGS}; none if no desert is that near. Worked out once and kept.
		 */
		@Nullable ChunkPos first() {
			Optional<ChunkPos> known = this.first;
			if (known == null) {
				synchronized (this) {
					known = this.first;
					if (known == null) {
						known = Optional.ofNullable(this.findFirst());
						this.first = known;
					}
				}
			}
			return known.orElse(null);
		}

		private @Nullable ChunkPos findFirst() {
			long regionBlocks = (long) REGION * this.spread.spacing() * 16L;
			ChunkPos best = null;
			long bestDistance = Long.MAX_VALUE;
			for (int ring = 0; ring <= FIRST_RINGS; ring++) {
				for (int rx = -ring; rx <= ring; rx++) {
					for (int rz = -ring; rz <= ring; rz++) {
						if (Math.max(Math.abs(rx), Math.abs(rz)) != ring) {
							continue;
						}
						long region = ChunkPos.pack(rx, rz);
						Candidate c = this.candidate(region);
						if (c == null || !this.standing(region)) {
							continue;
						}
						long d = apart(c.chunk(), new ChunkPos(0, 0));
						if (d < bestDistance) {
							bestDistance = d;
							best = c.chunk();
						}
					}
				}
				// every region of the next ring lies at least this ring's width away from the middle
				if (best != null && Math.sqrt(bestDistance) <= ring * regionBlocks) {
					break;
				}
			}
			return best;
		}

		private static long apart(ChunkPos a, ChunkPos b) {
			long dx = a.getMiddleBlockX() - b.getMiddleBlockX(), dz = a.getMiddleBlockZ() - b.getMiddleBlockZ();
			return dx * dx + dz * dz;
		}
	}

	private static long hash(long seed, int x, int z) {
		long h = seed ^ 0x6465766C70616CL ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		return h & Long.MAX_VALUE;
	}

	// ---- the living pool, in the running game ----

	/** The living pool's place in the level: the hole's middle at the rim, and its water's top block. */
	public record Pool(BlockPos middle, int waterTop) {
		/** Whether {@code pos} is in the pool's water (or just over it), by place only. */
		public boolean holds(BlockPos pos) {
			long dx = pos.getX() - this.middle.getX(), dz = pos.getZ() - this.middle.getZ();
			return dx * dx + dz * dz <= (long) Math.ceil((HOLE_RADIUS + 1.0F) * (HOLE_RADIUS + 1.0F)) && pos.getY() <= this.waterTop + 1
				&& pos.getY() >= this.waterTop - DEPTH;
		}

		/** Whether {@code pos} is in or by the hole: its throat, walls and rim. */
		public boolean around(BlockPos pos) {
			long dx = pos.getX() - this.middle.getX(), dz = pos.getZ() - this.middle.getZ();
			float r = HOLE_RADIUS + WALL + 1.5F;
			return dx * dx + dz * dz <= (long) Math.ceil(r * r) && pos.getY() <= this.middle.getY() + 2 && pos.getY() >= this.waterTop - DEPTH - 1;
		}
	}

	/** Each Overworld's living pool, worked out off the main thread (empty: there is none; absent: not known yet). */
	private static final Map<ServerLevel, java.util.concurrent.CompletableFuture<Optional<Pool>>> POOLS =
		java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	/**
	 * The living pool of this Overworld (the first Palm's), or null: not known yet (it's being worked out, which can take a
	 * few seconds the first time), or there is no desert near enough for one. {@link #poolKnown} tells the two apart.
	 */
	public static @Nullable Pool pool(ServerLevel level) {
		var future = POOLS.computeIfAbsent(level, l -> java.util.concurrent.CompletableFuture.supplyAsync(() -> findPool(l), net.minecraft.util.Util.backgroundExecutor()));
		return future.isDone() && !future.isCompletedExceptionally() ? future.join().orElse(null) : null;
	}

	/** Whether {@link #pool} has its answer (a pool, or none). */
	public static boolean poolKnown(ServerLevel level) {
		var future = POOLS.get(level);
		return future != null && future.isDone();
	}

	private static Optional<Pool> findPool(ServerLevel level) {
		try {
			Layout layout = Layout.of(level);
			ChunkPos first = layout == null ? null : layout.first();
			if (first == null) {
				JaymosKingdoms.LOGGER.info("No Devil's Palm within {} regions of the world's middle: no living pool", FIRST_RINGS);
				return Optional.empty();
			}
			int rim = layout.candidate(layout.regionOf(first)).rim() + com.jaymoskingdoms.Stacked.overworldGround(level).shift();
			BlockPos middle = new BlockPos(first.getMiddleBlockX(), rim, first.getMiddleBlockZ());
			JaymosKingdoms.LOGGER.info("The Devil's Hole (the living pool) is at {}", middle);
			return Optional.of(new Pool(middle, rim - WATER_DOWN));
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't work out where the Devil's Hole is", e);
			return Optional.empty();
		}
	}

	// ---- the night ----

	private static boolean againRunning;
	private static @Nullable ServerLevel structureLevel;
	private static @Nullable Structure structure;

	/**
	 * (From {@code mixin/fifth/DevilsPalmSpawnMixin}, after a chunk's monster spawning) At night, a chunk within
	 * {@link #NIGHT_REACH} blocks of a Palm's pool spawns its monsters a second time: twice the tries, so about twice the
	 * monsters, still under the usual caps and rules (whatever already spawns in that desert at night, nothing new).
	 */
	public static void again(MobCategory category, ServerLevel level, LevelChunk chunk, NaturalSpawner.SpawnPredicate filter,
			NaturalSpawner.AfterSpawnCallback callback) {
		if (againRunning || category != MobCategory.MONSTER || !night(level) || near(level, chunk) == null) {
			return;
		}
		againRunning = true;
		try {
			NaturalSpawner.spawnCategoryForChunk(category, level, chunk, filter, callback);
		} finally {
			againRunning = false;
		}
	}

	/** The pool of a Palm within {@link #NIGHT_REACH} blocks of this chunk's middle, or null. */
	static @Nullable BlockPos near(ServerLevel level, LevelChunk chunk) {
		Structure palm = structure(level);
		if (palm == null) {
			return null;
		}
		var references = chunk.getReferencesForStructure(palm);
		if (references.isEmpty()) {
			return null;
		}
		int mx = chunk.getPos().getMiddleBlockX(), mz = chunk.getPos().getMiddleBlockZ();
		for (StructureStart start : level.structureManager().startsForStructure(chunk.getPos().x(), chunk.getPos().z(), palm)) {
			if (start.isValid() && !start.getPieces().isEmpty() && start.getPieces().getFirst() instanceof Piece piece) {
				long dx = piece.middle.getX() - mx, dz = piece.middle.getZ() - mz;
				if (dx * dx + dz * dz <= (long) (NIGHT_REACH + 8) * (NIGHT_REACH + 8)) {
					return piece.middle;
				}
			}
		}
		return null;
	}

	private static @Nullable Structure structure(ServerLevel level) {
		if (structureLevel != level) {
			structureLevel = level;
			structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(KEY);
		}
		return structure;
	}

	/** Night by the Overworld's clock (dusk to dawn), whatever the weather. */
	public static boolean night(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t >= 12500L && t < 23500L;
	}

	// ---- the rumour ----

	/**
	 * A desert teller's rumour (from {@code Rumours}): someone standing in a desert now and then speaks of the Palm, where
	 * it is roughly, instead of treasure. Null when they aren't in a desert, the chance didn't fall, or none is near.
	 */
	public static @Nullable Component hint(ServerLevel level, Entity teller, BlockPos[] where) {
		if (level.getRandom().nextFloat() >= HINT_CHANCE || !level.getBiome(teller.blockPosition()).is(DESERTS)) {
			return null;
		}
		BlockPos at = com.jaymoskingdoms.Scout.nearest(level, TAG, teller.blockPosition(), HINT_RINGS);
		if (at == null) {
			return null;
		}
		where[0] = at;
		return Component.translatable("rumour.jaymoskingdoms.devils_palm." + level.getRandom().nextInt(HINT_LINES),
			com.jaymoskingdoms.Rumours.words(teller.position(), at));
	}

	// ---- the piece ----

	/** A hash of a place and a salt as a number in [0, 1): the same whichever chunk asks. */
	static float noise(long seed, int x, int y, int z, int salt) {
		long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L) ^ (salt * 0x27D4EB2F165667C5L);
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		h *= 0xC4CEB9FE1A85EC53L;
		h ^= h >>> 33;
		return (h >>> 40) / (float) (1L << 24);
	}

	public static final class Piece extends StructurePiece {
		/** The hole's middle at the rim. */
		BlockPos middle;
		final int turn;
		final long seed;
		/** The first Palm's hole holds the living warm pool; every other is dry, with bones in it. */
		final boolean living;
		List<BlockPos> palms, bones;
		BlockPos shrine;

		Piece(BlockPos middle, int turn, long seed, boolean living, List<BlockPos> palms, List<BlockPos> bones, BlockPos shrine, BoundingBox box) {
			super(PIECE, 0, box);
			this.middle = middle;
			this.turn = turn;
			this.seed = seed;
			this.living = living;
			this.palms = palms;
			this.bones = bones;
			this.shrine = shrine;
		}

		Piece(CompoundTag tag) {
			super(PIECE, tag);
			this.middle = BlockPos.of(tag.getLongOr("middle", 0L));
			this.turn = tag.getIntOr("turn", 0);
			this.seed = tag.getLongOr("seed", 0L);
			this.living = tag.getBooleanOr("living", false);
			this.palms = positions(tag, "palms");
			this.bones = positions(tag, "bones");
			this.shrine = BlockPos.of(tag.getLongOr("shrine", 0L));
		}

		private static List<BlockPos> positions(CompoundTag tag, String key) {
			List<BlockPos> out = new ArrayList<>();
			tag.getLongArray(key).ifPresent(all -> {
				for (long l : all) {
					out.add(BlockPos.of(l));
				}
			});
			return out;
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putLong("middle", this.middle.asLong());
			tag.putInt("turn", this.turn);
			tag.putLong("seed", this.seed);
			tag.putBoolean("living", this.living);
			tag.putLongArray("palms", this.palms.stream().mapToLong(BlockPos::asLong).toArray());
			tag.putLongArray("bones", this.bones.stream().mapToLong(BlockPos::asLong).toArray());
			tag.putLong("shrine", this.shrine.asLong());
		}

		/**
		 * Moves every place with the box: a stacked world (One Dimension) lifts a band's starts into the level's heights and
		 * lowers them again to build, so the places must move with it.
		 */
		@Override
		public void move(int dx, int dy, int dz) {
			super.move(dx, dy, dz);
			this.middle = this.middle.offset(dx, dy, dz);
			this.palms = this.palms.stream().map(p -> p.offset(dx, dy, dz)).toList();
			this.bones = this.bones.stream().map(p -> p.offset(dx, dy, dz)).toList();
			this.shrine = this.shrine.offset(dx, dy, dz);
		}

		/** The hole's middle at the rim. */
		public BlockPos middle() {
			return this.middle;
		}

		/** The water's top block (the shelf is a block under it). */
		public int waterTop() {
			return this.middle.getY() - WATER_DOWN;
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box,
				ChunkPos chunk, BlockPos reference) {
			Build b = new Build(level, box, this);
			b.hole();
			for (int i = 0; i < this.palms.size(); i++) {
				b.palm(this.palms.get(i), i);
			}
			for (int i = 0; i < this.bones.size(); i++) {
				b.bone(this.bones.get(i), i);
			}
			b.shrine();
		}
	}

	/** One chunk's share of a Palm: every block placed only inside that chunk's box. */
	static final class Build {
		final WorldGenLevel level;
		final BoundingBox box;
		final Piece piece;
		final long seed;

		Build(WorldGenLevel level, BoundingBox box, Piece piece) {
			this.level = level;
			this.box = box;
			this.piece = piece;
			this.seed = piece.seed;
		}

		void set(int x, int y, int z, BlockState state) {
			BlockPos at = new BlockPos(x, y, z);
			if (this.box.isInside(at) && !this.level.getBlockState(at).is(Blocks.BEDROCK)) {
				this.level.setBlock(at, state, 2);
			}
		}

		/** Only into air or what grows (sand plants, snow): a palm or bone never cuts into the ground or another palm. */
		void soft(int x, int y, int z, BlockState state) {
			BlockPos at = new BlockPos(x, y, z);
			if (this.box.isInside(at)) {
				BlockState was = this.level.getBlockState(at);
				if (was.isAir() || was.canBeReplaced()) {
					this.level.setBlock(at, state, 2);
				}
			}
		}

		/** The limestone of the hole: calcite, with tuff here and there; sandstone near the top so it meets the desert. */
		BlockState stone(int x, int y, int z, int rim) {
			float n = noise(this.seed, x, y, z, 3);
			if (y >= rim - 1) {
				return n < 0.5F ? Blocks.SANDSTONE.defaultBlockState() : Blocks.SMOOTH_SANDSTONE.defaultBlockState();
			}
			return n < 0.22F ? Blocks.TUFF.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
		}

		void hole() {
			int mx = this.piece.middle.getX(), mz = this.piece.middle.getZ(), rim = this.piece.middle.getY();
			int water = this.piece.waterTop(), floor = water - DEPTH;
			// (a dry hole's floor: a few blocks under where the water stood)
			int dryFloor = water - DRY_DOWN;
			int reach = (int) Math.ceil(HOLE_RADIUS) + WALL + 1;
			// the shelf lies on one side, along the turn
			Direction side = Direction.from2DDataValue(this.piece.turn);
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					int x = mx + dx, z = mz + dz;
					float wobble = (noise(this.seed, x, 0, z, 1) - 0.5F) * 0.9F;
					double d = Math.sqrt(dx * dx + dz * dz) + wobble;
					// along the shelf's side the throat stands a block wider, so the shelf has room under the light
					double toward = dx * side.getStepX() + dz * side.getStepZ();
					for (int y = rim + 3; y >= floor - 1; y--) {
						double r = y > water ? HOLE_RADIUS - (rim - y) * (HOLE_RADIUS - SHAFT_RADIUS - 0.4) / WATER_DOWN : SHAFT_RADIUS;
						if (y > water && toward > 0.5) {
							r += 0.6;
						}
						if (y == floor - 1 || (y == floor && d <= r)) {
							this.set(x, y, z, this.stone(x, y, z, rim));
						} else if (d <= r && !this.piece.living && y <= dryFloor) {
							// a dry hole: the spring is gone; sand and bones lie where the water stood, rock under them
							if (y == dryFloor) {
								float n = noise(this.seed, x, y, z, 5);
								this.set(x, y, z, n < 0.22F ? Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, n < 0.11F ? Direction.Axis.X : Direction.Axis.Z)
									: n < 0.4F ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.SAND.defaultBlockState());
							} else {
								this.set(x, y, z, this.stone(x, y, z, rim));
							}
						} else if (d <= r) {
							if (y > water || !this.piece.living) {
								this.set(x, y, z, Blocks.AIR.defaultBlockState());
							} else if (y == water - 1 && toward >= r - 1.6 && Math.abs(dx * side.getStepZ() - dz * side.getStepX()) <= 1.5) {
								// the shelf: a ledge of rock a block under the water, where the light reaches
								this.set(x, y, z, Blocks.CALCITE.defaultBlockState());
							} else {
								this.set(x, y, z, Blocks.WATER.defaultBlockState());
							}
						} else if (d <= r + WALL && y <= rim) {
							this.set(x, y, z, this.stone(x, y, z, rim));
						}
					}
				}
			}
		}

		/** A dead palm: a bent grey trunk leaning outward, a crown of stripped arms with grey moss hanging from their ends. */
		void palm(BlockPos base, int index) {
			int mx = this.piece.middle.getX(), mz = this.piece.middle.getZ();
			int salt = 100 + index * 7;
			int height = TRUNK_MIN + (int) (noise(this.seed, index, 0, 0, salt) * (TRUNK_MAX - TRUNK_MIN + 1));
			// lean away from the hole, one block over every few blocks up
			int ox = base.getX() - mx, oz = base.getZ() - mz;
			Direction lean = Math.abs(ox) >= Math.abs(oz) ? (ox >= 0 ? Direction.EAST : Direction.WEST) : (oz >= 0 ? Direction.SOUTH : Direction.NORTH);
			int bendEvery = 3 + (int) (noise(this.seed, index, 1, 0, salt) * 2);
			int x = base.getX(), z = base.getZ(), y = base.getY();
			// a footing: the sand under the trunk packed hard
			this.set(x, y - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
			BlockState log = Blocks.PALE_OAK_LOG.defaultBlockState();
			for (int i = 0; i < height; i++) {
				this.soft(x, y + i, z, log);
				if (i > 1 && i % bendEvery == 0 && i < height - 1) {
					x += lean.getStepX();
					z += lean.getStepZ();
					this.soft(x, y + i, z, log);
				}
			}
			int top = y + height;
			this.soft(x, top, z, Blocks.DEAD_BUSH.defaultBlockState());
			// the crown: four or five dead fronds, each two blocks out, drooping, grey moss hanging from the end
			Direction[] ways = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
			for (Direction way : ways) {
				if (noise(this.seed, index, 2, way.get2DDataValue(), salt) < 0.15F) {
					continue;
				}
				BlockState arm = Blocks.STRIPPED_PALE_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, way.getAxis());
				int ax = x + way.getStepX(), az = z + way.getStepZ();
				this.soft(ax, top - 1, az, arm);
				int bx = ax + way.getStepX(), bz = az + way.getStepZ();
				this.soft(bx, top - 2, bz, arm);
				boolean longer = noise(this.seed, index, 3, way.get2DDataValue(), salt) < 0.5F;
				if (longer) {
					this.soft(bx, top - 3, bz, Blocks.PALE_HANGING_MOSS.defaultBlockState().setValue(HangingMossBlock.TIP, false));
					this.soft(bx, top - 4, bz, Blocks.PALE_HANGING_MOSS.defaultBlockState().setValue(HangingMossBlock.TIP, true));
				} else {
					this.soft(bx, top - 3, bz, Blocks.PALE_HANGING_MOSS.defaultBlockState().setValue(HangingMossBlock.TIP, true));
				}
			}
		}

		/** A bone block half under the sand, lying whichever way it fell. */
		void bone(BlockPos at, int index) {
			Direction.Axis axis = noise(this.seed, index, 0, 0, 200) < 0.5F ? Direction.Axis.X : Direction.Axis.Z;
			BlockState bone = Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
			this.set(at.getX(), at.getY() - 1, at.getZ(), bone);
			if (noise(this.seed, index, 1, 0, 200) < 0.4F) {
				this.soft(at.getX() + (axis == Direction.Axis.X ? 1 : 0), at.getY(), at.getZ() + (axis == Direction.Axis.Z ? 1 : 0), bone);
			}
		}

		/** The dry shrine: a cut-sandstone step, a chiselled plinth with an empty basin, two posts with cold candles. */
		void shrine() {
			BlockPos s = this.piece.shrine;
			int x = s.getX(), y = s.getY(), z = s.getZ();
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					this.set(x + dx, y - 1, z + dz, noise(this.seed, dx, 0, dz, 300) < 0.3F ? Blocks.SAND.defaultBlockState() : Blocks.CUT_SANDSTONE.defaultBlockState());
					this.soft(x + dx, y, z + dz, Blocks.AIR.defaultBlockState());
				}
			}
			this.set(x, y, z, Blocks.CHISELED_SANDSTONE.defaultBlockState());
			this.soft(x, y + 1, z, Blocks.CAULDRON.defaultBlockState());
			// the posts stand across the line to the hole, so the basin faces it
			int mx = this.piece.middle.getX(), mz = this.piece.middle.getZ();
			boolean alongX = Math.abs(mx - x) < Math.abs(mz - z);
			for (int side = -1; side <= 1; side += 2) {
				int px = x + (alongX ? side : 0), pz = z + (alongX ? 0 : side);
				this.soft(px, y, pz, Blocks.SANDSTONE_WALL.defaultBlockState());
				int candles = 1 + (int) (noise(this.seed, side, 0, 0, 301) * 3);
				this.soft(px, y + 1, pz, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, Math.min(4, candles)).setValue(CandleBlock.LIT, false));
			}
			this.soft(x + (alongX ? 0 : 1), y, z + (alongX ? 1 : 0), Blocks.DEAD_BUSH.defaultBlockState());
		}
	}
}
