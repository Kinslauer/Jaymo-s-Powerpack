package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The mountain sanctum (Black Panther port, row D1): a Mage site, one of the {@link Outliers}. High on a peak
 * ({@link #MIN_Y} or more, in a peaks or snowy slopes biome) a small open sanctum of stone brick under a slab roof, with
 * an amethyst altar, and behind it the chest that keeps its relic: the {@link WayRing wayfarer's ring}, with a few of its
 * keeper's things. Rare ({@link #CHANCE} when a site is found), and no other within {@link #APART} blocks.
 */
final class MountainShrine {
	/** The chance when a high site is found; no other this near (blocks); the ground must be at least this high. */
	static final float CHANCE = 0.3F;
	static final double APART = 1200.0;
	static final int MIN_Y = 120;
	/** The relic's chest, as an offset in {@link #design}. */
	static final int[] CHEST = {3, 1, 5};

	private MountainShrine() {
	}

	/** One rises near {@code player}, if the land is right (from {@link Outliers}' rising). */
	static boolean rise(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = VillageStyles.ring(player, random);
		if (!Loaded.made(level, at) || !VillageStyles.has(VillageStyles.biome(level, at), "peaks", "snowy_slopes") || random.nextFloat() >= CHANCE
			|| VillageStyles.groundY(level, at.getX(), at.getZ()) < MIN_Y || Outliers.near(level, at, Outliers.Kind.MOUNTAIN_SHRINE, APART) > 0
			|| !Outliers.free(level, at, Outliers.Kind.MOUNTAIN_SHRINE)) {
			return false;
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 3), 4, 4)) {
			return false;
		}
		CampBuildings.Placer placer = Outliers.stamp(level, design(), at, facing);
		if (level.getBlockEntity(placer.at(CHEST[0], CHEST[1], CHEST[2])) instanceof ChestBlockEntity chest) {
			chest.setItem(0, new ItemStack(WayRing.RING));
			chest.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 3 + random.nextInt(5)));
			chest.setItem(2, new ItemStack(Items.ENDER_PEARL, 1 + random.nextInt(3)));
			chest.setItem(3, new ItemStack(Items.CANDLE, 2 + random.nextInt(3)));
			chest.setItem(4, new ItemStack(Items.BOOK, 1 + random.nextInt(2)));
			chest.setChanged();
		}
		Outliers.mark(level, at, Outliers.Kind.MOUNTAIN_SHRINE, -1);
		JaymosKingdoms.LOGGER.info("A mountain sanctum rose at {}: a wizard kept it where the well runs close under the rock", at);
		return true;
	}

	/** The sanctum (7 x 7, 6 high): a stone-brick floor, a pillar at each corner, low walls open at the front, a slab roof, an amethyst altar, the relic's chest behind it. */
	static Blueprint design() {
		Buildings.Sketch s = new Buildings.Sketch("mountain_sanctum", 7, 7, 7);
		BlockState floor = OutlyingDesigns.b(Blocks.STONE_BRICKS), pillar = OutlyingDesigns.b(Blocks.CHISELED_STONE_BRICKS);
		BlockState wall = OutlyingDesigns.b(Blocks.STONE_BRICK_WALL), roof = OutlyingDesigns.b(Blocks.STONE_BRICK_SLAB);
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				s.set(x, 0, z, (x + z) % 3 == 0 ? OutlyingDesigns.b(Blocks.CRACKED_STONE_BRICKS) : floor);
				boolean corner = (x == 0 || x == 6) && (z == 0 || z == 6);
				boolean edge = x == 0 || x == 6 || z == 0 || z == 6;
				for (int y = 1; y <= 4; y++) {
					s.set(x, y, z, corner ? pillar : edge && y == 1 && z != 0 ? wall : OutlyingDesigns.b(Blocks.AIR));
				}
				s.set(x, 5, z, edge ? OutlyingDesigns.b(Blocks.STONE_BRICKS) : roof);
			}
		}
		// the altar, with candles on it, and the chest behind it
		s.set(3, 1, 3, OutlyingDesigns.b(Blocks.AMETHYST_BLOCK));
		s.set(3, 2, 3, OutlyingDesigns.b(Blocks.AMETHYST_CLUSTER));
		s.set(2, 1, 3, OutlyingDesigns.b(Blocks.POLISHED_ANDESITE));
		s.set(4, 1, 3, OutlyingDesigns.b(Blocks.POLISHED_ANDESITE));
		s.set(2, 2, 3, OutlyingDesigns.b(Blocks.CANDLE));
		s.set(4, 2, 3, OutlyingDesigns.b(Blocks.CANDLE));
		s.set(CHEST[0], CHEST[1], CHEST[2], OutlyingDesigns.b(Blocks.CHEST));
		s.set(1, 1, 5, OutlyingDesigns.b(Blocks.BOOKSHELF));
		s.set(5, 1, 5, OutlyingDesigns.b(Blocks.BOOKSHELF));
		s.set(3, 4, 3, OutlyingDesigns.b(Blocks.LANTERN));
		return s.done();
	}
}
