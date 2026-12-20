package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Disasters;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.jspecify.annotations.Nullable;

/** The last inhabited cottages on the edge of the abandoned town. */
final class BurnedVillage {
	private static final List<String> STYLES = List.of("alpine", "cherry", "desert", "fishing", "hunter", "igloo", "japanese",
		"jungle", "medieval", "mediterranean", "mining", "mushroom", "plains", "savanna", "snowy", "swamp", "taiga", "treetop", "viking");
	private static final int TOWN = 64, SEARCH = 16, RADIUS = 40, MARGIN = SEARCH + RADIUS + 12;

	record Wake(BlockPos feet, float yaw) {}
	private record House(StructurePoolElement piece, Rotation turn, BlockPos origin, BoundingBox box) {}

	private static @Nullable StructureTemplatePool pool(ServerLevel level, BlockPos centre) {
		var biome = level.getBiome(centre);
		var pools = level.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL);
		// Five styles share vanilla village biome tags. The rest use Hearthstead's own.
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (String style : STYLES) {
			var ruins = structures.get(Identifier.fromNamespaceAndPath(Hearthstead.MOD, "ruins_" + style));
			if (ruins.isPresent() && ruins.get().value().biomes().contains(biome)) {
				var found = pools.get(Identifier.fromNamespaceAndPath(Hearthstead.MOD, style + "/ruins"));
				if (found.isPresent() && found.get().value().size() > 0) {
					return found.get().value();
				}
			}
		}
		return pools.get(Identifier.fromNamespaceAndPath(Hearthstead.MOD, "medieval/ruins")).map(h -> h.value()).orElse(null);
	}

	static @Nullable Wake raise(ServerLevel level, BlockPos near, RandomSource random, LifeStory.@Nullable Wanted wanted) {
		// Ask StoryGround for the entire search and the town's fire sweep in one wait. Keep the same centre on retry.
		int reach = LifeStory.BURNING_REACH + SEARCH + 1;
		int x = near.getX(), z = near.getZ();
		if (!Loaded.made(level, x - MARGIN, z - reach, x + TOWN + reach, z + reach)) {
			WrittenStarts.wantArea(level, x - MARGIN, z - reach, x + TOWN + reach, z + reach, wanted);
			return null;
		}
		long deadline = LifeStory.searchDeadline();
		int count = 4 + random.nextInt(3);
		for (int r = 0; r <= SEARCH && System.nanoTime() < deadline; r += 8) {
			for (int dx = -r; dx <= r; dx += 8) {
				for (int dz = -r; dz <= r; dz += 8) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					int y = WaysideInns.groundY(level, x + dx, z + dz);
					int townY = WaysideInns.groundY(level, x + dx + TOWN, z + dz);
					if (y == Integer.MIN_VALUE || townY == Integer.MIN_VALUE || !WrittenStarts.dryUnder(level, x + dx + TOWN, townY, z + dz, 1)) {
						continue;
					}
					BlockPos centre = new BlockPos(x + dx, y, z + dz);
					BlockPos town = new BlockPos(x + dx + TOWN, townY + 1, z + dz);
					StructureTemplatePool pool = pool(level, centre);
					if (pool == null || pool.size() == 0) {
						if (!WrittenStarts.dryUnder(level, centre.getX(), y, centre.getZ(), 1) || !WrittenStarts.standable(level, centre.above())) {
							continue;
						}
						LifeStory.burningVillage(level, town);
						return new Wake(centre.above(), -90);
					}
					List<House> houses = new ArrayList<>();
					House home = site(level, centre, pool, random, houses);
					if (home == null) {
						continue;
					}
					houses.add(home);
					double angle = random.nextDouble() * Math.PI * 2;
					ring(level, centre, pool, random, houses, count, angle);
					if (houses.size() >= 4) {
						return build(level, houses, centre, pool, count, angle, town, random);
					}
				}
			}
		}
		return null;
	}

	/**
	 * Adds houses round {@code centre} up to {@code count}. They keep to the side away from the abandoned town (east), so the
	 * town's streets and houses are seldom in their way; any that still are fail the ground check once the town stands.
	 */
	private static void ring(ServerLevel level, BlockPos centre, StructureTemplatePool pool, RandomSource random, List<House> houses,
		int count, double angle) {
		for (int i = 0; i < 36 && houses.size() < count; i++) {
			double a = angle + i * 2.4;
			int distance = RADIUS - 6 * (i / 12);
			House house = site(level, centre.offset(-(int)Math.round(Math.abs(Math.cos(a)) * distance), 0,
				(int)Math.round(Math.sin(a) * distance)), pool, random, houses);
			if (house != null) {
				houses.add(house);
			}
		}
	}

	private static @Nullable House site(ServerLevel level, BlockPos centre, StructureTemplatePool pool, RandomSource random, List<House> houses) {
		StructurePoolElement piece = pool.getRandomTemplate(random);
		Rotation turn = Rotation.getRandom(random);
		BoundingBox raw = piece.getBoundingBox(level.getStructureTemplateManager(), BlockPos.ZERO, turn);
		int dx = centre.getX() - raw.getCenter().getX(), dz = centre.getZ() - raw.getCenter().getZ();
		BoundingBox foot = raw.moved(dx, 0, dz);
		for (House other : houses) {
			if (other.box().inflatedBy(2).intersects(foot.minX(), foot.minZ(), foot.maxX(), foot.maxZ())) {
				return null;
			}
		}
		int high = groundTop(level, foot);
		if (high == Integer.MIN_VALUE) {
			return null;
		}
		// The ground delta is the first air block over the grass. Fill low edges before placing.
		int dy = high + 1 - Hearthstead.RUIN_GROUND;
		return new House(piece, turn, new BlockPos(dx, dy, dz), foot.moved(0, dy, 0));
	}

	/** The highest ground under {@code foot} if all of it is natural, dry and within two blocks of level; else MIN_VALUE. */
	private static int groundTop(ServerLevel level, BoundingBox foot) {
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		for (int x = foot.minX(); x <= foot.maxX(); x++) {
			for (int z = foot.minZ(); z <= foot.maxZ(); z++) {
				int y = WaysideInns.groundY(level, x, z);
				if (y == Integer.MIN_VALUE || !WrittenStarts.dryUnder(level, x, y, z, Hearthstead.RUIN_GROUND)) {
					return Integer.MIN_VALUE;
				}
				low = Math.min(low, y);
				high = Math.max(high, y);
				if (high - low > 2) {
					return Integer.MIN_VALUE;
				}
			}
		}
		return high;
	}

	private static @Nullable Wake build(ServerLevel level, List<House> planned, BlockPos centre, StructureTemplatePool pool, int count,
		double angle, BlockPos town, RandomSource random) {
		// The town goes up first. Any planned house it now stands on is dropped, and others are looked for in its place.
		LifeStory.burningVillage(level, town);
		List<House> houses = new ArrayList<>();
		for (House h : planned) {
			if (groundTop(level, h.box()) == h.box().minY() + Hearthstead.RUIN_GROUND - 1) {
				houses.add(h);
			}
		}
		if (houses.isEmpty()) {
			House home = site(level, centre, pool, random, houses);
			if (home != null) {
				houses.add(home);
			}
		}
		ring(level, centre, pool, random, houses, count, angle);
		// These single-piece pools have no named jigsaw to attach to. Retain each element's own processors and turn.
		for (House h : houses) {
			WrittenStarts.levelGround(level, h.box(), h.box().minY() + Hearthstead.RUIN_GROUND - 1);
			if (!h.piece().place(level.getStructureTemplateManager(), level, level.structureManager(), level.getChunkSource().getGenerator(),
				h.origin(), h.origin(), h.turn(), h.box(), random, JigsawStructure.DEFAULT_LIQUID_SETTINGS, false)) {
				return null;
			}
		}
		Wake wake = null;
		for (House h : houses) {
			BlockPos feet = indoorFloor(level, h.box(), true);
			if (feet != null && wake == null) {
				wake = new Wake(feet, faceExit(level, h, feet));
			}
		}
		if (wake != null) {
			for (House ruin : houses) {
				burn(level, ruin.box(), wake.feet(), random);
			}
		}
		return wake;
	}

	static @Nullable BlockPos indoorFloor(ServerLevel level, BoundingBox box, boolean ruin) {
		List<BlockPos> anchors = new ArrayList<>();
		List<BlockPos> floors = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(p);
			if (state.is(BlockTags.BEDS) || ruin && (state.is(BlockTags.CAMPFIRES) || state.is(Blocks.FURNACE) || state.is(Hearthstead.STOVES))) {
				anchors.add(p.immutable());
			}
			if (!state.isAir() || p.getX() == box.minX() || p.getX() == box.maxX() || p.getZ() == box.minZ() || p.getZ() == box.maxZ()) {
				continue;
			}
			if (ruin) {
				BlockState floor = level.getBlockState(p.below());
				if (!(floor.is(BlockTags.PLANKS) || floor.is(Blocks.SMOOTH_SANDSTONE) || floor.is(Blocks.TERRACOTTA))) {
					continue;
				}
			} else if (!Seats.roofed(level, p)) {
				continue;
			}
			if (level.getBlockState(p.above()).isAir() && WrittenStarts.standable(level, p)) {
				floors.add(p.immutable());
			}
		}
		BlockPos best = null;
		double score = Double.MAX_VALUE;
		for (BlockPos p : floors) {
			double distance = p.distSqr(box.getCenter());
			for (BlockPos anchor : anchors) {
				if (anchor.getY() == p.getY() && p.distSqr(anchor) <= 9) {
					distance = Math.min(distance, p.distSqr(anchor) - 10);
				}
			}
			if (!ruin && distance >= 0) {
				continue;
			}
			if (distance < score) {
				best = p;
				score = distance;
			}
		}
		if (best == null && ruin) {
			// Some treetop homes have lost the whole upper floor. Lay scorched boards inside the surviving posts.
			BlockPos centre = box.getCenter().atY(box.minY() + Hearthstead.RUIN_GROUND);
			for (BlockPos p : BlockPos.betweenClosed(centre.offset(-2, 0, -2), centre.offset(2, 0, 2))) {
				if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.below()).is(BlockTags.DIRT)) {
					level.setBlock(p.below(), Blocks.DARK_OAK_PLANKS.defaultBlockState(), 3);
					if ((best == null || p.distSqr(centre) < best.distSqr(centre)) && WrittenStarts.standable(level, p)) {
						best = p.immutable();
					}
				}
			}
		}
		return best;
	}

	private static float faceExit(ServerLevel level, House house, BlockPos feet) {
		BoundingBox box = house.box();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), feet.getY(), box.minZ(), box.maxX(), feet.getY(), box.maxZ())) {
			if (level.getBlockState(p).is(BlockTags.DOORS)) {
				return (float)Math.toDegrees(Math.atan2(feet.getX() - p.getX(), p.getZ() - feet.getZ()));
			}
		}
		// The ruins' entrance paths run out through the north edge before rotation, even where the door is gone.
		return house.turn().rotate(Direction.NORTH).toYRot();
	}

	private static void burn(ServerLevel level, BoundingBox box, BlockPos feet, RandomSource random) {
		List<BlockPos> sparks = new ArrayList<>();
		List<BlockPos> ash = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY() + Hearthstead.RUIN_GROUND - 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(p);
			boolean safe = Math.abs(p.getX() - feet.getX()) <= 2 && Math.abs(p.getZ() - feet.getZ()) <= 2;
			if (state.is(Blocks.COBWEB)) {
				level.setBlock(p, safe ? Blocks.AIR.defaultBlockState() : BaseFireBlock.getState(level, p), 3);
			}
			boolean plank = state.is(BlockTags.PLANKS);
			if (plank || state.is(BlockTags.LOGS)) {
				if (random.nextInt(3) == 0) {
					var charred = random.nextInt(12) == 0 ? Blocks.COAL_BLOCK : plank ? Blocks.DARK_OAK_PLANKS : Blocks.STRIPPED_DARK_OAK_LOG;
					level.setBlock(p, charred.withPropertiesOf(state), 3);
				}
				if (!safe && level.getBlockState(p.above()).isAir()) {
					sparks.add(p.above());
				}
			}
			if ((plank || state.is(Blocks.SMOOTH_SANDSTONE) || state.is(Blocks.TERRACOTTA)) && !p.above().equals(feet)
				&& level.getBlockState(p.above()).isAir()) {
				ash.add(p.above());
			}
		}
		for (int i = 0; i < 3 && !sparks.isEmpty(); i++) {
			BlockPos p = sparks.remove(random.nextInt(sparks.size()));
			level.setBlock(p, BaseFireBlock.getState(level, p), 3);
		}
		for (int i = 0; i < 4 && !ash.isEmpty(); i++) {
			BlockPos p = ash.remove(random.nextInt(ash.size()));
			if (level.getBlockState(p).isAir()) {
				level.setBlock(p, Disasters.ASH_LAYER.defaultBlockState(), 3);
			}
		}
	}
}
