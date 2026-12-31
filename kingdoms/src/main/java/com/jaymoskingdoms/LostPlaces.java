package com.jaymoskingdoms;

import com.jaymoskingdoms.graveyard.init.TGBlocks;
import com.jaymoskingdoms.inhabitants.fts.Fts;
import com.jaymoskingdoms.night.undead.UnlitPlaces;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Quiet places that are not the Unlit's (Andy's picks p10-p13, b1-b3, 2026-12-18): small scenes of what happened to someone,
 * told by what was left. Raised with the sect's places ({@link UnlitPlaces}: the same rising, spacing and record, the same
 * land-matched building), but anywhere they fit, not only near a crypt (b3).
 * <ul>
 * <li><b>The last stand</b> (p10): a farmhouse with its windows barricaded, arrows in its walls, a hole in its roof, and the
 * family's dog still sitting guard at the door.</li>
 * <li><b>The washed-out bridge</b> (p11): a bridge over a river broken in the middle, a cart on its side in the water below it,
 * its crates caught on both banks downstream.</li>
 * <li><b>The fallen-in dig</b> (p12): a miner's adit in a hillside, its props down and the rock fallen in; a hand under the
 * rocks, an empty canary cage, and the lamp still lit.</li>
 * <li><b>The plague house</b> (p13): a cottage with its door and windows planked across, a cart of shrouded bodies outside,
 * a beak mask on the step, and herbs burnt in the hearth.</li>
 * </ul>
 */
public final class LostPlaces {
	/** A bridge: the river's width it will span (blocks), and how far downstream the crates fetch up. */
	static final int RIVER_LEAST = 7, RIVER_MOST = 22, CRATES_FROM = 9, CRATES_TO = 22;
	/** How many arrows are stuck in the farmhouse's walls, at least and more. */
	static final int ARROWS = 10, ARROWS_MORE = 10;

	private LostPlaces() {
	}

	/** A spot in the ring round {@code player}, free for {@code kind}, on the ground. */
	private static @Nullable BlockPos spot(ServerLevel level, ServerPlayer player, RandomSource random, UnlitPlaces.Kind kind) {
		BlockPos at = VillageStyles.ring(player, random);
		if (!Loaded.made(level, at) || !UnlitPlaces.free(level, at, kind)) {
			return null;
		}
		return at.atY(VillageStyles.groundY(level, at.getX(), at.getZ()));
	}

	// ---- p10: the last stand ---------------------------------------------------------------------------------------------

	public static boolean lastStand(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = spot(level, player, random, UnlitPlaces.Kind.LAST_STAND);
		if (at == null) {
			return false;
		}
		String biome = VillageStyles.biome(level, at);
		if (!VillageStyles.has(biome, "plains", "meadow", "forest", "savanna", "taiga", "birch") || VillageStyles.has(biome, "river", "ocean", "dark")) {
			return false;
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 4), 5, 2)) {
			return false;
		}
		UnlitPlaces.Draw d = UnlitPlaces.Draw.at(level, at, facing, random);
		int w = 3, deep = random.nextBoolean() ? 7 : 8;
		d.level(-w - 2, w + 2, -4, deep + 2, null, 8);
		BlockState wall = d.pal.planks(), log = d.pal.log(), stone = d.pal.wall();
		for (int x = -w; x <= w; x++) {
			for (int z = 0; z <= deep; z++) {
				boolean edge = Math.abs(x) == w || z == 0 || z == deep;
				boolean corner = Math.abs(x) == w && (z == 0 || z == deep);
				d.set(x, 0, z, edge ? stone : wall);
				for (int y = 1; y <= 4; y++) {
					BlockState put = Blocks.AIR.defaultBlockState();
					if (edge) {
						boolean door = z == 0 && x == 0 && y <= 2;
						boolean window = y == 2 && !corner && (z == 0 && Math.abs(x) == 2 || Math.abs(x) == w && z % 3 == 2 || z == deep && x == 0);
						put = door ? Blocks.AIR.defaultBlockState() : window ? d.pal.fence() : corner ? log : y == 1 ? stone : wall;
					}
					d.set(x, y, z, put);
				}
			}
		}
		// the roof, a hole torn in it, what fell through lying on the floor
		int hx = -1 + random.nextInt(2), hz = 2 + random.nextInt(Math.max(1, deep - 4));
		for (int x = -w - 1; x <= w + 1; x++) {
			for (int z = -1; z <= deep + 1; z++) {
				boolean hole = x >= hx && x <= hx + 1 && z >= hz && z <= hz + 1;
				int y = 5 + Math.max(0, w - Math.abs(x)) / 2;
				if (!hole) {
					d.set(x, y, z, d.pal.woodSlab());
				} else if (random.nextBoolean()) {
					d.set(x, 1, z, d.pal.woodSlab(), true);
				}
			}
		}
		// the windows barricaded from inside: the shutters shut, the table and the chest pushed against them
		for (int z = 2; z < deep; z += 3) {
			for (int x : new int[] {-w, w}) {
				d.set(x - Integer.signum(x), 2, z, d.pal.trapdoor().setValue(TrapDoorBlock.OPEN, true)
					.setValue(TrapDoorBlock.FACING, x > 0 ? Direction.WEST : Direction.EAST));
				d.set(x - Integer.signum(x), 1, z, Blocks.BARREL.defaultBlockState(), true);
			}
		}
		for (int x : new int[] {-2, 2}) {
			d.set(x, 2, 1, d.pal.trapdoor().setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, Direction.SOUTH));
		}
		// the door shut, the family's things in the chest at the back
		BlockState door = UnlitPlaces.woodDoor(d.pal).trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		d.set(0, 1, 0, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
		d.set(0, 2, 0, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		d.set(-w + 1, 1, deep - 1, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		if (level.getBlockEntity(d.at(-w + 1, 1, deep - 1)) instanceof Container c) {
			UnlitPlaces.fill(c, random, new ItemStack(Items.BREAD, 2 + random.nextInt(4)), new ItemStack(Items.WHEAT, 4 + random.nextInt(9)),
				new ItemStack(Items.ARROW, 2 + random.nextInt(6)), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.EMERALD, 1 + random.nextInt(3)),
				new ItemStack(Blocks.WOOL.pick(DyeColor.WHITE), 2 + random.nextInt(3)));
		}
		d.set(w - 1, 1, deep - 1, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
		// the arrows: stuck in the front and one side wall, and in the yard before the door
		Direction side = random.nextBoolean() ? Direction.EAST : Direction.WEST;
		int arrows = ARROWS + random.nextInt(ARROWS_MORE);
		for (int i = 0; i < arrows; i++) {
			boolean front = random.nextFloat() < 0.6F;
			Vec3 hit;
			float yaw;
			if (front) {
				hit = d.local(-w + random.nextDouble() * (2 * w + 1), 1.0 + random.nextDouble() * 3.0, -0.15);
				yaw = d.yaw(Direction.NORTH);
			} else {
				int sx = side == Direction.EAST ? w : -w;
				hit = d.local(sx > 0 ? sx + 1.15 : sx - 0.15, 1.0 + random.nextDouble() * 3.0, random.nextDouble() * (deep + 1));
				yaw = d.yaw(side);
			}
			d.stuck(new ItemStack(Items.ARROW), hit, yaw + (random.nextFloat() - 0.5F) * 0.6F, 0.15F + random.nextFloat() * 0.3F);
		}
		for (int i = 0; i < 4; i++) {
			d.stuck(new ItemStack(Items.ARROW), d.top(-3 + random.nextInt(7), -1 - random.nextInt(3)).add(0.0, 0.25, 0.0), random.nextFloat() * 6.28F, 1.1F);
		}
		// the dog, sitting at the door it was left to guard
		Wolf dog = EntityTypes.WOLF.create(level, EntitySpawnReason.STRUCTURE);
		if (dog != null) {
			Vec3 step = d.top(0, -1);
			dog.snapTo(step.x, step.y, step.z, d.yawDegrees(Direction.NORTH), 0.0F);
			dog.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(step)), EntitySpawnReason.STRUCTURE, null);
			dog.setTame(true, true);
			dog.setOrderedToSit(true);
			dog.setInSittingPose(true);
			dog.setPersistenceRequired();
			level.addFreshEntity(dog);
		}
		UnlitPlaces.mark(level, at, UnlitPlaces.Kind.LAST_STAND);
		JaymosKingdoms.LOGGER.info("A farmhouse at {} made its last stand: barricaded, shot full of arrows, and its dog still at the door", at);
		return true;
	}

	// ---- p11: the washed-out bridge --------------------------------------------------------------------------------------

	public static boolean washedBridge(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos ring = VillageStyles.ring(player, random);
		if (!Loaded.made(level, ring) || !VillageStyles.has(VillageStyles.biome(level, ring), "river")) {
			return false;
		}
		int water = surface(level, ring);
		if (water == Integer.MIN_VALUE) {
			return false;
		}
		// the river's crossing here: the way across with banks on both sides at a width a bridge spans
		Direction across = null;
		int toA = 0, toB = 0;
		for (Direction dir : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
			int a = bank(level, ring, dir), b = bank(level, ring, dir.getOpposite());
			if (a > 0 && b > 0 && a + b >= RIVER_LEAST && a + b <= RIVER_MOST) {
				across = dir;
				toA = a;
				toB = b;
				break;
			}
		}
		if (across == null) {
			return false;
		}
		BlockPos bankA = ring.relative(across, toA), bankB = ring.relative(across.getOpposite(), toB);
		BlockPos mid = ring.relative(across, (toA - toB) / 2).atY(water);
		if (!UnlitPlaces.free(level, mid, UnlitPlaces.Kind.WASHED_BRIDGE) || !Loaded.made(level, bankA.relative(across, 6)) || !Loaded.made(level, bankB.relative(across.getOpposite(), 6))) {
			return false;
		}
		int deck = water + 3;
		// (local: x across the river from bank B to bank A, z downstream)
		UnlitPlaces.Draw d = UnlitPlaces.Draw.fixed(level, mid, across.getCounterClockWise(), random);
		int half = (toA + toB) / 2 + 3;
		int gap = 2 + random.nextInt(3), g1 = gap / 2, g2 = gap - g1 - 1;
		for (int x = -half; x <= half; x++) {
			if (x >= -g1 && x <= g2) {
				continue;
			}
			for (int z = -1; z <= 1; z++) {
				d.set(x, deck - water, z, z == 0 || random.nextFloat() < 0.85F ? d.pal.planks() : Blocks.AIR.defaultBlockState());
				for (int y = deck - water + 1; y <= deck - water + 3; y++) {
					d.set(x, y, z, Blocks.AIR.defaultBlockState(), true);
				}
			}
			if (random.nextFloat() < 0.8F) {
				d.set(x, deck - water + 1, -1, d.pal.fence());
			}
			if (random.nextFloat() < 0.8F) {
				d.set(x, deck - water + 1, 1, d.pal.fence());
			}
		}
		// the piers: down to the river bed at the broken ends and near each bank
		for (int x : new int[] {-half + 2, -g1 - 2, g2 + 2, half - 2}) {
			for (int z : new int[] {-1, 1}) {
				for (int y = deck - water - 1; y >= -12; y--) {
					BlockPos p = d.at(x, y, z);
					BlockState s = level.getBlockState(p);
					if (!s.isAir() && level.getFluidState(p).isEmpty() && !s.canBeReplaced()) {
						break;
					}
					level.setBlock(p, d.pal.log(), Block.UPDATE_CLIENTS);
				}
			}
		}
		// the broken ends: planks hanging down into the gap
		for (int x : new int[] {-g1 - 1, g2 + 1}) {
			d.set(x, deck - water - 1, 0, d.pal.trapdoor().setValue(TrapDoorBlock.OPEN, true)
				.setValue(TrapDoorBlock.FACING, x > 0 ? Direction.EAST : Direction.WEST), true);
		}
		// the cart on its side in the water below the gap, a little downstream
		int cz = 3 + random.nextInt(3);
		for (int x = -1; x <= 1; x++) {
			d.set(x, 0, cz, d.pal.woodSlab().trySetValue(BlockStateProperties.WATERLOGGED, true));
			d.set(x, 0, cz + 1, d.pal.trapdoor().setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, Direction.NORTH)
				.trySetValue(BlockStateProperties.WATERLOGGED, true));
		}
		d.stuck(new ItemStack(Items.SPRUCE_TRAPDOOR), d.local(1.6, 0.4, cz + 0.5), 0.0F, 0.0F);
		d.stuck(new ItemStack(Items.SPRUCE_TRAPDOOR), d.local(-1.6, 0.4, cz + 0.5), 0.0F, 0.0F);
		// its crates, caught on both banks downstream
		int crates = 3 + random.nextInt(3);
		for (int i = 0; i < crates; i++) {
			int z = CRATES_FROM + random.nextInt(CRATES_TO - CRATES_FROM);
			int sign = random.nextBoolean() ? 1 : -1;
			BlockPos edge = shore(level, d, sign, z, half + 6);
			if (edge == null) {
				continue;
			}
			level.setBlock(edge, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random)), Block.UPDATE_ALL);
			if (level.getBlockEntity(edge) instanceof Container c) {
				UnlitPlaces.fill(c, random, cargo(random), cargo(random), random.nextBoolean() ? cargo(random) : new ItemStack(Items.STICK, 2));
			}
		}
		UnlitPlaces.mark(level, mid, UnlitPlaces.Kind.WASHED_BRIDGE);
		JaymosKingdoms.LOGGER.info("The bridge at {} washed out under a cart: the cart is in the river and its crates are on the banks downstream", mid);
		return true;
	}

	/** What a carter was taking to market. */
	private static ItemStack cargo(RandomSource random) {
		return switch (random.nextInt(7)) {
			case 0 -> new ItemStack(Items.WHEAT, 8 + random.nextInt(17));
			case 1 -> new ItemStack(Blocks.WOOL.pick(DyeColor.WHITE), 4 + random.nextInt(9));
			case 2 -> new ItemStack(Items.IRON_INGOT, 2 + random.nextInt(5));
			case 3 -> new ItemStack(Items.POTATO, 6 + random.nextInt(11));
			case 4 -> new ItemStack(Items.LEATHER, 3 + random.nextInt(6));
			case 5 -> new ItemStack(Items.EMERALD, 1 + random.nextInt(4));
			default -> new ItemStack(Items.PAPER, 4 + random.nextInt(9));
		};
	}

	/** The water's top at {@code at}'s column, or MIN_VALUE if it's not open water. */
	private static int surface(ServerLevel level, BlockPos at) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, at).below();
		return level.getFluidState(top).isSource() || !level.getFluidState(top).isEmpty() ? top.getY() : Integer.MIN_VALUE;
	}

	/** How far from {@code at} toward {@code dir} the water ends on dry land (blocks), or 0 if not within a span. */
	private static int bank(ServerLevel level, BlockPos at, Direction dir) {
		for (int i = 1; i <= RIVER_MOST; i++) {
			BlockPos p = at.relative(dir, i);
			if (!Loaded.made(level, p)) {
				return 0;
			}
			if (surface(level, p) == Integer.MIN_VALUE) {
				return i;
			}
		}
		return 0;
	}

	/** The first dry ground (the block over it) from the river's middle out on side {@code sign}, at downstream {@code z}. */
	private static @Nullable BlockPos shore(ServerLevel level, UnlitPlaces.Draw d, int sign, int z, int reach) {
		for (int i = 1; i <= reach; i++) {
			BlockPos column = d.at(i * sign, 0, z);
			if (!Loaded.made(level, column)) {
				return null;
			}
			if (surface(level, column) == Integer.MIN_VALUE) {
				BlockPos on = column.atY(VillageStyles.groundY(level, column.getX(), column.getZ()) + 1);
				return level.getBlockState(on).canBeReplaced() && level.getFluidState(on).isEmpty() ? on : null;
			}
		}
		return null;
	}

	// ---- p12: the fallen-in dig ------------------------------------------------------------------------------------------

	public static boolean fallenDig(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = spot(level, player, random, UnlitPlaces.Kind.FALLEN_DIG);
		if (at == null) {
			return false;
		}
		Direction into = null;
		for (Direction dir : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
			BlockPos up = at.relative(dir, 5);
			if (Loaded.made(level, up) && VillageStyles.groundY(level, up.getX(), up.getZ()) >= at.getY() + 4
				&& Outliers.flat(level, at.relative(dir.getOpposite(), 2), 2, 1)) {
				into = dir;
				break;
			}
		}
		if (into == null) {
			return false;
		}
		UnlitPlaces.Draw d = UnlitPlaces.Draw.at(level, at, into.getOpposite(), random);
		int deep = 6 + random.nextInt(3), fallFrom = 3;
		BlockState log = d.pal.log(), fence = d.pal.fence();
		for (int z = 0; z <= deep; z++) {
			for (int x = -1; x <= 1; x++) {
				for (int y = 1; y <= 3; y++) {
					d.set(x, y, z, Blocks.AIR.defaultBlockState());
				}
				d.set(x, 0, z, Blocks.GRAVEL.defaultBlockState());
			}
			// a rail down the middle to where the rock came down
			if (z < fallFrom) {
				d.set(0, 1, z, Blocks.RAIL.defaultBlockState());
			}
		}
		// the props: a frame at the mouth still standing, the next one down
		for (int x : new int[] {-1, 1}) {
			d.set(x, 1, 0, log);
			d.set(x, 2, 0, log);
		}
		for (int x = -1; x <= 1; x++) {
			d.set(x, 3, 0, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.X));
		}
		// the fall: rock and gravel heaped from the second frame back, its props broken under it
		for (int z = fallFrom; z <= deep; z++) {
			int high = z == fallFrom ? 1 + random.nextInt(2) : 3;
			for (int x = -1; x <= 1; x++) {
				for (int y = 1; y <= high; y++) {
					d.set(x, y, z, (random.nextFloat() < 0.5F ? Blocks.GRAVEL : random.nextBoolean() ? Blocks.COBBLESTONE : Blocks.STONE).defaultBlockState());
				}
			}
		}
		d.set(-1, 1, fallFrom - 1, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.Z), false);
		d.set(1, 2, fallFrom - 1, fence);
		d.set(1, 1, fallFrom - 1, Blocks.GRAVEL.defaultBlockState());
		// the hand under the rocks
		d.set(0, 1, fallFrom - 1, TGBlocks.SKELETON_HAND.get().defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		// the lamp still lit at the mouth, the canary's cage empty and open beside it, the pick dropped
		d.set(-1, 1, 1, Blocks.LANTERN.defaultBlockState(), true);
		d.stuck(new ItemStack(Items.IRON_BARS), d.local(1.5, 1.2, 1.5), d.yaw(Direction.EAST), 0.0F, 0.45F);
		d.stuck(new ItemStack(Items.FEATHER), d.local(1.2, 1.04, 1.1), random.nextFloat() * 6.28F, 1.5708F, 0.35F);
		d.stuck(new ItemStack(Items.IRON_PICKAXE), d.local(0.5, 1.04, 0.8), random.nextFloat() * 6.28F, 1.5708F, 0.8F);
		// the spoil heap outside
		d.heap(random.nextBoolean() ? -3 : 3, -2, Blocks.GRAVEL.defaultBlockState(), 2);
		UnlitPlaces.mark(level, at, UnlitPlaces.Kind.FALLEN_DIG);
		JaymosKingdoms.LOGGER.info("A dig at {} fell in on its miner: the props gave way, and the lamp is still burning at the mouth", at);
		return true;
	}

	// ---- p13: the plague house -------------------------------------------------------------------------------------------

	public static boolean plagueHouse(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = spot(level, player, random, UnlitPlaces.Kind.PLAGUE_HOUSE);
		if (at == null) {
			return false;
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 4), 5, 2)) {
			return false;
		}
		UnlitPlaces.Draw d = UnlitPlaces.Draw.at(level, at, facing, random);
		int w = 3, deep = 6 + random.nextInt(2);
		d.level(-w - 3, w + 3, -5, deep + 1, null, 8);
		BlockState wall = d.pal.wall(), log = d.pal.log(), planks = d.pal.planks();
		for (int x = -w; x <= w; x++) {
			for (int z = 0; z <= deep; z++) {
				boolean edge = Math.abs(x) == w || z == 0 || z == deep;
				boolean corner = Math.abs(x) == w && (z == 0 || z == deep);
				d.set(x, 0, z, edge ? wall : planks);
				for (int y = 1; y <= 4; y++) {
					boolean door = z == 0 && x == 0 && y <= 2;
					boolean window = y == 2 && !corner && (z == 0 && Math.abs(x) == 2 || Math.abs(x) == w && z == deep / 2);
					d.set(x, y, z, !edge || door ? Blocks.AIR.defaultBlockState() : window ? planks : corner ? log : wall);
				}
			}
		}
		for (int x = -w - 1; x <= w + 1; x++) {
			for (int z = -1; z <= deep + 1; z++) {
				d.set(x, 5 + Math.max(0, w - Math.abs(x)) / 2, z, d.pal.woodSlab());
			}
		}
		// the door shut, and planked across from outside: boards over the doorway, and the windows boarded too
		BlockState door = UnlitPlaces.woodDoor(d.pal).trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		d.set(0, 1, 0, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
		d.set(0, 2, 0, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		for (int y = 1; y <= 2; y++) {
			d.set(0, y, -1, d.pal.trapdoor().setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, Direction.NORTH));
		}
		d.board(d.pal.planks(), d.local(0.5, 1.5, -0.12), d.yaw(Direction.NORTH), 0.6F);
		d.board(d.pal.planks(), d.local(0.5, 2.3, -0.12), d.yaw(Direction.NORTH), -0.5F);
		// the hearth inside, the herbs burnt in it; the beds where they lay
		d.set(0, 1, deep - 1, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
		d.set(0, 2, deep - 1, Blocks.AIR.defaultBlockState());
		d.stuck(new ItemStack(Items.DRIED_KELP), d.local(0.3, 1.47, deep - 0.6), random.nextFloat() * 6.28F, 1.5708F, 0.4F);
		d.stuck(new ItemStack(Items.CHARCOAL), d.local(0.7, 1.47, deep - 0.4), random.nextFloat() * 6.28F, 1.5708F, 0.4F);
		d.stuck(new ItemStack(Items.WHEAT), d.local(0.5, 1.49, deep - 0.5), random.nextFloat() * 6.28F, 1.5708F, 0.4F);
		for (int x : new int[] {-w + 1, w - 1}) {
			d.set(x, 1, 2, Blocks.CARPET.pick(DyeColor.WHITE).defaultBlockState());
			d.set(x, 1, 3, Blocks.CARPET.pick(DyeColor.WHITE).defaultBlockState());
		}
		// the beak mask left on the step
		ItemStack mask = Fts.PLAGUE_DOCTOR_MASK != null ? new ItemStack(Fts.PLAGUE_DOCTOR_MASK) : new ItemStack(Items.LEATHER_HELMET);
		d.stuck(mask, d.top(1, -2).add(0.0, 0.2, 0.0), d.yaw(Direction.NORTH) + 0.4F, 0.0F, 0.6F);
		// the cart of the shrouded dead outside, waiting to go
		int cx = random.nextBoolean() ? -w - 2 : w + 2;
		for (int z = 0; z <= 2; z++) {
			d.set(cx, d.g(cx, z) + 1, z, d.pal.woodSlab().trySetValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
		}
		d.set(cx, d.g(cx, -1) + 1, -1, d.pal.fence());
		int bodies = 2 + random.nextInt(2);
		for (int i = 0; i < bodies; i++) {
			Vec3 on = d.local(cx + 0.5, d.g(cx, 1) + 2.0 + i * 0.32, 1.5);
			d.shroud(on, d.yaw(Direction.NORTH) + (random.nextFloat() - 0.5F) * 0.3F);
		}
		UnlitPlaces.mark(level, at, UnlitPlaces.Kind.PLAGUE_HOUSE);
		JaymosKingdoms.LOGGER.info("A plague house stands at {}: planked shut with its dead on a cart outside", at);
		return true;
	}

	/** The kinds raised here (b3: anywhere they fit). */
	static final List<UnlitPlaces.Kind> KINDS = List.of(UnlitPlaces.Kind.LAST_STAND, UnlitPlaces.Kind.WASHED_BRIDGE, UnlitPlaces.Kind.FALLEN_DIG,
		UnlitPlaces.Kind.PLAGUE_HOUSE);
}
