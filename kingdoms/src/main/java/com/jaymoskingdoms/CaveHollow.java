package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.phys.Vec3;

/**
 * The great hollow a candy cave opens into where the pink castle stands in it (Andy, 2026-12-23: "Hollow the cave out higher
 * over the castle"): a dome {@link #RADIUS} blocks across the middle each way and {@link #HEIGHT} high, its floor deeper than
 * the cave's own, rising to it at the rim. {@link MapBuilds} lays the castle's tiles into it. Dug as its chunks are made and
 * never again.
 */
final class CaveHollow extends StructurePiece {
	/** How far it reaches from its middle, how high it is there, and the rock left between it and the land above (blocks). */
	static final int RADIUS = 122, HEIGHT = 118, ROCK = 6;
	/** Past this share of the radius its floor climbs, a block for every so many out, to meet the cave's. */
	private static final double RIM = 0.82;
	private static final int CLIMB = 2;
	/** Water and lava this near its walls turn to rock (blocks): nothing pours in. */
	private static final int SEAL = 2;
	/** The height the cave's biome is asked for at. */
	static final int BIOME_AT = -40;

	private static StructurePieceType type;
	private final int x, ground, z;

	static void register() {
		type = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("cave_hollow"), (StructurePieceType.ContextlessType)CaveHollow::new);
	}

	CaveHollow(int x, int ground, int z) {
		super(type, 0, new BoundingBox(x - RADIUS - SEAL, ground - 2, z - RADIUS - SEAL, x + RADIUS + SEAL, ground + HEIGHT + SEAL, z + RADIUS + SEAL));
		this.x = x;
		this.ground = ground;
		this.z = z;
	}

	private CaveHollow(CompoundTag tag) {
		super(type, tag);
		this.x = tag.getIntOr("x", 0);
		this.ground = tag.getIntOr("ground", MapBuilds.CAVE_GROUND);
		this.z = tag.getIntOr("z", 0);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putInt("x", this.x);
		tag.putInt("ground", this.ground);
		tag.putInt("z", this.z);
	}

	/** One of Alex's blocks, or stone where it isn't there. */
	private static BlockState candy(String name) {
		return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("alexscaves", name)).orElse(Blocks.STONE).defaultBlockState();
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox, ChunkPos chunk,
		BlockPos reference) {
		BlockState frosting = candy("block_of_frosted_chocolate"), chocolate = candy("block_of_chocolate");
		BlockState air = Blocks.CAVE_AIR.defaultBlockState(), rock = Blocks.DEEPSLATE.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int bx = Math.max(chunkBox.minX(), this.boundingBox.minX()); bx <= Math.min(chunkBox.maxX(), this.boundingBox.maxX()); bx++) {
			for (int bz = Math.max(chunkBox.minZ(), this.boundingBox.minZ()); bz <= Math.min(chunkBox.maxZ(), this.boundingBox.maxZ()); bz++) {
				double d = Math.sqrt(Mth.square((double)bx - this.x) + Mth.square((double)bz - this.z));
				int top = this.top(d), floor = this.floor(d);
				int land = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, bx, bz) - ROCK;
				boolean open = top > floor;
				for (int y = floor + 1; open && y <= Math.min(top, land); y++) {
					if (!level.getBlockState(at.set(bx, y, bz)).isAir()) {
						level.setBlock(at, air, Block.UPDATE_CLIENTS);
					}
				}
				if (open) {
					for (int down = 0; down < 3; down++) {
						if (!level.getBlockState(at.set(bx, floor - down, bz)).is(Blocks.BEDROCK)) {
							level.setBlock(at, down == 0 ? frosting : chocolate, Block.UPDATE_CLIENTS);
						}
					}
				}
				// its skin: what a sphere two blocks wider holds and it doesn't
				for (int y = open ? Math.min(top, land) + 1 : this.ground + 1; y <= Math.min(this.top(d - SEAL) + SEAL, land + SEAL); y++) {
					if (!level.getFluidState(at.set(bx, y, bz)).isEmpty()) {
						level.setBlock(at, y < 0 ? rock : stone, Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}

	/** The highest open block {@code d} blocks from the middle. */
	int top(double d) {
		return d >= RADIUS ? this.ground - 1 : this.ground + (int)(HEIGHT * Math.sqrt(1.0 - Mth.square(Math.max(d, 0.0) / RADIUS)));
	}

	/** Its floor's block there. */
	int floor(double d) {
		return this.ground + Math.max(0, (int)((d - RADIUS * RIM) / CLIMB));
	}

	/**
	 * A structure set's placement in the middle of some of Alex's cave biomes ({@code share} of them, the same ones each time
	 * for a world's seed): its cells are laid out on a grid of their own, so an ordinary spread would find few. Which biome a
	 * cell holds is for the structure to ask. Without Alex's Caves, nowhere.
	 */
	record Middle(double share) implements StructurePlacement {
		static final MapCodec<Middle> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.doubleRange(0.0, 1.0).fieldOf("share").forGetter(Middle::share)).apply(i, Middle::new));
		private static final boolean CAVES = FabricLoader.getInstance().isModLoaded(AlexsCavesCompat.MOD_ID);

		@Override
		public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
			if (!CAVES) {
				return false;
			}
			Vec3 middle = Cells.middle(state.getLevelSeed(), x, z);
			if (middle == null || QuartPos.toSection(Mth.floor(middle.x)) != x || QuartPos.toSection(Mth.floor(middle.z)) != z) {
				return false;
			}
			long draw = Mth.getSeed(x, 71, z) ^ state.getLevelSeed();
			return RandomSource.create(draw).nextDouble() < this.share;
		}

		@Override
		public MapCodec<? extends StructurePlacement> codec() {
			return CODEC;
		}

		// FrozenLib calls these on every structure set's placement while the datapacks load (see Lone's for why).

		public void frozenLib$addGenerationConditions(List<?> conditions) {
		}

		public List<?> frozenLib$getGenerationConditions() {
			return List.of();
		}

		public void frozenLib$addExclusions(List<?> exclusions) {
		}
	}

	/** Alex's own classes, touched only when its mod is there. */
	private static final class Cells {
		/** The middle (in quarter-chunks, as Alex's counts) of the cave biome's cell that chunk {@code x}, {@code z} lies in, or null. */
		static @org.jspecify.annotations.Nullable Vec3 middle(long seed, int x, int z) {
			var cell = com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRarity.getRareBiomeInfoForQuad(seed, QuartPos.fromSection(x) + 2, QuartPos.fromSection(z) + 2);
			return cell == null ? null : com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRarity.getRareBiomeCenter(cell);
		}
	}
}
