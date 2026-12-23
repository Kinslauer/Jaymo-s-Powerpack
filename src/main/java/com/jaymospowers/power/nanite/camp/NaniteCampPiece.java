package com.jaymospowers.power.nanite.camp;

import com.mojang.math.Transformation;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.nest.NestBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.ScatteredFeaturePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * An abandoned nanite camp, built block by block (see {@link NaniteCampStructure}). Nine by nine, turned any way. On the
 * surface: a white tent, one side still standing on its poles and the other fallen flat, a workbench and the chest under
 * what's left of it, a lectern with the {@link FieldNotes} out front, and in the corner a cracked growth tank of glass and copper, half full of water, a
 * few cubes still drifting in it. Underground (the bunker): a small deepslate room with the same, a lantern, cobwebs, a
 * better chest, and two nanite zombies.
 */
public class NaniteCampPiece extends ScatteredFeaturePiece {
	public static final ResourceKey<LootTable> CAMP_CHEST = ResourceKey.create(Registries.LOOT_TABLE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "chests/nanite_camp"));
	public static final ResourceKey<LootTable> BUNKER_CHEST = ResourceKey.create(Registries.LOOT_TABLE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "chests/nanite_bunker"));

	private final boolean bunker;

	public NaniteCampPiece(final RandomSource random, final int x, final int y, final int z, final boolean bunker) {
		super(NaniteCamps.PIECE, x, y, z, 9, 6, 9, getRandomHorizontalDirection(random));
		this.bunker = bunker;
	}

	public NaniteCampPiece(final CompoundTag tag) {
		super(NaniteCamps.PIECE, tag);
		this.bunker = tag.getBooleanOr("Bunker", false);
	}

	@Override
	protected void addAdditionalSaveData(final StructurePieceSerializationContext context, final CompoundTag tag) {
		super.addAdditionalSaveData(context, tag);
		tag.putBoolean("Bunker", this.bunker);
	}

	/** Is this the underground one? */
	public boolean bunker() {
		return this.bunker;
	}

	@Override
	public void postProcess(final WorldGenLevel level, final StructureManager structures, final ChunkGenerator generator, final RandomSource random,
		final BoundingBox box, final ChunkPos chunk, final BlockPos pivot) {
		if (this.bunker) {
			this.bunkerRoom(level, random, box);
			return;
		}
		// (the camp sits on the ground: y 0 is the air just above it)
		if (!this.updateAverageGroundHeight(level, box, 0)) {
			return;
		}
		this.camp(level, random, box);
	}

	// ------------------------------------------------------------------ the camp

	private void camp(final WorldGenLevel level, final RandomSource random, final BoundingBox box) {
		// the ground: cleared of plants, trodden into dirt and podzol, filled in underneath where it dips
		this.generateAirBox(level, box, 0, 0, 0, 8, 4, 8);
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				final BlockState ground = random.nextInt(3) == 0 ? Blocks.COARSE_DIRT.defaultBlockState()
					: random.nextInt(2) == 0 ? Blocks.PODZOL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
				this.placeBlock(level, ground, x, -1, z, box);
				this.fillColumnDown(level, Blocks.DIRT.defaultBlockState(), x, -2, z, box);
			}
		}
		// the tent: the standing side slopes up from z 1 to the ridge at z 3, on poles at both ends...
		final BlockState stairs = Blocks.WOOL_STAIRS.white().defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
		for (int x = 1; x <= 6; x++) {
			if (random.nextInt(7) == 0) {
				continue; // (a hole, here and there)
			}
			this.placeBlock(level, stairs, x, 0, 1, box);
			this.placeBlock(level, stairs, x, 1, 2, box);
			this.placeBlock(level, x % 3 == 0 ? Blocks.WOOL.lightGray().defaultBlockState() : Blocks.WOOL.white().defaultBlockState(), x, 2, 3, box);
		}
		for (int y = 0; y <= 2; y++) {
			this.placeBlock(level, Blocks.OAK_FENCE.defaultBlockState(), 0, y, 3, box);
		}
		this.placeBlock(level, Blocks.OAK_FENCE.defaultBlockState(), 7, 0, 3, box); // (the back pole, snapped)
		// ...and the other side lies flat where it fell
		for (int x = 1; x <= 6; x++) {
			for (int z = 4; z <= 6; z++) {
				if (random.nextInt(5) != 0) {
					this.placeBlock(level, Blocks.CARPET.white().defaultBlockState(), x, 0, z, box);
				}
			}
		}
		this.placeBlock(level, Blocks.WOOL_STAIRS.white().defaultBlockState().setValue(StairBlock.FACING, Direction.EAST)
			.setValue(StairBlock.HALF, Half.TOP), 6, 0, 6, box);
		// under what's left: the workbench and the chest
		this.placeBlock(level, Blocks.CRAFTING_TABLE.defaultBlockState(), 2, 0, 3, box);
		this.createChest(level, box, random, 4, 0, 3, CAMP_CHEST);
		// out front: the lectern, with the notes
		this.lectern(level, box, 3, 0, 7, Direction.NORTH);
		// in the corner: the growth tank
		this.tank(level, random, box, 7, 0, 7);
		// a campfire long gone cold
		this.placeBlock(level, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), 6, 0, 8, box);
	}

	// ------------------------------------------------------------------ the bunker

	private void bunkerRoom(final WorldGenLevel level, final RandomSource random, final BoundingBox box) {
		// walls, floor and ceiling of deepslate (cracked here and there), air inside
		for (int x = 0; x <= 8; x++) {
			for (int y = 0; y <= 5; y++) {
				for (int z = 0; z <= 8; z++) {
					final boolean shell = x == 0 || x == 8 || y == 0 || y == 5 || z == 0 || z == 8;
					final BlockState state = !shell ? Blocks.CAVE_AIR.defaultBlockState()
						: random.nextInt(6) == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState()
						: y == 0 || y == 5 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_BRICKS.defaultBlockState();
					this.placeBlock(level, state, x, y, z, box);
				}
			}
		}
		this.placeBlock(level, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 4, 4, 4, box);
		this.placeBlock(level, Blocks.CRAFTING_TABLE.defaultBlockState(), 1, 1, 1, box);
		this.createChest(level, box, random, 4, 1, 1, BUNKER_CHEST);
		this.lectern(level, box, 6, 1, 1, Direction.SOUTH);
		this.tank(level, random, box, 2, 1, 6);
		for (int i = 0; i < 4; i++) {
			this.maybeGenerateBlock(level, box, random, 0.6F, 1 + random.nextInt(7), 4, 1 + random.nextInt(7), Blocks.COBWEB.defaultBlockState());
		}
		// its guards
		this.zombie(level, box, 5, 1, 5);
		this.zombie(level, box, 6, 1, 3);
	}

	private void zombie(final WorldGenLevel level, final BoundingBox box, final int x, final int y, final int z) {
		final BlockPos pos = this.getWorldPos(x, y, z);
		if (!box.isInside(pos)) {
			return;
		}
		final Zombie zombie = EntityTypes.ZOMBIE.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		if (zombie == null) {
			return;
		}
		zombie.setPersistenceRequired();
		zombie.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
		zombie.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
		NaniteMobs.set(zombie, true);
		level.addFreshEntityWithPassengers(zombie);
	}

	// ------------------------------------------------------------------ shared

	private void lectern(final WorldGenLevel level, final BoundingBox box, final int x, final int y, final int z, final Direction facing) {
		this.placeBlock(level, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, facing).setValue(LecternBlock.HAS_BOOK, true), x, y, z, box);
		final BlockPos pos = this.getWorldPos(x, y, z);
		if (box.isInside(pos) && level.getBlockEntity(pos) instanceof LecternBlockEntity lectern) {
			lectern.setBook(FieldNotes.book());
		}
	}

	/**
	 * The growth tank, its middle at (x, z): a copper base, glass round a column of water half full, one pane cracked out
	 * above the water, a copper cap, weathered copper lying about, and a few cubes still drifting in the water.
	 */
	private void tank(final WorldGenLevel level, final RandomSource random, final BoundingBox box, final int x, final int y, final int z) {
		final BlockState base = Blocks.CUT_COPPER.weathering().pick(WeatheringCopper.WeatherState.WEATHERED).defaultBlockState();
		final BlockState corner = Blocks.CUT_COPPER.weathering().pick(WeatheringCopper.WeatherState.OXIDIZED).defaultBlockState();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				this.placeBlock(level, dx == 0 && dz == 0 ? Blocks.COPPER_BLOCK.weathering().pick(WeatheringCopper.WeatherState.EXPOSED).defaultBlockState() : base,
					x + dx, y, z + dz, box);
				if (dx != 0 && dz != 0) {
					this.placeBlock(level, corner, x + dx, y + 1, z + dz, box);
				}
			}
		}
		// the water, with glass round it (and round the air above it, but for one cracked-out pane)
		this.placeBlock(level, Blocks.WATER.defaultBlockState(), x, y + 1, z, box);
		final Direction cracked = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			this.placeBlock(level, Blocks.GLASS.defaultBlockState(), x + side.getStepX(), y + 1, z + side.getStepZ(), box);
			if (side != cracked) {
				this.placeBlock(level, Blocks.GLASS.defaultBlockState(), x + side.getStepX(), y + 2, z + side.getStepZ(), box);
			}
		}
		this.placeBlock(level, Blocks.CUT_COPPER_SLAB.weathering().pick(WeatheringCopper.WeatherState.OXIDIZED).defaultBlockState(), x, y + 3, z, box);
		this.placeBlock(level, Blocks.COPPER_GRATE.weathering().pick(WeatheringCopper.WeatherState.WEATHERED).defaultBlockState(), x - 1, y + 2, z - 1, box);
		// the cubes, drifting in the water (tiny glowing lumps of nanites)
		final BlockPos water = this.getWorldPos(x, y + 1, z);
		if (box.isInside(water)) {
			for (int i = 0; i < 3; i++) {
				this.cube(level, water.getX() + 0.3 + random.nextDouble() * 0.4, water.getY() + 0.15 + i * 0.28, water.getZ() + 0.3 + random.nextDouble() * 0.4,
					random);
			}
		}
	}

	private void cube(final WorldGenLevel level, final double x, final double y, final double z, final RandomSource random) {
		final Display.BlockDisplay display = EntityTypes.BLOCK_DISPLAY.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		if (display == null) {
			return;
		}
		final float size = 0.12F + random.nextFloat() * 0.06F;
		display.setBlockState(NestBlocks.LATTICE.defaultBlockState());
		display.setTransformation(new Transformation(new Vector3f(-size / 2.0F, -size / 2.0F, -size / 2.0F),
			new Quaternionf().rotateXYZ(random.nextFloat(), random.nextFloat(), random.nextFloat()), new Vector3f(size, size, size), new Quaternionf()));
		display.snapTo(x, y, z, 0.0F, 0.0F);
		level.addFreshEntityWithPassengers(display);
	}
}
