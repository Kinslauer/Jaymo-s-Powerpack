package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.MapBuilds;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import com.mojang.serialization.MapCodec;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * The {@link SparedPlan.Place places} of the {@link Spared} as structures, so they're made with the land and off the server's own thread:
 * one structure ({@code jaymoskingdoms:spared_place}), started in each place's own chunk ({@link Spot}), only there ({@link #kept}).
 * Each is the ground levelled, its ready-made buildings ({@link MapBuilds#tile}), and what's drawn round them ({@link SparedDraw}).
 */
public final class SparedSites {
	/** How far down the ground's filled under a place, and how much over it is cleared. */
	private static final int FILL = 40;

	public static StructureType<Site> TYPE;
	public static StructurePieceType PIECE;

	private SparedSites() {
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("spared_place"), () -> Site.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("spared_place"), (StructurePieceType.ContextlessType) Drawn::new);
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosKingdoms.id("spared_place"), Spot.CODEC);
	}

	/**
	 * Whether {@code structure} may start in {@code chunk} of {@code dimension}: ours only in the Spared, and nothing else there where
	 * one of ours, the roads or the line are ({@code mixin.ChunkGeneratorSparedMixin}).
	 */
	public static boolean kept(Structure structure, ResourceKey<Level> dimension, ChunkPos chunk) {
		if (structure instanceof Site) {
			return dimension == Spared.LEVEL;
		}
		if (dimension != Spared.LEVEL) {
			return true;
		}
		Country land = SparedPlan.now();
		return land == null || structure.step().ordinal() < net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES.ordinal()
			|| !land.taken(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
	}

	/** Where the ground of {@code place} is, as {@code ground} reads heights: the middle one of those under it. */
	private static int ground(Place place, BlockPos at, java.util.function.IntBinaryOperator top, int sea) {
		int off = place.clear * 2 / 3;
		int[] tops = Arrays.stream(new int[][] {{0, 0}, {-off, -off}, {off, -off}, {-off, off}, {off, off}, {-off, 0}, {off, 0}})
			.mapToInt(d -> top.applyAsInt(at.getX() + d[0], at.getZ() + d[1])).sorted().toArray();
		return Math.max(tops[3], sea + 1);
	}

	/** The height of {@code place}'s ground (its top block), as it was made. */
	static int ground(net.minecraft.server.level.ServerLevel level, Country land, Place place) {
		com.jaymoskingdoms.Stacked.Ground made = com.jaymoskingdoms.Stacked.ground(level, Spared.LEVEL);
		return ground(place, land.at(place), (x, z) -> made.generator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, made.heights(), made.randomState()),
			made.generator().getSeaLevel() - 1);
	}

	public static final class Site extends Structure {
		public static final MapCodec<Site> CODEC = simpleCodec(Site::new);

		public Site(StructureSettings settings) {
			super(settings);
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			Country land = SparedPlan.now();
			Place place = land == null ? null : land.starting(context.chunkPos().x(), context.chunkPos().z());
			if (place == null) {
				return Optional.empty();
			}
			BlockPos at = land.at(place);
			int y = ground(place, at, (x, z) -> context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState()),
				context.chunkGenerator().getSeaLevel() - 1);
			BlockPos middle = at.atY(y);
			return Optional.of(new GenerationStub(middle, pieces -> build(pieces, context.structureTemplateManager(), place, middle)));
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	private static void build(StructurePiecesBuilder pieces, StructureTemplateManager templates, Place place, BlockPos middle) {
		pieces.addPiece(new Drawn(place, middle, true));
		for (SparedDraw.Stands one : SparedDraw.buildings(place)) {
			StructureTemplate template = templates.get(JaymosKingdoms.id(one.template())).orElse(null);
			if (template == null) {
				JaymosKingdoms.LOGGER.warn("No template {} for the Spared", one.template());
				continue;
			}
			Vec3i size = template.getSize();
			BlockPos corner = middle.offset(one.dx() - size.getX() / 2, -one.ground(), one.dz() - size.getZ() / 2);
			pieces.addPiece(MapBuilds.tile(templates, JaymosKingdoms.id(one.template()), corner, one.turn(), middle.getY()));
		}
		pieces.addPiece(new Drawn(place, middle, false));
	}

	/** One of ours, in its own chunk. */
	record Spot() implements StructurePlacement {
		static final MapCodec<Spot> CODEC = MapCodec.unit(new Spot());

		@Override
		public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
			Country land = SparedPlan.now();
			return land != null && land.starting(x, z) != null;
		}

		@Override
		public MapCodec<? extends StructurePlacement> codec() {
			return CODEC;
		}

		// FrozenLib calls these on every structure set's placement while the datapacks load (see MapBuilds.Lone's for why).

		public void frozenLib$addGenerationConditions(List<?> conditions) {
		}

		public List<?> frozenLib$getGenerationConditions() {
			return List.of();
		}

		public void frozenLib$addExclusions(List<?> exclusions) {
		}
	}

	/** The ground of a place made level ({@code land}), or what's drawn on it. */
	public static final class Drawn extends StructurePiece {
		private final Place place;
		private final BlockPos middle;
		private final boolean land;

		Drawn(Place place, BlockPos middle, boolean land) {
			super(PIECE, 0, box(place, middle, land));
			this.place = place;
			this.middle = middle;
			this.land = land;
		}

		Drawn(CompoundTag tag) {
			super(PIECE, tag);
			this.place = Place.values()[Math.floorMod(tag.getIntOr("place", 0), Place.values().length)];
			this.middle = tag.read("middle", BlockPos.CODEC).orElse(BlockPos.ZERO);
			this.land = tag.getBooleanOr("land", false);
		}

		/** As wide as it is; for what's drawn, from the ground up (the land round it is levelled to its foot). */
		private static BoundingBox box(Place place, BlockPos middle, boolean land) {
			int x0 = 0, x1 = 0, y0 = 1, y1 = 1, z0 = 0, z1 = 0;
			if (land) {
				int wide = place.clear;
				for (int x = -wide; x <= wide; x++) {
					for (int z = -wide; z <= wide; z++) {
						if (SparedDraw.levels(place, x, z)) {
							x0 = Math.min(x0, x);
							x1 = Math.max(x1, x);
							z0 = Math.min(z0, z);
							z1 = Math.max(z1, z);
						}
					}
				}
			} else {
				for (BlockPos p : SparedDraw.of(place).all().keySet()) {
					x0 = Math.min(x0, p.getX());
					x1 = Math.max(x1, p.getX());
					y1 = Math.max(y1, p.getY());
					z0 = Math.min(z0, p.getZ());
					z1 = Math.max(z1, p.getZ());
					y0 = place == Place.UNDER ? Math.min(y0, p.getY()) : 1;
				}
			}
			return new BoundingBox(middle.getX() + x0, middle.getY() + y0, middle.getZ() + z0, middle.getX() + x1, middle.getY() + y1, middle.getZ() + z1);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putInt("place", this.place.ordinal());
			tag.store("middle", BlockPos.CODEC, this.middle);
			tag.putBoolean("land", this.land);
		}

		/** The hall under the line and the rocks don't draw the land to them. */
		@Override
		public boolean isCloseToChunk(ChunkPos chunk, int distance) {
			return this.place != Place.UNDER && this.place != Place.RIDGE && super.isCloseToChunk(chunk, distance);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox, ChunkPos chunk,
			BlockPos reference) {
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			if (this.land) {
				this.level(level, chunkBox, at);
				return;
			}
			ChunkPos home = ChunkPos.containing(this.middle);
			for (Map.Entry<BlockPos, BlockState> one : SparedDraw.of(this.place).in(chunk.x() - home.x(), chunk.z() - home.z())) {
				BlockPos off = one.getKey();
				at.setWithOffset(this.middle, off);
				if (!chunkBox.isInside(at)) {
					continue;
				}
				level.setBlock(at, one.getValue(), Block.UPDATE_CLIENTS);
				if (off.getY() == 0 && this.place != Place.UNDER && one.getValue().canOcclude()) {
					// (nothing hangs: its foot goes down to the ground)
					this.foot(level, at, one.getValue().is(Blocks.LAVA) ? Blocks.STONE.defaultBlockState() : Blocks.COBBLED_DEEPSLATE.defaultBlockState());
				}
			}
		}

		private void foot(WorldGenLevel level, BlockPos.MutableBlockPos at, BlockState fill) {
			for (int d = 1; d <= FILL; d++) {
				at.move(0, -1, 0);
				BlockState there = level.getBlockState(at);
				if (level.isOutsideBuildHeight(at) || !there.isAir() && there.getFluidState().isEmpty() && !there.canBeReplaced()) {
					return;
				}
				level.setBlock(at, fill, Block.UPDATE_CLIENTS);
			}
		}

		private void level(WorldGenLevel level, BoundingBox chunkBox, BlockPos.MutableBlockPos at) {
			BlockState air = Blocks.AIR.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
			for (int x = Math.max(chunkBox.minX(), this.boundingBox.minX()); x <= Math.min(chunkBox.maxX(), this.boundingBox.maxX()); x++) {
				for (int z = Math.max(chunkBox.minZ(), this.boundingBox.minZ()); z <= Math.min(chunkBox.maxZ(), this.boundingBox.maxZ()); z++) {
					if (!SparedDraw.levels(this.place, x - this.middle.getX(), z - this.middle.getZ())) {
						continue;
					}
					int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
					for (int y = this.middle.getY() + 1; y <= top; y++) {
						if (!level.getBlockState(at.set(x, y, z)).isAir()) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS);
						}
					}
					level.setBlock(at.set(x, this.middle.getY(), z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					for (int d = 1; d <= FILL; d++) {
						BlockState there = level.getBlockState(at.set(x, this.middle.getY() - d, z));
						if (level.isOutsideBuildHeight(at) || d > 3 && !there.isAir() && there.getFluidState().isEmpty()) {
							break;
						}
						level.setBlock(at, d <= 3 ? dirt : stone, Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}
}
