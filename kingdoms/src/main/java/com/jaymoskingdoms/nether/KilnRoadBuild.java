package com.jaymoskingdoms.nether;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

/**
 * The blocks of the Kiln Road's bridgehead ({@link KilnRoad}), set out in a {@link FortBuildings.Frame}: {@code a} across
 * (right of the road), {@code b} along the road towards the broken span, {@code y} up from the deck. From the back:
 * <ul>
 * <li><b>The approach</b> ({@code b} -12 to -9): the bridge deck, its left parapet worn into a groove by lead chains (a
 * chain laid along it), and a hitching rail over magma at the gate, too hot for an ordinary horse.</li>
 * <li><b>The fork</b> (-8 to -4): the tollhouse on the left (the shift tally on a lectern, the spare winch pin in the
 * barrel beside it) and the hot stable on the right, where the burning steeds stand.</li>
 * <li><b>Work and home</b> (-3 to 4): the loading floor on the left (wart beds, the storehouse, the blaze tower, an iron
 * grate over the blaze spawner and the long stair down to it); the common oven on the right with its gallery, the
 * cleric's place by the hearth, the tinkerer's bench of spent fittings, and two houses whose doors open onto it.</li>
 * <li><b>The far end</b> (5 to 12): the deck runs on between parapets, past a lava-side gate, to the winch that has lost
 * its pin and the edge where the first span fell.</li>
 * <li><b>The gap</b> (13 to 19) and <b>the far landing</b> (20 to 24): a channel of lava with the ruin of the first span
 * still hanging from one hinge, and a pier beyond with the reverse of the tally on a lectern.</li>
 * </ul>
 */
final class KilnRoadBuild {
	/** The square levelled round the centre (blocks), and how far the road reaches past it. */
	static final int RADIUS = 12, FAR = 24;
	/** The gap the first span fell into, and the far landing ({@code b}). */
	static final int GAP_FROM = 13, GAP_TO = 19, LANDING_TO = 24;
	/** Where the winch stands ({@code a}, {@code b}). */
	static final int WINCH_A = 2, WINCH_B = 11;

	/** Where the bridgehead's people stand: the cleric by the hearth, the tinkerer at his bench, then the rest. */
	record Layout(BlockPos winch, BlockPos hearth, List<BlockPos> posts, List<BlockPos> stalls) {
	}

	private KilnRoadBuild() {
	}

	/** Builds the bridgehead round {@code center} (deck level), the road running out towards {@code road}. */
	static Layout build(ServerLevel level, BlockPos center, Direction road, RandomSource random, ItemStack pin, ItemStack tally,
		ItemStack reverse) {
		FortBuildings.Frame f = new FortBuildings.Frame(level, center, road);
		f.groundwork(RADIUS, Blocks.NETHER_BRICKS.defaultBlockState(), Blocks.NETHER_BRICKS.defaultBlockState());
		BlockState bricks = Blocks.NETHER_BRICKS.defaultBlockState();
		BlockState chainAlong = Blocks.IRON_CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, road.getAxis());
		BlockState chainUp = Blocks.IRON_CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y);
		BlockState fence = Blocks.NETHER_BRICK_FENCE.defaultBlockState();
		BlockState lantern = Blocks.LANTERN.defaultBlockState();

		// the deck, worn polished down the middle where the trains went
		for (int a = -RADIUS; a <= RADIUS; a++) {
			for (int b = -RADIUS; b <= RADIUS; b++) {
				float roll = random.nextFloat();
				f.set(a, 0, b, Math.abs(a) <= 1 ? Blocks.POLISHED_BLACKSTONE.defaultBlockState()
					: roll < 0.12F ? Blocks.CRACKED_NETHER_BRICKS.defaultBlockState() : bricks);
			}
		}

		// ---- the approach: parapets, the groove the lead chains wore, the hitching rail -------------------------------
		for (int b = -RADIUS; b <= -9; b++) {
			f.set(-3, 1, b, bricks);
			f.set(3, 1, b, bricks);
			f.set(-3, 2, b, chainAlong);
		}
		for (int b = -11; b <= -9; b++) {
			f.set(2, 0, b, Blocks.MAGMA_BLOCK.defaultBlockState());
			f.set(2, 1, b, fence);
		}
		f.set(3, 2, -9, lantern);

		// ---- the tollhouse (left) --------------------------------------------------------------------------------------
		room(f, -8, -4, -8, -4, 4, Blocks.NETHER_BRICKS.defaultBlockState());
		// its door, onto the road
		f.set(-4, 1, -6, Blocks.AIR.defaultBlockState());
		f.set(-4, 2, -6, Blocks.AIR.defaultBlockState());
		BlockPos lectern = f.pos(-7, 1, -6);
		level.setBlock(lectern, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, f.right).setValue(LecternBlock.HAS_BOOK, true),
			Block.UPDATE_ALL);
		if (level.getBlockEntity(lectern) instanceof LecternBlockEntity desk) {
			desk.setBook(tally);
		}
		// the spare pin, hanging beside the tally
		barrel(level, f.pos(-7, 1, -7), road, pin, new ItemStack(Items.IRON_NUGGET, 3 + random.nextInt(4)));
		f.set(-7, 3, -7, chainUp);
		f.set(-6, 4, -6, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

		// ---- the hot stable (right) -------------------------------------------------------------------------------------
		for (int a = 4; a <= 8; a++) {
			for (int b = -8; b <= -4; b++) {
				f.set(a, 0, b, Blocks.SOUL_SOIL.defaultBlockState());
				boolean edge = a == 8 || b == -8 || b == -4;
				if (edge) {
					f.set(a, 1, b, fence);
				}
			}
		}
		f.set(8, 2, -8, lantern);
		f.set(8, 2, -4, lantern);
		f.set(7, 1, -6, Blocks.LAVA_CAULDRON.defaultBlockState());

		// ---- the loading floor (left) -----------------------------------------------------------------------------------
		for (int a = -8; a <= -7; a++) {
			for (int b = -2; b <= 1; b++) {
				f.set(a, 0, b, Blocks.SOUL_SAND.defaultBlockState());
				f.set(a, 1, b, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, random.nextInt(NetherWartBlock.MAX_AGE + 1)));
			}
		}
		barrel(level, f.pos(-5, 1, 2), road, new ItemStack(Items.NETHER_WART, 4 + random.nextInt(6)), new ItemStack(Items.MAGMA_CREAM, 1 + random.nextInt(3)));
		barrel(level, f.pos(-5, 1, 3), road, new ItemStack(Items.COAL, 4 + random.nextInt(8)), new ItemStack(Items.QUARTZ, 3 + random.nextInt(6)));
		f.set(-6, 1, 3, Blocks.BARREL.defaultBlockState());
		// the blaze tower over the loading floor
		for (int y = 1; y <= 9; y++) {
			f.set(-8, y, 3, bricks);
		}
		f.set(-8, 10, 3, Blocks.NETHERRACK.defaultBlockState());
		f.set(-8, 11, 3, Blocks.FIRE.defaultBlockState());
		spawnerRoom(level, f, road, random);

		// ---- the common oven and its gallery (right) ----------------------------------------------------------------------
		for (int a = 3; a <= 6; a++) {
			for (int b = -3; b <= 4; b++) {
				f.set(a, 0, b, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
			}
		}
		// the oven: blast furnaces round a magma heart, a chimney over it
		f.set(5, 0, -1, Blocks.MAGMA_BLOCK.defaultBlockState());
		f.set(5, 0, 0, Blocks.MAGMA_BLOCK.defaultBlockState());
		f.set(5, 1, -1, Blocks.BLAST_FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, f.right.getOpposite()));
		f.set(5, 1, 0, Blocks.BLAST_FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, f.right.getOpposite()));
		f.set(6, 1, -1, bricks);
		f.set(6, 1, 0, bricks);
		for (int y = 2; y <= 6; y++) {
			f.set(5, y, -1, bricks);
			f.set(5, y, 0, bricks);
		}
		f.set(5, 7, 0, Blocks.CAMPFIRE.defaultBlockState());
		BlockPos hearth = f.pos(4, 1, 0);
		// the tinkerer's bench: spent fittings off a fire cannon
		f.set(4, 1, 3, Blocks.ANVIL.defaultBlockState());
		barrel(level, f.pos(5, 1, 3), road, new ItemStack(Items.IRON_NUGGET, 6 + random.nextInt(8)), new ItemStack(Items.FIRE_CHARGE, 2 + random.nextInt(3)));
		f.set(6, 1, 3, chainAlong);
		// two houses, doors onto the gallery: a warm stone to sleep on and a chest of their own
		house(level, f, -3, 0, random);
		house(level, f, 1, 4, random);
		f.set(3, 3, -3, Blocks.LANTERN.defaultBlockState());
		f.set(3, 2, -3, fence);
		f.set(3, 1, -3, fence);

		// ---- the far end: parapets, the lava-side gate, the winch ---------------------------------------------------------
		for (int b = 5; b <= RADIUS; b++) {
			f.set(-3, 1, b, fence);
			if (b < 8 || b > 9) {
				f.set(3, 1, b, fence);
			}
		}
		f.set(-3, 2, 6, lantern);
		f.set(-3, 2, 11, lantern);
		// the lava beside the road, which a burning steed takes as stone: the gate opens straight onto it
		for (int a = 4; a <= 7; a++) {
			for (int b = 5; b <= RADIUS; b++) {
				lavaColumn(f, a, b);
			}
		}
		BlockPos winch = f.pos(WINCH_A, 1, WINCH_B);
		level.setBlock(winch, Blocks.GRINDSTONE.defaultBlockState().setValue(GrindstoneBlock.FACE, AttachFace.FLOOR).setValue(GrindstoneBlock.FACING, f.right),
			Block.UPDATE_ALL);
		f.set(WINCH_A, 1, WINCH_B + 1, chainAlong);

		// ---- the gap the first span fell into, and the ruin still hanging from one hinge -----------------------------------
		for (int a = -7; a <= 7; a++) {
			for (int b = GAP_FROM; b <= LANDING_TO; b++) {
				for (int y = 1; y <= FortBuildings.CLEAR_HEIGHT; y++) {
					f.set(a, y, b, Blocks.AIR.defaultBlockState());
				}
				if (b <= GAP_TO) {
					lavaColumn(f, a, b);
				}
			}
		}
		for (int a = 4; a <= 7; a++) {
			lavaColumn(f, a, GAP_FROM - 1);
		}
		// a brick rim round the lava, so none of it runs off down the slope
		for (int a = -8; a <= 8; a++) {
			for (int b = GAP_FROM; b <= GAP_TO + 1; b++) {
				if (Math.abs(a) == 8 || b == GAP_TO + 1 && Math.abs(a) > 3) {
					for (int y = -3; y <= 0; y++) {
						f.set(a, y, b, bricks);
					}
				}
			}
		}
		f.set(-1, -1, GAP_FROM, chainUp);
		f.set(-1, 0, GAP_FROM, chainUp);
		f.set(-1, -1, GAP_FROM + 1, Blocks.NETHER_BRICK_SLAB.defaultBlockState());
		f.set(0, -1, GAP_FROM + 1, Blocks.NETHER_BRICK_SLAB.defaultBlockState());
		f.set(-1, -2, GAP_FROM + 2, Blocks.CRACKED_NETHER_BRICKS.defaultBlockState());

		// ---- the far landing, the tally's other side waiting on it --------------------------------------------------------
		for (int a = -3; a <= 3; a++) {
			for (int b = GAP_TO + 1; b <= LANDING_TO; b++) {
				for (int y = -FortBuildings.FILL_DEPTH; y <= 0; y++) {
					f.set(a, y, b, bricks);
				}
				if (Math.abs(a) == 3 || b == LANDING_TO) {
					f.set(a, 1, b, fence);
				}
			}
		}
		f.set(3, 2, LANDING_TO, lantern);
		f.set(-3, 2, LANDING_TO, lantern);
		BlockPos far = f.pos(0, 1, LANDING_TO - 1);
		level.setBlock(far, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, road.getOpposite()).setValue(LecternBlock.HAS_BOOK, true),
			Block.UPDATE_ALL);
		if (level.getBlockEntity(far) instanceof LecternBlockEntity desk) {
			desk.setBook(reverse);
		}

		List<BlockPos> posts = List.of(hearth, f.pos(4, 1, 2), f.pos(0, 1, -6), f.pos(-5, 1, 0), f.pos(0, 1, 8));
		List<BlockPos> stalls = List.of(f.pos(6, 1, -7), f.pos(6, 1, -5));
		return new Layout(winch, f.pos(0, 1, 0), posts, stalls);
	}

	/** Lowers the repair span across the gap: a deck of brick between chain-hung rails. */
	static void mend(ServerLevel level, BlockPos center, Direction road) {
		FortBuildings.Frame f = new FortBuildings.Frame(level, center, road);
		BlockState chainUp = Blocks.IRON_CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y);
		for (int b = GAP_FROM; b <= GAP_TO; b++) {
			for (int a = -1; a <= 1; a++) {
				f.set(a, 0, b, Blocks.NETHER_BRICKS.defaultBlockState());
				f.set(a, -1, b, Blocks.NETHER_BRICKS.defaultBlockState());
			}
			f.set(-2, 0, b, Blocks.NETHER_BRICK_SLAB.defaultBlockState());
			f.set(2, 0, b, Blocks.NETHER_BRICK_SLAB.defaultBlockState());
			f.set(-2, 1, b, Blocks.NETHER_BRICK_FENCE.defaultBlockState());
			f.set(2, 1, b, Blocks.NETHER_BRICK_FENCE.defaultBlockState());
			if (b == GAP_FROM || b == GAP_TO || b == (GAP_FROM + GAP_TO) / 2) {
				f.set(-2, 2, b, chainUp);
				f.set(2, 2, b, chainUp);
			}
		}
	}

	/** The room under the loading floor: a blaze spawner seen through an iron grate, and the long stair down to it. */
	private static void spawnerRoom(ServerLevel level, FortBuildings.Frame f, Direction road, RandomSource random) {
		for (int a = -8; a <= -3; a++) {
			for (int b = -4; b <= 2; b++) {
				for (int y = -6; y <= -1; y++) {
					boolean wall = a == -8 || a == -3 || b == -4 || b == 2 || y == -6;
					f.set(a, y, b, wall ? Blocks.NETHER_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
				}
			}
		}
		// the grate in the loading floor
		for (int a = -6; a <= -5; a++) {
			for (int b = -1; b <= 0; b++) {
				f.set(a, 0, b, Blocks.IRON_BARS.defaultBlockState());
			}
		}
		BlockPos spawner = f.pos(-6, -5, 0);
		level.setBlock(spawner, Blocks.SPAWNER.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(spawner) instanceof SpawnerBlockEntity cage) {
			cage.setEntityId(EntityTypes.BLAZE, random);
			cage.setChanged();
		}
		// the long stair, down from the loading floor's back corner
		BlockState step = Blocks.NETHER_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, road.getOpposite());
		f.set(-4, 0, -3, Blocks.AIR.defaultBlockState());
		f.set(-4, 0, -2, Blocks.AIR.defaultBlockState());
		f.set(-4, -1, -3, step);
		f.set(-4, -2, -2, step);
		f.set(-4, -3, -1, step);
		f.set(-4, -4, 0, step);
		f.set(-7, -2, -3, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		f.set(-7, -1, -3, Blocks.NETHER_BRICKS.defaultBlockState());
	}

	/** A house from {@code b0} to {@code b1}, between the gallery and the edge, its door onto the gallery. */
	private static void house(ServerLevel level, FortBuildings.Frame f, int b0, int b1, RandomSource random) {
		room(f, 7, 11, b0, b1, 3, Blocks.RED_NETHER_BRICKS.defaultBlockState());
		int door = (b0 + b1) / 2;
		f.set(7, 1, door, Blocks.AIR.defaultBlockState());
		f.set(7, 2, door, Blocks.AIR.defaultBlockState());
		// a warm stone bed: no bed rests in the Nether
		f.set(10, 0, door, Blocks.MAGMA_BLOCK.defaultBlockState());
		f.set(10, 1, door, Blocks.SMOOTH_BASALT.defaultBlockState());
		f.set(9, 1, door, Blocks.CARPET.pick(DyeColor.RED).defaultBlockState());
		barrel(level, f.pos(10, 1, b0 + 1 == door ? b1 - 1 : b0 + 1), f.forward,
			new ItemStack(Items.COOKED_PORKCHOP, 1 + random.nextInt(3)), new ItemStack(Items.GOLD_NUGGET, 2 + random.nextInt(6)));
		f.set(9, 3, door, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
	}

	/** Walls {@code height} high round the box, a slab roof over it, the inside cleared. */
	private static void room(FortBuildings.Frame f, int a0, int a1, int b0, int b1, int height, BlockState wall) {
		for (int a = a0; a <= a1; a++) {
			for (int b = b0; b <= b1; b++) {
				boolean edge = a == a0 || a == a1 || b == b0 || b == b1;
				for (int y = 1; y <= height; y++) {
					f.set(a, y, b, edge ? wall : Blocks.AIR.defaultBlockState());
				}
				f.set(a, height + 1, b, Blocks.NETHER_BRICK_SLAB.defaultBlockState());
			}
		}
	}

	/** Lava two deep with its surface a block under the deck, on a brick bed. */
	private static void lavaColumn(FortBuildings.Frame f, int a, int b) {
		f.set(a, 0, b, Blocks.AIR.defaultBlockState());
		f.set(a, -1, b, Blocks.LAVA.defaultBlockState());
		f.set(a, -2, b, Blocks.LAVA.defaultBlockState());
		f.set(a, -3, b, Blocks.NETHER_BRICKS.defaultBlockState());
	}

	/** A barrel at {@code pos}, opening towards {@code facing}, holding {@code goods}. */
	private static void barrel(ServerLevel level, BlockPos pos, Direction facing, ItemStack... goods) {
		level.setBlock(pos, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, facing), Block.UPDATE_ALL);
		if (level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) {
			for (int i = 0; i < goods.length; i++) {
				barrel.setItem(i, goods[i]);
			}
			barrel.setChanged();
		}
	}
}
