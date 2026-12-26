package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Places Chimera's Knights' converted village additions (markets, wells, animal pens, decors) and clan cemeteries
 * beside newly raised Blossom villages and towns on Mohknee (ck-5). Our own Blossom village buildings, graves and
 * ruins stay; his villager and iron golem pieces are skipped.
 */
public final class BlossomPlaces {
	private static final Identifier WELL = JaymosKingdoms.id("ck5/village/well");
	private static final Identifier MARKET = JaymosKingdoms.id("ck5/village/market");
	private static final Identifier BRAZIER = JaymosKingdoms.id("ck5/village/brazier");
	private static final Identifier HAY_STACK = JaymosKingdoms.id("ck5/village/hay_stack");
	private static final Identifier SHRINE = JaymosKingdoms.id("ck5/village/shrine");
	private static final Identifier CRIMSON_CEMETERY = JaymosKingdoms.id("ck5/crimson_cemetery");
	private static final Identifier EBON_CEMETERY = JaymosKingdoms.id("ck5/ebon_cemetery");

	private BlossomPlaces() {
	}

	/** Adds a well, market, animal pen, small decors and a clan cemetery around a newly founded Blossom village. */
	public static void dressVillage(ServerLevel level, Faction faction, BlockPos bell, Direction gate, RandomSource random) {
		// Well & small decors just outside the inner ring
		placeNear(level, WELL, bell, 14, 22, 6, random, false);
		placeNear(level, BRAZIER, bell, 12, 18, 4, random, false);
		placeNear(level, HAY_STACK, bell, 18, 26, 4, random, false);
		if (random.nextBoolean()) {
			placeNear(level, SHRINE, bell, 22, 32, 4, random, false);
		}
		// Market square on clear ground near the village edge
		placeNear(level, MARKET, bell, 28, 42, 6, random, true);
		// Animal pen (fir fence enclosure with livestock — no villager or iron golem templates)
		placeAnimalPen(level, bell, random);
		// Clan cemetery beside the village, matching its colour
		boolean ebon = faction.color() == DyeColor.BLACK || faction.color() == DyeColor.GRAY;
		placeNear(level, ebon ? EBON_CEMETERY : CRIMSON_CEMETERY, bell, 44, 66, 8, random, true);
	}

	private static boolean placeNear(ServerLevel level, Identifier templateId, BlockPos center, int minDist, int maxDist, int tries,
			RandomSource random, boolean underfill) {
		Optional<StructureTemplate> opt = level.getStructureTemplateManager().get(templateId);
		if (opt.isEmpty()) {
			return false;
		}
		StructureTemplate template = opt.get();
		for (int i = 0; i < tries; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = minDist + random.nextInt(Math.max(1, maxDist - minDist + 1));
			int x = center.getX() + (int)Math.round(Math.cos(angle) * r);
			int z = center.getZ() + (int)Math.round(Math.sin(angle) * r);
			BlockPos probe = new BlockPos(x, center.getY(), z);
			if (!Loaded.made(level, probe)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos ground = new BlockPos(x, y - 1, z);
			if (!level.getFluidState(ground).isEmpty() || !level.getFluidState(ground.above()).isEmpty()) {
				continue;
			}
			if (Math.abs(y - center.getY()) > 10) {
				continue;
			}
			Rotation rot = Rotation.getRandom(random);
			Vec3i size = template.getSize(rot);
			BlockPos corner = new BlockPos(x - size.getX() / 2, y, z - size.getZ() / 2);
			if (!Loaded.made(level, corner) || !Loaded.made(level, corner.offset(size.getX(), 0, size.getZ()))) {
				continue;
			}
			if (underfill) {
				fillFoundation(level, corner, size.getX(), size.getZ());
			}
			StructurePlaceSettings settings = new StructurePlaceSettings()
				.setRotation(rot)
				.setRandom(random)
				.addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
			if (template.placeInWorld(level, corner, corner, settings, random, Block.UPDATE_CLIENTS)) {
				return true;
			}
		}
		return false;
	}

	private static void fillFoundation(ServerLevel level, BlockPos corner, int sx, int sz) {
		BlockState dirt = Blocks.DIRT.defaultBlockState();
		for (int dx = 0; dx < sx; dx++) {
			for (int dz = 0; dz < sz; dz++) {
				for (int dy = 1; dy <= 5; dy++) {
					BlockPos p = corner.offset(dx, -dy, dz);
					BlockState s = level.getBlockState(p);
					if (s.isAir() || !s.getFluidState().isEmpty() || s.is(BlockTags.REPLACEABLE)) {
						level.setBlock(p, dirt, Block.UPDATE_CLIENTS);
					} else {
						break;
					}
				}
			}
		}
	}

	private static void placeAnimalPen(ServerLevel level, BlockPos center, RandomSource random) {
		for (int i = 0; i < 6; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = 24 + random.nextInt(14);
			int x = center.getX() + (int)Math.round(Math.cos(angle) * r);
			int z = center.getZ() + (int)Math.round(Math.sin(angle) * r);
			if (!Loaded.made(level, new BlockPos(x, center.getY(), z))) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos origin = new BlockPos(x, y, z);
			if (!level.getFluidState(origin.below()).isEmpty() || Math.abs(y - center.getY()) > 8) {
				continue;
			}
			BlockState fence = BlossomWilds.FIR_FENCE.defaultBlockState();
			BlockState gate = BlossomWilds.FIR_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH);
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					BlockPos p = origin.offset(dx, 0, dz);
					level.setBlock(p.below(), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
						level.setBlock(p, (dx == 0 && dz == 3) ? gate : fence, Block.UPDATE_CLIENTS);
					}
				}
			}
			level.setBlock(origin.offset(-2, 0, -2), Blocks.HAY_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(origin.offset(2, 0, -2), Blocks.WATER_CAULDRON.defaultBlockState(), Block.UPDATE_CLIENTS);
			int kind = random.nextInt(4);
			int count = 2 + random.nextInt(2);
			for (int k = 0; k < count; k++) {
				BlockPos at = origin.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
				switch (kind) {
					case 0 -> EntityTypes.COW.spawn(level, at, EntitySpawnReason.STRUCTURE);
					case 1 -> EntityTypes.SHEEP.spawn(level, at, EntitySpawnReason.STRUCTURE);
					case 2 -> EntityTypes.PIG.spawn(level, at, EntitySpawnReason.STRUCTURE);
					default -> EntityTypes.HORSE.spawn(level, at, EntitySpawnReason.STRUCTURE);
				}
			}
			return;
		}
	}
}
