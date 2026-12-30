package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.CaseBoardBlock;
import com.jaymospowers.past.CaseRoom;
import com.jaymospowers.power.zfighter.PatrolPost;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

/**
 * Where the Farwatch's Patrol live (Andy's picks, 2026-12-29: "bunks, a canteen, a duty desk and guards on the door on a new floor under the hall",
 * and cells for the crooks): cut out of the rock under {@link FarwatchStation}'s hall, down a stair by its books.
 * <ul>
 * <li>The stair comes down in the duty room, to the west: the desk with its sergeant, and the case board.</li>
 * <li>The canteen's in the middle, with a room off each side: two of bunks, four to a room, and the cells ({@link PatrolCells}).</li>
 * <li>One room of bunks is on whichever side the sun is, with a window on it.</li>
 * </ul>
 * It's built once, onto rocks that stood before it too, and never touched again. Whoever's posted there ({@link PatrolPost}) is in while somebody's near.
 */
public final class PatrolQuarters {
	// ---- tuning ----
	/** The floor's height (from the rock's middle), and the ceiling's. */
	static final int LOW = -9, TOP = -4;
	/** The canteen's half width, where a room off it begins and ends, and half its width. */
	private static final int IN = 4, NEAR = 5, FAR = 13, HALF = 5;
	/** The stair: its two columns, the first step down's z, and how many there are. */
	private static final int STAIR = -9, STAIR_Z = -7, STEPS = 6;
	/** How far out through the rock the window goes. */
	private static final int THROUGH = 24;

	/** On deep space: whether it's there. */
	private static final AttachmentType<Boolean> BUILT = AttachmentRegistry.create(JaymosPowers.id("farwatch_quarters"), b -> b.persistent(Codec.BOOL));

	/** One of the four rooms off the canteen, by the way it lies. */
	private record Room(BlockPos c, Direction out) {
		/** {@code d} out from the middle, {@code w} to the right of the way out, {@code y} over the floor. */
		BlockPos at(int d, int w, int y) {
			return this.c.relative(this.out, d).relative(this.out.getClockWise(), w).above(LOW + y);
		}
	}

	private PatrolQuarters() {
	}

	static void init() {
		// (so its attachment is known as the world loads)
	}

	/** The way the sun is from the rock, of the three the duty room leaves. */
	static Direction sunward(BlockPos c) {
		double x = SpaceFlight.SUN.x - c.getX(), z = SpaceFlight.SUN.z - c.getZ();
		return x > Math.abs(z) ? Direction.EAST : z > 0.0 ? Direction.SOUTH : Direction.NORTH;
	}

	/** The rooms off the canteen, but the duty room's: the bunks with the window, the cells, and the other bunks. */
	private static List<Direction> rooms(BlockPos c) {
		List<Direction> rooms = new ArrayList<>(List.of(sunward(c)));
		for (Direction out : List.of(Direction.EAST, Direction.SOUTH, Direction.NORTH)) {
			if (!rooms.contains(out)) {
				rooms.add(out);
			}
		}
		return rooms;
	}

	/** Beside the {@code i}th bunk (of four) in the room with the window, and which way it is to the window (degrees). */
	public static Vec3 bunk(BlockPos c, int i) {
		return Vec3.atBottomCenterOf(new Room(c, sunward(c)).at(i / 2 == 0 ? 7 : 11, i % 2 == 0 ? 2 : -2, 1));
	}

	/** The middle of that room. */
	public static Vec3 aisle(BlockPos c) {
		return Vec3.atBottomCenterOf(new Room(c, sunward(c)).at(9, 0, 1));
	}

	public static float window(BlockPos c) {
		return sunward(c).toYRot();
	}

	/** In the {@code i}th cell. */
	static Vec3 cell(BlockPos c, int i) {
		return Vec3.atBottomCenterOf(new Room(c, rooms(c).get(1)).at(i / 2 == 0 ? 7 : 11, i % 2 == 0 ? 3 : -3, 1));
	}

	/** Which way somebody in the {@code i}th cell looks out (degrees). */
	static float cellYaw(BlockPos c, int i) {
		Direction right = rooms(c).get(1).getClockWise();
		return (i % 2 == 0 ? right.getOpposite() : right).toYRot();
	}

	/** With somebody in the rock (now and then): it's there, and everyone's at their post. {@code c}: the rock's middle. */
	static void tick(ServerLevel space, BlockPos c) {
		ready(space, c);
		PatrolPost.keep(space, posts(c));
		PatrolCells.keep(space, c);
	}

	/** It's cut, if it wasn't yet. */
	static void ready(ServerLevel space, BlockPos c) {
		if (!space.getAttachedOrElse(BUILT, false)) {
			raise(space, c);
			space.setAttached(BUILT, true);
		}
	}

	/** Whether anybody's at their post. */
	static boolean in() {
		return PatrolPost.at("desk") != null;
	}

	/** Nobody's looking: they go. */
	static void empty() {
		PatrolPost.empty();
		PatrolCells.empty();
	}

	/** Everyone's place: two on the hall's door, one at the desk, the Commander by the board, some at the tables, and two in their rooms. */
	static List<PatrolPost.Post> posts(BlockPos c) {
		Room duty = new Room(c, Direction.WEST), sun = new Room(c, rooms(c).get(0)), other = new Room(c, rooms(c).get(2));
		int hall = FarwatchStation.FLOOR + 1;
		return List.of(new PatrolPost.Post("desk", 2, Vec3.atBottomCenterOf(duty.at(9, -4, 1)), Direction.NORTH.toYRot()),
			new PatrolPost.Post("door_right", 1, Vec3.atBottomCenterOf(c.offset(2, hall, -16)), 180.0F),
			new PatrolPost.Post("door_left", 1, Vec3.atBottomCenterOf(c.offset(-2, hall, -16)), 180.0F),
			new PatrolPost.Post("commander", 4, Vec3.atBottomCenterOf(duty.at(11, 0, 1)), Direction.EAST.toYRot()),
			new PatrolPost.Post("canteen_0", 0, Vec3.atBottomCenterOf(c.offset(2, LOW + 1, 2)), -45.0F),
			new PatrolPost.Post("canteen_1", 1, Vec3.atBottomCenterOf(c.offset(3, LOW + 1, -1)), 180.0F),
			new PatrolPost.Post("canteen_2", 0, Vec3.atBottomCenterOf(c.offset(-2, LOW + 1, 2)), 45.0F),
			new PatrolPost.Post("bunk", 0, Vec3.atBottomCenterOf(other.at(9, 1, 1)), other.out().getOpposite().toYRot()),
			new PatrolPost.Post("window", 3, Vec3.atBottomCenterOf(sun.at(12, 2, 1)), sun.out().toYRot()));
	}

	// ---------------------------------------------------------------- the rock

	static void raise(ServerLevel level, BlockPos c) {
		BlockState wall = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), floor = Blocks.DEEPSLATE_TILES.defaultBlockState(), wood = Blocks.DARK_OAK_PLANKS.defaultBlockState();
		List<Direction> rooms = rooms(c);
		Room duty = new Room(c, Direction.WEST), sun = new Room(c, rooms.get(0)), cells = new Room(c, rooms.get(1)), other = new Room(c, rooms.get(2));
		for (int x = -IN; x <= IN; x++) {
			for (int z = -IN; z <= IN; z++) {
				hollow(level, c.offset(x, LOW, z), Math.abs(x) <= 1 || Math.abs(z) <= 1 ? floor : wood, wall);
			}
		}
		for (Room room : List.of(duty, sun, cells, other)) {
			BlockState under = room == sun || room == other ? wood : floor;
			for (int d = NEAR; d <= FAR; d++) {
				for (int w = -HALF; w <= HALF; w++) {
					boolean door = d == NEAR && Math.abs(w) <= 1;
					if (d > NEAR && d < FAR && Math.abs(w) < HALF || door) {
						hollow(level, room.at(d, w, 0), under, wall);
						if (door) {
							set(level, room.at(d, w, TOP - LOW - 1), wall);
						}
					} else {
						for (int y = 0; y <= TOP - LOW; y++) {
							set(level, room.at(d, w, y), wall);
						}
					}
				}
			}
			lantern(level, room.at(8, 0, TOP - LOW - 1));
			lantern(level, room.at(11, 0, TOP - LOW - 1));
		}
		canteen(level, c);
		duty(level, duty);
		bunks(level, sun);
		bunks(level, other);
		window(level, sun, c);
		cells(level, cells);
		stair(level, c);
	}

	/** A column of the floor at {@code pos}: {@code floor}, air to the ceiling, and the ceiling. */
	private static void hollow(ServerLevel level, BlockPos pos, BlockState floor, BlockState ceiling) {
		set(level, pos, floor);
		for (int y = 1; y < TOP - LOW; y++) {
			set(level, pos.above(y), Blocks.AIR.defaultBlockState());
		}
		set(level, pos.above(TOP - LOW), ceiling);
	}

	/** Tables in three corners, and in the fourth what's for dinner. */
	private static void canteen(ServerLevel level, BlockPos c) {
		BlockPos f = c.above(LOW + 1);
		for (int[] corner : new int[][] {{1, 1}, {-1, 1}, {1, -1}}) {
			int x = corner[0], z = corner[1];
			set(level, f.offset(3 * x, 0, 3 * z), Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
			set(level, f.offset(3 * x, 0, 4 * z), stool(z > 0 ? Direction.SOUTH : Direction.NORTH));
			set(level, f.offset(4 * x, 0, 3 * z), stool(x > 0 ? Direction.EAST : Direction.WEST));
			set(level, f.offset(3 * x, 1, 3 * z), Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.LIT, true));
		}
		set(level, f.offset(-4, 0, -4), Blocks.SMOKER.defaultBlockState().setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, Direction.SOUTH));
		set(level, f.offset(-3, 0, -4), Blocks.CAULDRON.defaultBlockState());
		set(level, f.offset(-4, 0, -3), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
		stock(level, f.offset(-4, 0, -3), new ItemStack(Items.BREAD, 24), new ItemStack(Items.COOKED_COD, 16), new ItemStack(Items.BAKED_POTATO, 16), new ItemStack(Items.PUMPKIN_PIE, 4));
		lantern(level, c.offset(0, TOP - 1, 0));
		lantern(level, c.offset(3, TOP - 1, 0));
		lantern(level, c.offset(-3, TOP - 1, 0));
	}

	private static BlockState stool(Direction back) {
		return Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, back);
	}

	/** The desk along the south wall, with somebody behind it; the board at the end. West is out, so its right is north. */
	private static void duty(ServerLevel level, Room room) {
		for (int d = 8; d <= 10; d++) {
			set(level, room.at(d, -3, 1), (d == 9 ? Blocks.LECTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LecternBlock.FACING, Direction.NORTH)
				: Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP)));
		}
		set(level, room.at(8, -3, 2), Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.LIT, true));
		for (int w = -1; w <= 1; w++) {
			for (int y = 2; y <= 3; y++) {
				set(level, room.at(FAR - 1, w, y), CaseRoom.BOARD.defaultBlockState().setValue(CaseBoardBlock.FACING, Direction.EAST));
			}
		}
		set(level, room.at(FAR - 1, -4, 1), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
	}

	/** Four bunks, their heads to the side walls, and a barrel for each pair's things. */
	private static void bunks(ServerLevel level, Room room) {
		for (int i = 0; i < 4; i++) {
			int d = i / 2 == 0 ? 7 : 11, side = i % 2 == 0 ? 1 : -1;
			Direction head = side > 0 ? room.out().getClockWise() : room.out().getCounterClockWise();
			BlockState bed = Blocks.BED.pick(net.minecraft.world.item.DyeColor.GRAY).defaultBlockState().setValue(BedBlock.FACING, head);
			set(level, room.at(d, 3 * side, 1), bed.setValue(BedBlock.PART, BedPart.FOOT));
			set(level, room.at(d, 4 * side, 1), bed.setValue(BedBlock.PART, BedPart.HEAD));
			if (i < 2) {
				set(level, room.at(9, 4 * side, 1), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
				set(level, room.at(9, 4 * side, 2), Blocks.LANTERN.defaultBlockState());
			}
		}
	}

	/** Glass in the end wall, and a way through the rock outside it that opens as it goes. */
	private static void window(ServerLevel level, Room room, BlockPos c) {
		for (int w = -2; w <= 2; w++) {
			for (int y = 2; y <= 4; y++) {
				set(level, room.at(FAR, w, y), Blocks.GLASS.defaultBlockState());
			}
		}
		for (int d = FAR + 1; d <= THROUGH; d++) {
			int wide = 2 + (d - FAR), more = (d - FAR) / 2;
			for (int w = -wide; w <= wide; w++) {
				for (int y = 2 - more; y <= 4; y++) {
					set(level, room.at(d, w, y), Blocks.AIR.defaultBlockState());
				}
			}
		}
	}

	/** Two cells to a side, barred to the walk between them. */
	private static void cells(ServerLevel level, Room room) {
		List<BlockPos> bars = new ArrayList<>();
		for (int side : new int[] {1, -1}) {
			for (int d = NEAR + 1; d < FAR; d++) {
				for (int y = 1; y < TOP - LOW; y++) {
					bars.add(room.at(d, 2 * side, y));
					if (d == 9) {
						set(level, room.at(d, 3 * side, y), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
						set(level, room.at(d, 4 * side, y), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
					}
				}
			}
			for (int d : new int[] {7, 11}) {
				set(level, room.at(d, 4 * side, 1), Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState());
			}
		}
		for (BlockPos bar : bars) {
			set(level, bar, Blocks.IRON_BARS.defaultBlockState());
		}
		for (BlockPos bar : bars) {
			set(level, bar, Block.updateFromNeighbourShapes(level.getBlockState(bar), level, bar));
		}
	}

	/** Down from the hall by its books, two abreast, through the floor and the duty room's wall. */
	private static void stair(ServerLevel level, BlockPos c) {
		for (int i = 0; i < STEPS; i++) {
			for (int x = STAIR; x <= STAIR + 1; x++) {
				BlockPos step = c.offset(x, FarwatchStation.FLOOR - i, STAIR_Z + i);
				set(level, step, Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
				for (int y = 1; y <= 3; y++) {
					set(level, step.above(y), Blocks.AIR.defaultBlockState());
				}
				for (BlockPos under = step.below(); under.getY() > c.getY() + LOW; under = under.below()) {
					set(level, under, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
				}
			}
		}
		// (a post at each corner of the way down, and a light over it)
		for (int x : new int[] {STAIR - 1, STAIR + 2}) {
			set(level, c.offset(x, FarwatchStation.FLOOR + 1, STAIR_Z + 3), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
			set(level, c.offset(x, FarwatchStation.FLOOR + 2, STAIR_Z + 3), Blocks.LANTERN.defaultBlockState());
		}
	}

	private static void stock(ServerLevel level, BlockPos pos, ItemStack... things) {
		if (level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) {
			for (int i = 0; i < things.length; i++) {
				barrel.setItem(i * 2 + 10, things[i]);
			}
		}
	}

	private static void lantern(ServerLevel level, BlockPos pos) {
		set(level, pos, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}
}
