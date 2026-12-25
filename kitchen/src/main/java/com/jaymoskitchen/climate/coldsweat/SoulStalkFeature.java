/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * common/world/feature/SoulStalkFeature.java and data/cold_sweat/worldgen/configured_feature/soul_stalk.json), GNU General
 * Public License v3: see kitchen/src/main/resources/LICENSE_cold_sweat. An unofficial Fabric port, with Mikul's blessing
 * (2026-12-24).
 * Changed: written as 26.3's Feature record with Cold Sweat's configured numbers built in (20 tries, 2 to 6 stalks,
 * spread 12 across and 8 up, a soul sand disk 4 wide and 2 high with decay 0.2) instead of a feature config; the disk
 * replaces Kitchen's tag jaymoskitchen:soul_sand_replaceable; heights come from the world's random.
 */
package com.jaymoskitchen.climate.coldsweat;

import com.jaymoskitchen.climate.ColdSweatSoul;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/** A clump of 2 to 6 soul stalks on soul sand, laying a rough disk of soul sand where the ground isn't any. */
public record SoulStalkFeature() implements Feature {
	public static final MapCodec<SoulStalkFeature> CODEC = MapCodec.unit(new SoulStalkFeature());

	static final int TRIES = 20, MIN_COUNT = 2, MAX_COUNT = 6, SPREAD_XZ = 12, SPREAD_Y = 8;
	static final int DISK_WIDTH = 4, DISK_HEIGHT = 2;
	static final double DISK_DECAY = 0.2;

	@Override
	public MapCodec<SoulStalkFeature> codec() {
		return CODEC;
	}

	private static boolean isAirOrLeaves(WorldGenLevel level, BlockPos pos) {
		return level.getBlockState(pos).isAir() || level.getBlockState(pos).is(BlockTags.LEAVES);
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		Block stalk = ColdSweatSoul.SOUL_STALK;
		BlockPos.MutableBlockPos pos = origin.mutable();
		int successes = 0;
		for (int t = 0; t < TRIES; t++) {
			pos.set(origin).move(random.nextInt(SPREAD_XZ) - SPREAD_XZ / 2, random.nextInt(SPREAD_Y) - SPREAD_Y / 2,
				random.nextInt(SPREAD_XZ) - SPREAD_XZ / 2);
			// find the ground
			int startY = pos.getY();
			int minHeight = level.getMinY();
			int maxHeight = level.getMaxY() + 1;
			for (int i = -10; i < 10; i++) {
				pos.setY(startY + i);
				if (pos.getY() < minHeight) {
					continue;
				}
				if (pos.getY() > maxHeight) {
					break;
				}
				if (level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below())) {
					break;
				}
			}
			// a disk of soul sand under the stalk if it needs one
			if (!level.getBlockState(pos.below()).is(ColdSweatSoul.GROWS_ON)) {
				placeDisk(level, pos, random);
			}
			if (level.getBlockState(pos.below()).is(ColdSweatSoul.GROWS_ON) && level.getBlockState(pos.above()).isAir()) {
				level.setBlock(pos, stalk.defaultBlockState().setValue(SoulStalkBlock.SECTION, SoulStalkBlock.Section.BASE), Block.UPDATE_CLIENTS);
				int height = random.nextInt(5) + 2;
				for (int i = 0; i < height && isAirOrLeaves(level, pos.above()); i++) {
					pos.move(0, 1, 0);
					level.setBlock(pos, stalk.defaultBlockState().setValue(SoulStalkBlock.SECTION, SoulStalkBlock.randomMidsection(random)),
						Block.UPDATE_CLIENTS);
				}
				level.setBlock(pos, stalk.defaultBlockState().setValue(SoulStalkBlock.SECTION, SoulStalkBlock.Section.TOP), Block.UPDATE_CLIENTS);
				successes++;
				if (successes >= MAX_COUNT || successes >= MIN_COUNT && random.nextInt(MAX_COUNT - MIN_COUNT) == 0) {
					break;
				}
			}
		}
		return successes > 0;
	}

	private static void placeDisk(WorldGenLevel level, BlockPos pos, RandomSource random) {
		for (int x = -DISK_WIDTH; x <= DISK_WIDTH; x++) {
			for (int y = -DISK_HEIGHT; y <= DISK_HEIGHT; y++) {
				for (int z = -DISK_WIDTH; z <= DISK_WIDTH; z++) {
					double dx = (double) x / DISK_WIDTH, dy = (double) y / DISK_HEIGHT, dz = (double) z / DISK_WIDTH;
					if (dx * dx + dy * dy + dz * dz >= 1) {
						continue;
					}
					BlockPos diskPos = pos.offset(x, y, z);
					double distance = Math.sqrt(diskPos.distSqr(pos));
					// Cold Sweat's blend: a random chance that thins toward the rim
					double distFactor = random.nextDouble() * (1.0 - Mth.clamp(distance / DISK_WIDTH, 0.0, 1.0));
					if ((distance <= 1 || distFactor > DISK_DECAY) && level.getBlockState(diskPos).is(ColdSweatSoul.SOUL_SAND_REPLACEABLE)) {
						level.setBlock(diskPos, Blocks.SOUL_SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}
}
