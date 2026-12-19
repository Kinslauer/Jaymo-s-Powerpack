package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * The Strand (Andy's grand castle pick m2, 2026-12-19: PaleoTech's Seaside Plaza as "The future: a ruined seaside district
 * on the coast past Los Perrito, with hordes, like the city"). The map's whole seafront, cut by
 * {@code tools/paleotech_steadings/cut.py strand_0..2.json} into {@code structure/strand/part_0..2.nbt} (credits in
 * {@code licenses/paleotech/CREDITS.md}): its row of shops, the hall over the square, the tram road, the beach and the
 * fairground pier with its sea; the jungle hill behind it is left out, so the ruined city runs right up to the shops' backs.
 * <p>
 * <b>Where.</b> Once in each future, {@link #GAP} blocks south of the city map's edge ({@link LosPerrito#MOSSLORN}),
 * the map's own heights kept (its street at 77, one of Lost Cities' street levels). It is world generation
 * ({@code worldgen/structure/strand.json}, {@code structure_set/strand.json}): three pieces of the cut and three of the
 * drowned bay ({@link Bay}) south of it, each its own start ({@link Starts}), since a structure's pieces only reach
 * eight chunks from its start. Each piece clears what was there in the columns it takes (the ancient city Lost Cities
 * built first) and fills stone under the cut's ground skin.
 * <p>
 * <b>Ruin and hordes.</b> Its chunks decay like the city's ({@link FutureRuins}: broken glass, dead lights, moss, wrecked
 * cars); its barrels and chests get the city's stores ({@link #stock}); and three hives always stand in its row of shops
 * ({@link #HIVES}), as well as any of the city's own ({@link FutureHives#FUTURE_GRID}).
 */
public final class FutureStrand {
	public static final Identifier ID = JaymosPowers.id("strand");
	/** Between the city map's south edge and the cut's north edge (blocks): a strip of the ancient city. */
	static final int GAP = 32;
	/** The cut's north edge, and its floor (world blocks; the floor is the map's own height). */
	static final int NORTH = LosPerrito.MOSSLORN.maxZ() + 1 + GAP, BOTTOM = 52;
	/** The cut's three pieces: west edges (world x) and widths, and their height and depth (as {@code strand_0..2.json} cut them). */
	static final int[] PART_X = {-320, -104, 112};
	static final int[] PART_W = {216, 216, 218};
	static final int HEIGHT = 98, DEPTH = 267;
	/** The map's x and z plus these are the world's. */
	static final int DX = PART_X[0] - (-264), DZ = NORTH - (-30);
	/** The drowned bay south of the cut: how far out (blocks), its water's top, its floor where it meets the cut and far out. */
	static final int BAY = 112, SEA = 62, BAY_FLOOR = 58, BAY_DEEP = 46;
	/** Stone is filled under the cut's ground skin and the bay's floor from here up (over the ancient city's cellars). */
	static final int FILL = 36;
	/** Of the barrels and chests, this share is left bare; the rest hold household goods, food or scrap by these weights. */
	static final float BARE = 0.4F;
	static final String[] STORES = {"household", "food", "scrap"};
	static final int[] STORE_WEIGHTS = {5, 4, 2};

	/** The hives in the row of shops (the map's x -170, 110 and 300, z 45), on squares of {@link #HIVE_CELL}. */
	static final BlockPos[] HIVE_SPOTS = {new BlockPos(-170 + DX, 0, 45 + DZ), new BlockPos(110 + DX, 0, 45 + DZ), new BlockPos(300 + DX, 0, 45 + DZ)};
	static final int HIVE_CELL = 128;
	static final FutureHives.Grid HIVES = new FutureHives.Grid(HIVE_CELL, 0, 1.0F, 0x5354524EL, FutureHives::clearInFuture,
		(level, pos) -> FutureHoldouts.ready(level, pos), FutureStrand::hiveSpot);

	public static StructureType<Site> TYPE;
	public static StructurePieceType PART, BAY_PIECE;
	public static final MapCodec<Starts> STARTS_CODEC = MapCodec.unit(Starts.INSTANCE);

	/** The blocks each piece of the cut holds, by column: lowest and highest (template y; -1 where it holds none). */
	private static final Map<String, Columns> COLUMNS = new ConcurrentHashMap<>();

	private FutureStrand() {
	}

	static void init() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, ID, () -> Site.CODEC);
		PART = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosPowers.id("strand_part"), (StructurePieceType.StructureTemplateType)Part::new);
		BAY_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosPowers.id("strand_bay"), (StructurePieceType.ContextlessType)Bay::new);
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosPowers.id("strand_starts"), STARTS_CODEC);
	}

	// ---------------------------------------------------------------- where

	static BoundingBox partBox(int i) {
		return new BoundingBox(PART_X[i], BOTTOM, NORTH, PART_X[i] + PART_W[i] - 1, BOTTOM + HEIGHT - 1, NORTH + DEPTH - 1);
	}

	static BoundingBox bayBox(int i) {
		return new BoundingBox(PART_X[i], FILL, NORTH + DEPTH, PART_X[i] + PART_W[i] - 1, SEA, NORTH + DEPTH + BAY - 1);
	}

	/** The chunk a piece's start is in: its middle's, so it reaches every chunk of the piece. */
	static ChunkPos start(BoundingBox box) {
		return ChunkPos.containing(box.getCenter());
	}

	/** Whether {@code pos} is any part of the Strand or its bay. */
	public static boolean covers(ChunkPos pos) {
		return pos.getMaxBlockX() >= PART_X[0] && pos.getMinBlockX() <= PART_X[2] + PART_W[2] - 1
			&& pos.getMaxBlockZ() >= NORTH && pos.getMinBlockZ() <= NORTH + DEPTH + BAY - 1;
	}

	/** The hive spot of square ({@code cellX}, {@code cellZ}), or null. */
	static @Nullable BlockPos hiveSpot(int cellX, int cellZ) {
		for (BlockPos spot : HIVE_SPOTS) {
			if (Math.floorDiv(spot.getX(), HIVE_CELL) == cellX && Math.floorDiv(spot.getZ(), HIVE_CELL) == cellZ) {
				return spot;
			}
		}
		return null;
	}

	/** The structure placement: a start in each piece's chunk ({@link #start}), in every world that has the future's biome. */
	public static final class Starts implements StructurePlacement {
		static final Starts INSTANCE = new Starts();

		/** Conditions FrozenLib's structure API hands this placement; any that says no keeps the Strand from starting. */
		private volatile List<Supplier<Boolean>> conditions = List.of();

		private Starts() {
		}

		@Override
		public boolean isStructureChunk(ChunkGeneratorStructureState state, int sourceX, int sourceZ) {
			for (Supplier<Boolean> condition : this.conditions) {
				if (!condition.get()) {
					return false;
				}
			}
			for (int i = 0; i < PART_X.length; i++) {
				ChunkPos part = start(partBox(i)), bay = start(bayBox(i));
				if (part.x() == sourceX && part.z() == sourceZ || bay.x() == sourceX && bay.z() == sourceZ) {
					return true;
				}
			}
			return false;
		}

		@Override
		public MapCodec<? extends StructurePlacement> codec() {
			return STARTS_CODEC;
		}

		// FrozenLib (in the pack, for Luna Slimes) gives every StructurePlacement its StructureSetAndPlacementInterface,
		// whose methods throw an AssertionError unless the placement class has its own; vanilla's get them from FrozenLib's
		// mixin on AbstractSpreadingStructurePlacement. FrozenLib calls them on every structure set while the datapacks
		// load, so without these three (matched by name, FrozenLib isn't on our compile path) the server won't start.

		public void frozenLib$addGenerationConditions(List<Supplier<Boolean>> added) {
			this.conditions = List.copyOf(added);
		}

		public List<Supplier<Boolean>> frozenLib$getGenerationConditions() {
			return this.conditions;
		}

		/** The Strand's starts are fixed spots, so other structure sets' exclusion zones don't move them. */
		public void frozenLib$addExclusions(List<Pair<Holder<StructureSet>, Integer>> exclusions) {
		}
	}

	/** The structure: at a start's chunk, the piece of the cut or of the bay whose start it is. */
	public static final class Site extends Structure {
		public static final MapCodec<Site> CODEC = simpleCodec(Site::new);

		public Site(StructureSettings settings) {
			super(settings);
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			ChunkPos chunk = context.chunkPos();
			for (int i = 0; i < PART_X.length; i++) {
				BoundingBox part = partBox(i);
				if (start(part).equals(chunk)) {
					Part piece = new Part(context.structureTemplateManager(), i);
					return Optional.of(new GenerationStub(part.getCenter(), builder -> builder.addPiece(piece)));
				}
				BoundingBox bay = bayBox(i);
				if (start(bay).equals(chunk)) {
					Bay piece = new Bay(bay);
					return Optional.of(new GenerationStub(bay.getCenter(), builder -> builder.addPiece(piece)));
				}
			}
			return Optional.empty();
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	// ---------------------------------------------------------------- the cut

	/** What a piece of the cut holds, by column (x + z * width): its lowest and highest block, template y, -1 for none. */
	record Columns(int width, int depth, short[] low, short[] high) {
		static Columns of(StructureTemplate template) {
			Vec3i size = template.getSize();
			int w = size.getX(), d = size.getZ();
			short[] low = new short[w * d], high = new short[w * d];
			java.util.Arrays.fill(low, (short)-1);
			java.util.Arrays.fill(high, (short)-1);
			ListTag blocks = template.save(new CompoundTag()).getListOrEmpty("blocks");
			for (int i = 0; i < blocks.size(); i++) {
				ListTag pos = blocks.getCompoundOrEmpty(i).getListOrEmpty("pos");
				int x = pos.getIntOr(0, -1), y = pos.getIntOr(1, -1), z = pos.getIntOr(2, -1);
				if (x < 0 || z < 0 || x >= w || z >= d || y < 0) {
					continue;
				}
				int c = x + z * w;
				if (low[c] < 0 || y < low[c]) {
					low[c] = (short)y;
				}
				if (y > high[c]) {
					high[c] = (short)y;
				}
			}
			return new Columns(w, d, low, high);
		}
	}

	private static StructurePlaceSettings settings() {
		return new StructurePlaceSettings().addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
			.setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING).setFinalizeEntities(true).setKnownShape(false);
	}

	static Identifier template(int i) {
		return JaymosPowers.id("strand/part_" + i);
	}

	/** One piece of the cut, as cut, unturned. */
	public static final class Part extends TemplateStructurePiece {
		Part(StructureTemplateManager manager, int i) {
			super(PART, 0, manager, FutureStrand.template(i), FutureStrand.template(i).toString(), settings(), new BlockPos(PART_X[i], BOTTOM, NORTH));
		}

		Part(StructureTemplateManager manager, CompoundTag tag) {
			super(PART, tag, manager, id -> settings());
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			super.addAdditionalSaveData(context, tag);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			Columns columns = COLUMNS.computeIfAbsent(this.templateName, name -> Columns.of(this.template));
			BlockPos origin = this.templatePosition;
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			BlockState stone = Blocks.STONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
			int top = level.getMaxY();
			// (the columns it takes are cleared of what was there, and filled solid under its ground skin)
			for (int x = Math.max(this.boundingBox.minX(), chunkBox.minX()); x <= Math.min(this.boundingBox.maxX(), chunkBox.maxX()); x++) {
				for (int z = Math.max(this.boundingBox.minZ(), chunkBox.minZ()); z <= Math.min(this.boundingBox.maxZ(), chunkBox.maxZ()); z++) {
					int tx = x - origin.getX(), tz = z - origin.getZ();
					if (tx < 0 || tz < 0 || tx >= columns.width() || tz >= columns.depth()) {
						continue;
					}
					int low = columns.low()[tx + tz * columns.width()];
					if (low < 0) {
						continue;
					}
					int skin = origin.getY() + low;
					for (int y = FILL; y < skin; y++) {
						if (!level.getBlockState(at.set(x, y, z)).is(Blocks.STONE)) {
							level.setBlock(at, stone, Block.UPDATE_CLIENTS);
						}
					}
					for (int y = skin; y <= top; y++) {
						if (!level.getBlockState(at.set(x, y, z)).isAir()) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			// (its own settings, bounded to this chunk: the piece is shared by every chunk it covers, which may be made at once)
			StructurePlaceSettings place = settings().setBoundingBox(chunkBox);
			this.template.placeInWorld(level, origin, reference, place, random, Block.UPDATE_CLIENTS);
			stock(level, level.getChunk(chunk.x(), chunk.z()), this.boundingBox, random);
		}

		@Override
		protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox chunkBox) {
		}
	}

	/** The cut's barrels and chests in {@code chunk}: some bare, the rest given the city's household, food or scrap stores. */
	static void stock(WorldGenLevel level, ChunkAccess chunk, BoundingBox box, RandomSource random) {
		for (BlockPos pos : java.util.List.copyOf(chunk.getBlockEntitiesPos())) {
			if (!box.isInside(pos)) {
				continue;
			}
			BlockEntity entity = level.getBlockEntity(pos);
			if (!(entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity) || !(entity instanceof RandomizableContainer crate)
				|| crate.getLootTable() != null || !(entity instanceof Container container) || !container.isEmpty() || random.nextFloat() < BARE) {
				continue;
			}
			int total = 0;
			for (int w : STORE_WEIGHTS) {
				total += w;
			}
			int roll = random.nextInt(total), which = 0;
			while (roll >= STORE_WEIGHTS[which]) {
				roll -= STORE_WEIGHTS[which++];
			}
			ResourceKey<LootTable> table = ResourceKey.create(Registries.LOOT_TABLE, JaymosPowers.id("chests/future/" + STORES[which]));
			RandomizableContainer.setBlockEntityLootTable(level, random, pos, table);
		}
	}

	// ---------------------------------------------------------------- the bay

	/**
	 * The drowned bay south of a piece of the cut: open water to {@link #SEA} over a sand and gravel floor that falls from
	 * {@link #BAY_FLOOR} by the beach to {@link #BAY_DEEP} far out, stone under it, open sky over it.
	 */
	public static final class Bay extends StructurePiece {
		Bay(BoundingBox box) {
			super(BAY_PIECE, 0, box);
		}

		Bay(CompoundTag tag) {
			super(BAY_PIECE, tag);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			BlockState stone = Blocks.STONE.defaultBlockState(), sand = Blocks.SAND.defaultBlockState(), gravel = Blocks.GRAVEL.defaultBlockState();
			BlockState water = Blocks.WATER.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
			int top = level.getMaxY();
			for (int x = Math.max(this.boundingBox.minX(), chunkBox.minX()); x <= Math.min(this.boundingBox.maxX(), chunkBox.maxX()); x++) {
				for (int z = Math.max(this.boundingBox.minZ(), chunkBox.minZ()); z <= Math.min(this.boundingBox.maxZ(), chunkBox.maxZ()); z++) {
					int out = z - this.boundingBox.minZ();
					int floor = BAY_FLOOR - out * (BAY_FLOOR - BAY_DEEP) / BAY;
					for (int y = FILL; y <= top; y++) {
						BlockState want;
						if (y < floor - 1) {
							want = stone;
						} else if (y <= floor) {
							// (a sandy floor with gravel in drifts)
							want = (x * 31 + z * 17 + y * 7 & 7) == 0 ? gravel : sand;
						} else if (y <= SEA) {
							want = water;
						} else {
							want = air;
						}
						if (level.getBlockState(at.set(x, y, z)) != want) {
							level.setBlock(at, want, Block.UPDATE_CLIENTS);
						}
					}
				}
			}
		}
	}
}
