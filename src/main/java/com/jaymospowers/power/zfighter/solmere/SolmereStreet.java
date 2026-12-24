package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The street at the bottom of the carved sea ({@link SolmereBell}): where the last of the rock came out, off the shore of the
 * homeland, in a deep place the map has there. Its sides go down as straight as a cellar's, signed in gold hands, a hundred of them
 * on the city's side and three hundred on the other. The far crew kept their tools in the low houses; two of those have floors
 * above their doors, so there is still air under their roofs. At the end of it is a landing, with a post and a bell.
 * <p>
 * It is cut and laid once, a few columns a tick, when someone is first near ({@link #tend}). Nothing round it is told, so no water
 * moves.
 */
final class SolmereStreet {
	/** The floor's corner in the world (west, floor, north), and how long, wide and deep it is inside its walls. */
	static final BlockPos AT = new BlockPos(164, 19, -573);
	static final int LONG = 48, WIDE = 26, SEA = 62;
	/** From the floor up to the sea's top. */
	private static final int DEEP = SEA - AT.getY();
	/** The walls are this thick, and stand at least this high where the ground beside them is lower. */
	private static final int THICK = 2, WALL_LEAST = 14;
	/** Laid this many columns a tick, once someone is this near. */
	private static final int COLUMNS = 48;
	static final double NEAR = 110.0;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
	/** The way down the middle. */
	private static final int LANE_FROM = 11, LANE_TO = 14;
	/** The landing: from here on, and how much higher than the street. */
	private static final int LANDING = 41, STEP_UP = 2;
	/** The bell, and the head of its post, where its rope is tied. */
	private static final BlockPos BELL = new BlockPos(44, 6, 12), KNOT = new BlockPos(45, 8, 12);
	/** The hands: ten to a row. */
	private static final int CITY_ROWS = 10, FAR_ROWS = 30, HANDS = 10;
	private static final int[] GOLDS = {0xFFD45A, 0xF2BE3E, 0xE0A92E, 0xFFE07A};
	static final String THING_TAG = "jaymospowers_solmere_street";

	/** A house: its corner, how long and deep it is outside, whether its door is in its south side, and whether it is dry inside. */
	private record House(int x, int z, int w, int d, boolean south, boolean dry) {
		boolean over(int px, int pz) {
			return px >= x && px < x + w && pz >= z && pz < z + d;
		}

		int door() {
			return x + w / 2;
		}
	}

	/** The one with a table laid for the morning is the second. */
	private static final List<House> HOUSES = List.of(new House(4, 3, 7, 6, true, false), new House(17, 2, 8, 7, true, true), new House(31, 3, 7, 6, true, false),
		new House(10, 17, 7, 6, false, false), new House(25, 17, 7, 7, false, true));
	/** A house's walls are this high, with its roof on top; a dry one's floor is this high, and its door's head as well. */
	private static final int WALLS = 5, DRY_FLOOR = 2;

	/** On Solmere: how far it has been laid (columns), {@link #DONE} once it stands. */
	static final AttachmentType<Integer> LAID = AttachmentRegistry.create(JaymosPowers.id("solmere_street"), builder -> builder.persistent(Codec.INT));
	private static final int SPAN = LONG + 2 * THICK, BREADTH = WIDE + 2 * THICK, DONE = SPAN * BREADTH + 1;

	private SolmereStreet() {
	}

	static void init() {
		// (its attachment is known before any world is read)
	}

	static boolean stands(ServerLevel level) {
		return level.getAttachedOrElse(LAID, 0) >= DONE;
	}

	static BlockPos bell() {
		return AT.offset(BELL);
	}

	/** Lays some more of it, if its ground is there. */
	static void tend(ServerLevel level) {
		int laid = level.getAttachedOrElse(LAID, 0);
		if (laid >= DONE || !level.hasChunksAt(AT.offset(-16, 0, -16), AT.offset(LONG + 16, 0, WIDE + 16))) {
			return;
		}
		level.setAttached(LAID, lay(level, AT, laid, COLUMNS));
	}

	/** Lays the next {@code columns} of it with its corner at {@code at}, {@code from} on; how far that is. */
	static int lay(ServerLevel level, BlockPos at, int from, int columns) {
		int to = Math.min(SPAN * BREADTH, from + columns);
		for (int i = from; i < to; i++) {
			column(level, at, i / BREADTH - THICK, i % BREADTH - THICK);
		}
		if (to < SPAN * BREADTH) {
			return to;
		}
		furnish(level, at);
		return DONE;
	}

	/** A number for a place, the same every time. */
	private static int hash(int x, int y, int z) {
		int h = x * 73428767 ^ y * 912931 ^ z * 42317861;
		h = (h ^ h >>> 13) * 1274126177;
		return (h ^ h >>> 16) & 0x7FFFFFFF;
	}

	private static BlockState wet(BlockState state) {
		return state.trySetValue(BlockStateProperties.WATERLOGGED, true);
	}

	private static void column(ServerLevel level, BlockPos at, int x, int z) {
		boolean wall = x < 0 || z < 0 || x >= LONG || z >= WIDE;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		if (wall) {
			int ground = 0;
			for (int y = DEEP; y > 0; y--) {
				if (solid(level.getBlockState(p.setWithOffset(at, x, y, z)))) {
					ground = y;
					break;
				}
			}
			// (where it stands free of the ground its head is broken)
			int high = Math.max(ground, WALL_LEAST + hash(x, 0, z) % 3);
			boolean inner = x >= -1 && z >= -1 && x <= LONG && z <= WIDE;
			for (int y = -1; y <= high; y++) {
				p.setWithOffset(at, x, y, z);
				if (inner || !solid(level.getBlockState(p))) {
					level.setBlock(p, cut(x, y, z), FLAGS);
				}
			}
			return;
		}
		level.setBlock(p.setWithOffset(at, x, -1, z), Blocks.STONE.defaultBlockState(), FLAGS);
		for (int y = 0; y <= DEEP; y++) {
			BlockState want = inside(x, y, z);
			p.setWithOffset(at, x, y, z);
			if (level.getBlockState(p) != want) {
				level.setBlock(p, want, FLAGS);
			}
		}
	}

	private static boolean solid(BlockState state) {
		return !state.isAir() && state.getFluidState().isEmpty();
	}

	/** The cut rock: courses as deep as a pick reaches, with a ledge left between them. */
	private static BlockState cut(int x, int y, int z) {
		int h = hash(x, y, z) % 100;
		if (Math.floorMod(y, 6) == 5) {
			return (h < 70 ? Blocks.POLISHED_ANDESITE : Blocks.POLISHED_TUFF).defaultBlockState();
		}
		if (y < 4 && h < 22) {
			return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
		}
		return (h < 46 ? Blocks.SMOOTH_STONE : h < 68 ? Blocks.STONE : h < 86 ? Blocks.ANDESITE : h < 95 ? Blocks.TUFF : Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
	}

	/** What belongs at a place inside the walls: the floor, a house, the landing, or water. */
	private static BlockState inside(int x, int y, int z) {
		for (House house : HOUSES) {
			if (house.over(x, z)) {
				BlockState of = house(house, x - house.x(), y, z - house.z());
				if (of != null) {
					return of;
				}
			}
		}
		BlockState landing = landing(x, y, z);
		if (landing != null) {
			return landing;
		}
		int h = hash(x, y, z) % 100;
		if (y == 0) {
			if (z >= LANE_FROM && z <= LANE_TO) {
				return (h < 34 ? Blocks.COBBLESTONE : h < 56 ? Blocks.MOSSY_COBBLESTONE : h < 78 ? Blocks.STONE_BRICKS : h < 88 ? Blocks.CRACKED_STONE_BRICKS : Blocks.GRAVEL)
					.defaultBlockState();
			}
			return (h < 40 ? Blocks.STONE : h < 62 ? Blocks.ANDESITE : h < 82 ? Blocks.GRAVEL : h < 92 ? Blocks.SAND : Blocks.TUFF).defaultBlockState();
		}
		boolean beside = z == LANE_FROM - 1 || z == LANE_TO + 1;
		if (y == 1 && beside && x % 7 == 3) {
			// (what light there is down here grows along the way)
			return wet(Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 1 + h % 3));
		}
		if (y == 1 && !beside && (z < LANE_FROM || z > LANE_TO)) {
			// (spoil they never cleared)
			if (h < 4) {
				return Blocks.COBBLESTONE.defaultBlockState();
			}
			if (h < 9) {
				return wet(Blocks.COBBLESTONE_SLAB.defaultBlockState());
			}
			if (h < 24) {
				return Blocks.SEAGRASS.defaultBlockState();
			}
		}
		if ((z == 0 || z == WIDE - 1) && y > 1 && y < 18 && h < 3) {
			return lichen(z == 0 ? Direction.NORTH : Direction.SOUTH, true);
		}
		return Blocks.WATER.defaultBlockState();
	}

	private static BlockState lichen(Direction on, boolean wet) {
		return Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(on), true).setValue(BlockStateProperties.WATERLOGGED, wet);
	}

	/** One of the houses, from its own corner; null for the water over it. */
	private static @Nullable BlockState house(House house, int x, int y, int z) {
		int w = house.w() - 1, d = house.d() - 1, h = hash(x + house.x() * 31, y, z + house.z() * 17) % 100;
		boolean side = x == 0 || z == 0 || x == w || z == d, corner = (x == 0 || x == w) && (z == 0 || z == d);
		int front = house.south() ? d : 0;
		boolean door = z == front && x == house.door() - house.x();
		// (the drowned ones have lost some of their heads)
		boolean broken = !house.dry() && x > w / 2 && h < 45;
		if (y == 0) {
			return (h < 60 ? Blocks.STONE_BRICKS : h < 80 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
		}
		if (y > WALLS + 1) {
			return null;
		}
		if (y == WALLS + 1) {
			return broken ? Blocks.WATER.defaultBlockState()
				: house.dry() ? (h < 70 ? Blocks.DEEPSLATE_TILES : Blocks.CRACKED_DEEPSLATE_TILES).defaultBlockState()
				: wet((h < 70 ? Blocks.DEEPSLATE_TILE_SLAB : Blocks.COBBLED_DEEPSLATE_SLAB).defaultBlockState());
		}
		if (door && y <= DRY_FLOOR) {
			return Blocks.WATER.defaultBlockState();
		}
		if (corner) {
			return Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
		}
		if (side) {
			if (y == WALLS && broken || !house.dry() && y == 3 && z == front && (x == 1 || x == w - 1)) {
				return Blocks.WATER.defaultBlockState();
			}
			return (h < 45 ? Blocks.COBBLESTONE : h < 65 ? Blocks.STONE_BRICKS : h < 82 ? Blocks.MOSSY_COBBLESTONE : Blocks.ANDESITE).defaultBlockState();
		}
		if (!house.dry()) {
			return Blocks.WATER.defaultBlockState();
		}
		// (up through the well inside the door, onto the floor, and the air is where they left it)
		boolean well = x == house.door() - house.x() && z == (house.south() ? d - 1 : 1);
		if (y <= DRY_FLOOR) {
			return well ? Blocks.WATER.defaultBlockState() : y == DRY_FLOOR ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
		}
		return dry(house, x, y - DRY_FLOOR, z, w, d);
	}

	/** Inside a dry house, {@code y} from 1 over its floor. */
	private static BlockState dry(House house, int x, int y, int z, int w, int d) {
		boolean laid = house == HOUSES.get(1);
		int back = house.south() ? 1 : d - 1;
		if (laid) {
			if (y == 1 && z == 3 && (x == 3 || x == 4)) {
				return Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
			}
			if (y == 1 && z == 3 && (x == 2 || x == 5)) {
				return Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, x == 2 ? Direction.WEST : Direction.EAST);
			}
			if (y == 1 && z == 1 && x == 1) {
				return Blocks.BARREL.defaultBlockState();
			}
		} else {
			if (y == 1 && z == back && x < 3) {
				return (x == 2 ? Blocks.CRAFTING_TABLE : Blocks.BARREL).defaultBlockState();
			}
			if (y == 2 && z == back && x == 1) {
				return Blocks.BARREL.defaultBlockState();
			}
		}
		if (y == 2 && x == w - 1 && z == back) {
			return lichen(Direction.EAST, false);
		}
		if (y == 3 && x == 1 && z == d / 2) {
			return lichen(Direction.UP, false);
		}
		return Blocks.AIR.defaultBlockState();
	}

	/** The landing, its steps, its post, and the bell. */
	private static @Nullable BlockState landing(int x, int y, int z) {
		boolean across = z >= LANE_FROM - 3 && z <= LANE_TO + 3;
		if (!across || x < LANDING - STEP_UP) {
			return null;
		}
		int h = hash(x, y, z) % 100;
		if (x < LANDING) {
			// (two steps up to it)
			int step = x - (LANDING - STEP_UP) + 1;
			if (y == step) {
				return wet(Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
			}
			return y < step ? Blocks.STONE_BRICKS.defaultBlockState() : null;
		}
		if (y <= STEP_UP) {
			return (y < STEP_UP || h < 55 ? Blocks.STONE_BRICKS : h < 75 ? Blocks.POLISHED_ANDESITE : h < 90 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS)
				.defaultBlockState();
		}
		BlockPos p = new BlockPos(x, y, z);
		if (p.equals(BELL)) {
			return hung(Direction.EAST);
		}
		if (x == KNOT.getX() && z == KNOT.getZ() && y <= KNOT.getY()) {
			return y == KNOT.getY() ? wet(Blocks.DARK_OAK_FENCE.defaultBlockState()) : Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
		}
		if (z == KNOT.getZ() && y == BELL.getY() + 1 && x >= BELL.getX() - 1 && x < KNOT.getX()) {
			return Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		}
		if (y == STEP_UP + 1 && x == LONG - 1 && (z == LANE_FROM - 3 || z == LANE_TO + 3)) {
			return wet(Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 4));
		}
		return null;
	}

	/** A bell hung from what is over it. */
	static BlockState hung(Direction facing) {
		return Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING).setValue(BellBlock.FACING, facing);
	}

	// ---- what is hung, laid and signed ------------------------------------------------------------------------------------------

	private static void furnish(ServerLevel level, BlockPos at) {
		knot(level, at);
		// (the city's hundred to the south, and the far crew's three hundred to the north)
		hands(level, at, CITY_ROWS, 5, false);
		hands(level, at, FAR_ROWS, 6, true);
		House laid = HOUSES.get(1);
		Vec3 table = Vec3.atLowerCornerOf(at.offset(laid.x() + 3, DRY_FLOOR + 2, laid.z() + 3));
		for (double[] place : new double[][] {{0.2, 0.5}, {0.75, 0.2}, {1.25, 0.8}, {1.8, 0.5}}) {
			thing(level, table.add(place[0], 0.03, place[1]), Items.BOWL, 0.42F, 90.0F, (float)(place[0] * 200.0), 0.0F);
		}
		// (somebody's other shirt)
		thing(level, Vec3.atLowerCornerOf(at.offset(laid.x() + 6, DRY_FLOOR + 1, laid.z() + 1)).add(0.95, 1.2, 3.5), Items.LEATHER_CHESTPLATE, 0.8F, 0.0F, 90.0F, 0.0F);
		// (and tools, where they were put down)
		int[][] tools = {{4, 3, 1}, {31, 3, 1}, {10, 17, 1}, {25, 17, DRY_FLOOR + 1}};
		for (int[] t : tools) {
			Vec3 wall = Vec3.atLowerCornerOf(at.offset(t[0] + 1, t[2], t[1]));
			thing(level, wall.add(0.12, 0.55, 2.4), Items.IRON_PICKAXE, 0.9F, 0.0F, 90.0F, 225.0F);
			thing(level, wall.add(0.1, 0.5, 3.5), Items.IRON_SHOVEL, 0.9F, 0.0F, 90.0F, 220.0F);
		}
	}

	/** The rope, tied up at the head of the post. */
	private static void knot(ServerLevel level, BlockPos at) {
		LeashFenceKnotEntity.getOrCreateKnot(level, at.offset(KNOT));
	}

	/** The bell is gone from its post, and the knot with it; or both are back. */
	static void bell(ServerLevel level, boolean there) {
		if (there) {
			level.setBlock(bell(), hung(Direction.EAST), FLAGS);
			knot(level, AT);
		} else {
			level.setBlock(bell(), Blocks.WATER.defaultBlockState(), FLAGS);
			LeashFenceKnotEntity.getKnot(level, AT.offset(KNOT)).ifPresent(LeashFenceKnotEntity::discard);
		}
	}

	private static void hands(ServerLevel level, BlockPos at, int rows, int across, boolean far) {
		double apart = (LONG - 6.0) / across;
		for (int i = 0; i < rows; i++) {
			int h = hash(i, far ? 1 : 0, 77);
			double x = 3.0 + apart * (i % across + 0.5) + (h % 100 - 50) * 0.006, y = (far ? 8.2 : 8.8) + (i / across) * 1.15 + (h / 100 % 100 - 50) * 0.003;
			Display.TextDisplay d = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, level);
			Component text = Component.literal(String.join(" ", java.util.Collections.nCopies(HANDS, "\u270B"))).withStyle(Style.EMPTY.withColor(GOLDS[h % GOLDS.length]));
			CompoundTag tag = new CompoundTag();
			ComponentSerialization.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), text).result().ifPresent(t -> tag.put("text", t));
			tag.putInt("background", 0);
			tag.putInt("line_width", 400);
			tag.putFloat("view_range", 0.6F);
			CompoundTag light = new CompoundTag();
			light.putInt("sky", 0);
			light.putInt("block", 9);
			tag.put("brightness", light);
			d.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
			d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateZ((h % 7 - 3) * 0.012F), new Vector3f(1.7F), new Quaternionf()));
			d.addTag(THING_TAG);
			// (against the rock, facing the street)
			d.snapTo(at.getX() + x, at.getY() + y, at.getZ() + (far ? 0.03 : WIDE - 0.03), far ? 0.0F : 180.0F, 0.0F);
			level.addFreshEntity(d);
		}
	}

	/** {@code item}, put down for good: tipped over by {@code pitch}, turned by {@code yaw}, and rolled. */
	static Display.@Nullable ItemDisplay thing(ServerLevel level, Vec3 at, Item item, float size, float pitch, float yaw, float roll) {
		return thing(level, at, new ItemStack(item), size, pitch, yaw, roll, THING_TAG);
	}

	static Display.@Nullable ItemDisplay thing(ServerLevel level, Vec3 at, ItemStack stack, float size, float pitch, float yaw, float roll, String tag) {
		Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
		d.setItemStack(stack);
		d.setItemTransform(ItemDisplayContext.FIXED);
		d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY((float)Math.toRadians(yaw)).rotateX((float)Math.toRadians(pitch))
			.rotateZ((float)Math.toRadians(roll)), new Vector3f(size), new Quaternionf()));
		d.addTag(tag);
		d.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		return level.addFreshEntity(d) ? d : null;
	}
}
