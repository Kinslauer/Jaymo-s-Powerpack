package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Marlow steading (docs/tale-notes/what_the_well_was_promised.md): one room and a loft on a dry ridge, and the well its people
 * sold water from for seven summers. Put up on open ground near whoever tells the tale, the first time the tale asks where it is,
 * and it stays when the tale is over, as the tale left it.
 * <p>What it says without saying it: the windows on the well's side are boarded and the girl's is not; what water there is has been
 * let down to the last of the cauldrons; the barrels he sold it in stand by the gate; and one stone of the hearth is not like the rest.
 * Places of the tale ({@code "at": "steading"}, {@code "mark"}) are read off the layout ({@link #mark}).
 */
final class Steading {
	static final String TALE = "what_the_well_was_promised";

	// ---- tuning ----
	/** The house: its walls, and where its loft ends. Its middle line, and the well's, are at z 0. */
	private static final int X0 = 2, X1 = 11, Z = 4, LOFT = 6;
	/** The well: its middle, how far down its floor is, and how high the water stands in it once it's back (a hand below the lip). */
	private static final int WELL = -6, FLOOR = -11, FULL = -1;
	/** Knocks are heard and seen to this near the well (blocks), this often at night (ticks); the tune by the churn this often by day. */
	private static final double HEARD = 28.0, HUMMED = 12.0;
	private static final int KNOCKS = 900, HUMS = 1300;
	/** What comes up the shaft after he has given it a stone: this many days on, with nobody this near. */
	private static final int STONES_AFTER = 15;
	private static final double UNSEEN = 40.0;
	private static final int MOST = 60;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	/** The churning tune, in half steps from its lowest note, and how long each is held. */
	private static final int[] TUNE = {0, 3, 5, 7, 5, 3, 5, 0}, HELD = {2, 1, 1, 2, 1, 1, 2, 3};

	/** What's in the shaft: nothing, water still coming up, water, stones. */
	static final int DRY = 0, RISING = 1, WATER = 2, STONES = 3;

	/**
	 * One: whose tale ({@code home}, where the asker stood), its middle, whether it stands (no ground for it: only a spot), whether the
	 * cover is on the well, what's in it, whether the hearthstone has been lifted, and the day the stones come (0: they don't).
	 */
	record Farm(BlockPos home, BlockPos at, boolean stands, boolean covered, int holds, boolean lifted, long stones) {
		static final Codec<Farm> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("home").forGetter(Farm::home),
			BlockPos.CODEC.fieldOf("at").forGetter(Farm::at),
			Codec.BOOL.fieldOf("stands").forGetter(Farm::stands),
			Codec.BOOL.fieldOf("covered").forGetter(Farm::covered),
			Codec.INT.fieldOf("holds").forGetter(Farm::holds),
			Codec.BOOL.fieldOf("lifted").forGetter(Farm::lifted),
			Codec.LONG.fieldOf("stones").forGetter(Farm::stones)).apply(i, Farm::new));

		Farm covered(boolean covered) {
			return new Farm(home, at, stands, covered, holds, lifted, stones);
		}

		Farm holds(int holds) {
			return new Farm(home, at, stands, covered, holds, lifted, stones);
		}

		Farm lifted(boolean lifted) {
			return new Farm(home, at, stands, covered, holds, lifted, stones);
		}

		Farm stones(long day) {
			return new Farm(home, at, stands, covered, holds, lifted, day);
		}
	}

	private static final AttachmentType<List<Farm>> FARMS = AttachmentRegistry.create(JaymosKingdoms.id("steadings"),
		builder -> builder.persistent(Farm.CODEC.listOf()));

	private Steading() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Steading::tick);
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(world instanceof ServerLevel level) || !world.getBlockState(hit.getBlockPos()).is(Blocks.POLISHED_DEEPSLATE)) {
				return InteractionResult.PASS;
			}
			for (Farm f : level.getAttachedOrElse(FARMS, List.of())) {
				if (f.stands() && !f.lifted() && hit.getBlockPos().equals(mark(f, "hearth"))) {
					lift(level, f);
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
	}

	// ---- where it is -------------------------------------------------------------------------------------------------------

	/** The one near {@code home}, or null while there is none. */
	static @Nullable Farm of(ServerLevel level, BlockPos home) {
		for (Farm f : level.getAttachedOrElse(FARMS, List.of())) {
			if (f.home().equals(home)) {
				return f;
			}
		}
		return null;
	}

	/** The one near {@code home}: found and built now, if there is none and its land is there. */
	static @Nullable Farm wanted(ServerLevel level, BlockPos home) {
		Farm had = of(level, home);
		if (had != null || !level.isLoaded(home)) {
			return had;
		}
		BlockPos at = DobsWall.choose(level, home);
		if (at != null) {
			build(level, at);
		}
		return keep(level, new Farm(home, at == null ? DobsWall.spot(level, home) : at, at != null, true, DRY, false, 0L));
	}

	static Farm keep(ServerLevel level, Farm farm) {
		List<Farm> all = new ArrayList<>(level.getAttachedOrElse(FARMS, List.of()));
		all.removeIf(f -> f.home().equals(farm.home()));
		all.add(farm);
		while (all.size() > MOST) {
			all.removeFirst();
		}
		level.setAttached(FARMS, List.copyOf(all));
		return farm;
	}

	/**
	 * A spot of {@code farm}'s: {@code yard}, before the door; {@code door}, on the step; {@code hearth}, the stone (and what's under it);
	 * {@code churn}; {@code loft}, at the girl's window; {@code well}, beside it; {@code lip}, on its edge; {@code mouth}, in it;
	 * {@code deep}, at the bottom; {@code cover}, on top; {@code bucket}.
	 */
	static BlockPos mark(Farm farm, String mark) {
		BlockPos at = farm.at();
		if (!farm.stands()) {
			return at;
		}
		return switch (mark) {
			case "door" -> at.offset(X0 - 1, 0, 0);
			case "inside" -> at.offset(X0 + 2, 0, 0);
			case "hearth" -> at.offset(9, -1, 0);
			case "churn" -> at.offset(8, 0, -2);
			case "loft" -> at.offset(4, 4, 0);
			case "well" -> at.offset(WELL + 4, 0, 0);
			case "lip" -> at.offset(WELL + 2, 1, 0);
			case "mouth" -> at.offset(WELL + 1, 0, 0);
			case "deep" -> at.offset(WELL + 1, FLOOR + 1, 0);
			case "cover" -> at.offset(WELL, 1, 1);
			case "bucket" -> at.offset(WELL + 3, 0, -3);
			case "rope" -> at.offset(WELL + 3, 0, 2);
			default -> at.offset(0, 0, 1);
		};
	}

	/** Whether what's under the hearthstone can be got at: the stone is up, or somebody has dug it out. */
	static boolean bare(ServerLevel level, BlockPos at) {
		return !level.getBlockState(at).isCollisionShapeFullBlock(level, at);
	}

	// ---- laid out -----------------------------------------------------------------------------------------------------------

	/** The ground evened, the house put up, the well sunk, with {@code at} its middle. */
	static void build(ServerLevel level, BlockPos at) {
		DobsWall.even(level, at);
		house(level, at, true);
		loft(level, at);
		hearth(level, at, true);
		rooms(level, at);
		well(level, at);
		yard(level, at);
		joined(level, at);
	}

	/**
	 * The same house without the well: somebody else's (Garth's, in The Wolf in the Wood). Three small beds up the ladder; two laid
	 * together below, and only one of them slept in; a stump at the end of the yard, where the meat is left.
	 */
	static void cottage(ServerLevel level, BlockPos at) {
		DobsWall.even(level, at);
		house(level, at, false);
		loft(level, at);
		bed(level, at, 3, 4, -1, DyeColor.YELLOW);
		bed(level, at, 3, 4, -2, DyeColor.GREEN);
		set(level, at, X0 + 1, 4, 0, Blocks.AIR.defaultBlockState());
		hearth(level, at, false);
		bed(level, at, 3, 0, 2, DyeColor.BROWN);
		bed(level, at, 3, 0, 3, DyeColor.PURPLE);
		BlockState top = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
		for (int x = 7; x <= 9; x++) {
			set(level, at, x, 0, 2, top);
			set(level, at, x, 0, 3, stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
		}
		set(level, at, 6, 0, 2, stair(Blocks.SPRUCE_STAIRS, Direction.WEST));
		set(level, at, 8, 1, 2, candle(1));
		set(level, at, 3, 0, -3, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
		set(level, at, 4, 0, -3, Blocks.SMOKER.defaultBlockState());
		set(level, at, 9, 0, -3, Blocks.LOOM.defaultBlockState());
		set(level, at, -8, 0, -3, Blocks.OAK_WOOD.defaultBlockState());
		for (int x = -7; x < X0; x++) {
			set(level, at, x, -1, 0, Blocks.COARSE_DIRT.defaultBlockState());
		}
		joined(level, at);
	}

	private static void set(ServerLevel level, BlockPos at, int x, int y, int z, BlockState state) {
		DobsWall.set(level, at, x, y, z, state);
	}

	private static BlockState mixed(int x, int y, int z, Block most, Block some, Block few) {
		int n = Math.floorMod(x * 31 + y * 17 + z * 13 + x * z * 7, 9);
		return (n < 5 ? most : n < 8 ? some : few).defaultBlockState();
	}

	private static BlockState stair(Block of, Direction facing) {
		return of.defaultBlockState().setValue(StairBlock.FACING, facing);
	}

	/** A shutter or a board, flat against the wall on its {@code away} from the way it faces. */
	private static BlockState board(Block of, Direction facing) {
		return of.defaultBlockState().setValue(TrapDoorBlock.FACING, facing).setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.HALF, Half.BOTTOM);
	}

	private static void house(ServerLevel level, BlockPos at, boolean boarded) {
		BlockState post = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), pane = Blocks.GLASS_PANE.defaultBlockState();
		for (int x = X0; x <= X1; x++) {
			for (int z = -Z; z <= Z; z++) {
				boolean end = x == X0 || x == X1, side = Math.abs(z) == Z;
				set(level, at, x, -1, z, Blocks.SPRUCE_PLANKS.defaultBlockState());
				if (!end && !side) {
					continue;
				}
				// (its ends go up under the roof)
				int top = side ? 3 : 7 - Math.abs(z);
				for (int y = 0; y <= top; y++) {
					boolean upright = end && side || side && x == LOFT || end && Math.abs(z) == 1 && y <= 2;
					set(level, at, x, y, z, y == 0 && !upright ? mixed(x, y, z, Blocks.COBBLESTONE, Blocks.STONE, Blocks.MOSSY_COBBLESTONE)
						: upright && y <= 3 ? post : y <= 3 ? mixed(x, y, z, Blocks.PACKED_MUD, Blocks.PACKED_MUD, Blocks.MUD_BRICKS) : Blocks.SPRUCE_PLANKS.defaultBlockState());
				}
			}
		}
		for (int x = X0 - 1; x <= X1 + 1; x++) {
			for (int out = Z + 1; out >= 1; out--) {
				int y = Z + 4 - out;
				set(level, at, x, y, -out, stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
				set(level, at, x, y, out, stair(Blocks.SPRUCE_STAIRS, Direction.NORTH));
			}
			set(level, at, x, Z + 4, 0, Blocks.SPRUCE_SLAB.defaultBlockState());
		}
		BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
		set(level, at, X0, 0, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(level, at, X0, 1, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		set(level, at, X0, 2, 0, post.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
		for (int z : new int[] {-2, 2}) {
			// (boarded, on the side the well is)
			set(level, at, X0, 1, z, pane);
			if (boarded) {
				set(level, at, X0 - 1, 1, z, board(Blocks.DARK_OAK_TRAPDOOR, Direction.WEST));
			}
		}
		set(level, at, 8, 1, Z, pane);
		// (hers, over the door: nobody has boarded that)
		set(level, at, X0, 5, 0, pane);
		set(level, at, X0 - 1, 5, -1, board(Blocks.SPRUCE_TRAPDOOR, Direction.WEST));
		set(level, at, X0 - 1, 5, 1, board(Blocks.SPRUCE_TRAPDOOR, Direction.WEST));
	}

	private static void loft(ServerLevel level, BlockPos at) {
		for (int x = X0 + 1; x <= LOFT; x++) {
			for (int z = -Z + 1; z < Z; z++) {
				set(level, at, x, 3, z, x == LOFT ? Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z)
					: Blocks.SPRUCE_PLANKS.defaultBlockState());
			}
		}
		for (int z = -Z + 1; z < Z; z++) {
			set(level, at, LOFT, 4, z, z == -1 ? Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST) : Blocks.SPRUCE_FENCE.defaultBlockState());
		}
		for (int y = 0; y < 3; y++) {
			set(level, at, LOFT, y, -1, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
		}
		for (int y = 0; y <= 3; y++) {
			set(level, at, LOFT + 1, y, -1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
		}
		// (a straw bed let into the boards, a candle on the floor by the window, a box for her things)
		bed(level, at, 3, 4, 2, DyeColor.LIGHT_BLUE);
		set(level, at, X0 + 1, 4, 1, candle(1));
		set(level, at, X0 + 1, 4, -2, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
	}

	/** Straw let into the floor two long from {@code x}, a pillow at its head and a blanket over the rest. (No bed anyone would claim.) */
	private static void bed(ServerLevel level, BlockPos at, int x, int y, int z, DyeColor blanket) {
		set(level, at, x, y - 1, z, Blocks.HAY_BLOCK.defaultBlockState());
		set(level, at, x + 1, y - 1, z, Blocks.HAY_BLOCK.defaultBlockState());
		set(level, at, x, y, z, Blocks.CARPET.pick(DyeColor.WHITE).defaultBlockState());
		set(level, at, x + 1, y, z, Blocks.CARPET.pick(blanket).defaultBlockState());
	}

	private static BlockState candle(int count) {
		return Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, count).setValue(AbstractCandleBlock.LIT, true);
	}

	private static void hearth(ServerLevel level, BlockPos at, boolean odd) {
		BlockState brick = Blocks.BRICKS.defaultBlockState();
		for (int z = -1; z <= 1; z++) {
			set(level, at, X1 - 1, -1, z, brick);
			set(level, at, X1 - 2, -1, z, Blocks.COBBLESTONE.defaultBlockState());
			for (int y = 0; y <= 5; y++) {
				set(level, at, X1, y, z, y > 3 && z != 0 ? level.getBlockState(at.offset(X1, y, z)) : brick);
				if (y <= 3 && (z != 0 || y > 1)) {
					set(level, at, X1 - 1, y, z, brick);
				}
			}
		}
		set(level, at, X1 - 1, 0, 0, Blocks.CAMPFIRE.defaultBlockState());
		for (int y = 4; y <= 9; y++) {
			set(level, at, X1, y, 0, brick);
		}
		// (its smoke)
		set(level, at, X1, 10, 0, Blocks.CAMPFIRE.defaultBlockState());
		// (the one stone that isn't like the others)
		if (odd) {
			set(level, at, X1 - 2, -1, 0, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
			set(level, at, X1 - 2, -2, 0, Blocks.COARSE_DIRT.defaultBlockState());
		}
	}

	private static void rooms(ServerLevel level, BlockPos at) {
		// (theirs, under the loft)
		bed(level, at, 3, 0, 2, DyeColor.BROWN);
		bed(level, at, 3, 0, 3, DyeColor.BROWN);
		// (what's left of the water: every vessel in the house, let down to the last)
		set(level, at, 3, 0, -3, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
		set(level, at, 4, 0, -3, Blocks.CAULDRON.defaultBlockState());
		set(level, at, 5, 0, -3, Blocks.CAULDRON.defaultBlockState());
		set(level, at, 3, 0, -2, Blocks.CAULDRON.defaultBlockState());
		// (a table, and three seats at it, one of them lower)
		BlockState top = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
		set(level, at, 7, 0, 2, top);
		set(level, at, 8, 0, 2, top);
		set(level, at, 7, 0, 3, stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
		set(level, at, 8, 0, 3, stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
		set(level, at, 9, 0, 2, Blocks.SPRUCE_SLAB.defaultBlockState());
		set(level, at, 8, 1, 2, candle(2));
		// (the churn)
		set(level, at, 8, 0, -3, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
		set(level, at, 9, 0, -3, Blocks.SPRUCE_SLAB.defaultBlockState());
	}

	private static void well(ServerLevel level, BlockPos at) {
		for (int y = FLOOR; y <= 0; y++) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2;
					if (y == 0 && Math.abs(x) == 2 && Math.abs(z) == 2) {
						continue;
					}
					set(level, at, WELL + x, y, z, y == FLOOR ? mixed(x, y, z, Blocks.GRAVEL, Blocks.CLAY, Blocks.SAND)
						: !wall ? Blocks.AIR.defaultBlockState()
						: y > -5 ? mixed(x, y, z, Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.MOSSY_COBBLESTONE)
						: mixed(x, y, z, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLESTONE, Blocks.MOSSY_STONE_BRICKS));
				}
			}
		}
		// (at the bottom, on the side away from the house, bars, and dark behind them)
		for (int y = FLOOR; y <= FLOOR + 3; y++) {
			for (int z = -1; z <= 1; z++) {
				boolean gap = z == 0 && (y == FLOOR + 1 || y == FLOOR + 2);
				set(level, at, WELL - 3, y, z, gap ? Blocks.AIR.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState());
				set(level, at, WELL - 4, y, z, (gap ? Blocks.CONCRETE.pick(DyeColor.BLACK) : Blocks.DEEPSLATE).defaultBlockState());
				if (gap) {
					set(level, at, WELL - 2, y, z, Blocks.IRON_BARS.defaultBlockState());
				}
			}
		}
		for (int z : new int[] {-2, 2}) {
			set(level, at, WELL, 1, z, Blocks.SPRUCE_FENCE.defaultBlockState());
			set(level, at, WELL, 2, z, Blocks.SPRUCE_FENCE.defaultBlockState());
		}
		for (int z = -2; z <= 2; z++) {
			set(level, at, WELL, 3, z, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
		}
		set(level, at, WELL, 2, 0, RopeLift.ANCHOR.defaultBlockState().setValue(RopeLift.FACING, Direction.DOWN));
		set(level, at, WELL, 1, 0, RopeLift.ROPE.defaultBlockState());
		cover(level, at, true, DRY);
	}

	/** The boards over the well put on or taken off; the rope is let down when they're off (if it's dry), and what they lie on is by it. */
	private static void cover(ServerLevel level, BlockPos at, boolean on, int holds) {
		BlockState board = Blocks.DARK_OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP);
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				set(level, at, WELL + x, 0, z, on ? board : Blocks.AIR.defaultBlockState());
			}
		}
		if (holds == DRY) {
			for (int y = on ? -1 : 0; y > FLOOR + 2; y--) {
				set(level, at, WELL, y, 0, on ? Blocks.AIR.defaultBlockState() : RopeLift.ROPE.defaultBlockState());
			}
		}
		for (int z = -1; z <= 1; z++) {
			// (leaned in the grass behind it)
			BlockPos by = at.offset(WELL - 3, 0, z);
			BlockState there = level.getBlockState(by);
			if (on ? there.is(Blocks.DARK_OAK_TRAPDOOR) : there.canBeReplaced()) {
				level.setBlock(by, on ? Blocks.AIR.defaultBlockState() : Blocks.DARK_OAK_TRAPDOOR.defaultBlockState(), FLAGS);
			}
		}
	}

	private static void yard(ServerLevel level, BlockPos at) {
		for (int x = WELL + 3; x < X0; x++) {
			set(level, at, x, -1, 0, Blocks.COARSE_DIRT.defaultBlockState());
			if (Math.floorMod(x, 3) != 0) {
				set(level, at, x, -1, 1, Blocks.COARSE_DIRT.defaultBlockState());
			}
		}
		// (the bucket, and the white in the bottom of it)
		set(level, at, WELL + 3, 0, -2, Blocks.POWDER_SNOW_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
		// (what he sold it in)
		for (int[] b : new int[][] {{-1, 0, -4}, {0, 0, -4}, {0, 1, -4}}) {
			set(level, at, b[0], b[1], b[2], Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.SOUTH));
		}
		// (a kitchen bed gone to dust)
		for (int x = -2; x <= 1; x++) {
			for (int z = 3; z <= 4; z++) {
				set(level, at, x, -1, z, Blocks.COARSE_DIRT.defaultBlockState());
				if (Math.floorMod(x * 5 + z * 3, 3) != 0) {
					set(level, at, x, 0, z, Blocks.DEAD_BUSH.defaultBlockState());
				}
			}
		}
	}

	/** Fences, panes, bars and stairs joined to what's beside them. */
	private static void joined(ServerLevel level, BlockPos at) {
		for (BlockPos p : BlockPos.betweenClosed(at.offset(WELL - 4, FLOOR, -Z - 1), at.offset(X1 + 1, Z + 4, Z + 1))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof net.minecraft.world.level.block.CrossCollisionBlock || s.getBlock() instanceof StairBlock) {
				level.setBlock(p, Block.updateFromNeighbourShapes(s, level, p), FLAGS);
			}
		}
	}

	// ---- what a tale does to it ---------------------------------------------------------------------------------------------

	/**
	 * The moves of it: {@code well} ({@code does}: {@code open}, {@code shut}, {@code fill}, {@code knock}, {@code stones}
	 * (they come of themselves, days after), {@code door}, {@code dark}: the girl's candle put out), and {@code tune} ({@code at}, {@code slow}). False if {@code m} is neither.
	 */
	static boolean move(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject m) {
		switch (Tale.string(m, "op", "")) {
			case "well" -> {
				Farm f = of(level, BlockPos.of(run.home));
				if (f != null && f.stands()) {
					does(level, f, Tale.string(m, "does", "knock"));
				}
			}
			case "tune" -> {
				Vec3 at = TaleScenes.where(level, player, run, tale, Tale.string(m, "at", "player"));
				if (at != null) {
					tune(level, at, Tale.flag(m, "slow"));
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static void does(ServerLevel level, Farm f, String what) {
		Vec3 mouth = Vec3.atBottomCenterOf(f.at().offset(WELL, 0, 0));
		switch (what) {
			case "open" -> {
				if (f.covered()) {
					cover(level, f.at(), false, f.holds());
					keep(level, f.covered(false));
					level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.4F, 0.6F);
					level.sendParticles(ParticleTypes.POOF, mouth.x, mouth.y + 0.8, mouth.z, 14, 1.0, 0.1, 1.0, 0.01);
				}
			}
			case "shut" -> {
				if (!f.covered()) {
					cover(level, f.at(), true, f.holds());
					keep(level, f.covered(true));
					level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.2F, 0.6F);
				}
			}
			case "fill" -> {
				if (f.holds() == DRY) {
					keep(level, f.holds(RISING));
				}
			}
			case "stones" -> keep(level, f.stones(Tales.day(level) + STONES_AFTER));
			case "knock" -> knock(level, f);
			case "door" -> {
				BlockPos door = f.at().offset(X0, 0, 0);
				BlockState s = level.getBlockState(door);
				if (s.getBlock() instanceof DoorBlock d && !d.isOpen(s)) {
					d.setOpen(null, level, s, door, true);
				}
			}
			case "dark" -> {
				BlockPos at = f.at().offset(X0 + 1, 4, 1);
				BlockState s = level.getBlockState(at);
				if (s.getBlock() instanceof AbstractCandleBlock && s.getValue(AbstractCandleBlock.LIT)) {
					level.setBlockAndUpdate(at, s.setValue(AbstractCandleBlock.LIT, false));
					level.sendParticles(ParticleTypes.SMOKE, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 4, 0.02, 0.05, 0.02, 0.0);
				}
			}
			default -> JaymosKingdoms.LOGGER.warn("The steading has nothing called {}", what);
		}
	}

	/** An ending's effect on it ({@link TaleWorld}): {@code well_kept}, dry and shut, or {@code well_full}. */
	static void ends(ServerLevel level, Tales.Run run, String how) {
		Farm f = of(level, BlockPos.of(run.home));
		if (f == null || !f.stands()) {
			return;
		}
		switch (how) {
			case "well_kept" -> does(level, f, "shut");
			default -> {
				does(level, f, "open");
				does(level, of(level, f.home()), "fill");
			}
		}
	}

	/** Three knocks from underneath, and the boards lifting with each. */
	private static void knock(ServerLevel level, Farm f) {
		BlockPos at = f.at().offset(WELL, 0, 0);
		for (int i = 0; i < 3; i++) {
			ErrandScenes.later(level, 1 + i * 17, () -> {
				Vec3 on = Vec3.atBottomCenterOf(at);
				level.playSound(null, on.x, on.y, on.z, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.AMBIENT, 0.9F, 0.5F);
				BlockState board = level.getBlockState(at.east());
				if (!board.isAir()) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, board), on.x, on.y + 1.02, on.z, 9, 0.9, 0.02, 0.9, 0.02);
				}
			});
		}
	}

	/** The churning tune: quick and light, as it's hummed at a churn; or slow, and very low. */
	static void tune(ServerLevel level, Vec3 at, boolean slow) {
		SoundEvent voice = (slow ? SoundEvents.NOTE_BLOCK_DIDGERIDOO : SoundEvents.NOTE_BLOCK_FLUTE).value();
		int when = 1, beat = slow ? 13 : 5;
		for (int i = 0; i < TUNE.length; i++) {
			float pitch = (float)Math.pow(2.0, (TUNE[i] - (slow ? 5 : 9)) / 12.0);
			ErrandScenes.later(level, when, () -> level.playSound(null, at.x, at.y, at.z, voice, SoundSource.AMBIENT, slow ? 1.1F : 0.35F, pitch));
			when += HELD[i] * beat;
		}
	}

	private static void lift(ServerLevel level, Farm f) {
		BlockPos stone = mark(f, "hearth");
		level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
		// (set down beside the hole)
		BlockPos by = stone.above().south();
		if (level.getBlockState(by).canBeReplaced()) {
			level.setBlockAndUpdate(by, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
		}
		level.playSound(null, stone, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.7F, 0.5F);
		level.sendParticles(ParticleTypes.ASH, stone.getX() + 0.5, stone.getY() + 1.1, stone.getZ() + 0.5, 20, 0.3, 0.1, 0.3, 0.0);
		keep(level, f.lifted(true));
	}

	// ---- its days and nights -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 3) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime() / 10L * 10L;
		for (Farm f : level.getAttachedOrElse(FARMS, List.of())) {
			if (f.holds() == RISING) {
				rises(level, f);
			} else if (f.stones() > 0L && Tales.day(level) >= f.stones()) {
				stones(level, f);
			}
		}
		if (now % KNOCKS != 0L && now % HUMS != 0L) {
			return;
		}
		boolean night = Approaches.night(level);
		List<BlockPos> done = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			Tales.Run run = player.isSpectator() ? null : Tales.runOf(player, TALE);
			Farm f = run == null ? null : of(level, BlockPos.of(run.home));
			if (f == null || !f.stands() || done.contains(f.home()) || NightPlay.begun(run)) {
				continue;
			}
			if (night && now % KNOCKS == 0L && f.covered() && f.holds() == DRY && player.distanceToSqr(Vec3.atCenterOf(mark(f, "mouth"))) < HEARD * HEARD) {
				knock(level, f);
				done.add(f.home());
			} else if (!night && now % HUMS == 0L && player.distanceToSqr(Vec3.atCenterOf(mark(f, "churn"))) < HUMMED * HUMMED
				&& CameDown.who(player, TALE, "wife") != null) {
				tune(level, Vec3.atCenterOf(mark(f, "churn")).add(0.0, 1.0, 0.0), false);
				done.add(f.home());
			}
		}
	}

	/** The water comes up in it, a block's depth at a time. */
	private static void rises(ServerLevel level, Farm f) {
		BlockPos mid = f.at().offset(WELL, 0, 0);
		if (!Loaded.made(level, mid.getX() - 2, mid.getZ() - 2, mid.getX() + 2, mid.getZ() + 2)) {
			return;
		}
		for (int y = FLOOR + 1; y <= FULL; y++) {
			if (level.getBlockState(mid.offset(1, y, 1)).is(Blocks.WATER)) {
				continue;
			}
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					set(level, mid, x, y, z, Blocks.WATER.defaultBlockState());
				}
			}
			level.playSound(null, mid.above(y), SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.7F, 0.6F + (y - FLOOR) * 0.03F);
			return;
		}
		// (the rope goes down into it: wet from here)
		if (level.getBlockState(mid).isAir()) {
			level.setBlock(mid, RopeLift.ROPE.defaultBlockState(), FLAGS);
		}
		keep(level, f.holds(WATER));
	}

	/** Round stones, wet, each the size of a fist, to the lip. */
	private static void stones(ServerLevel level, Farm f) {
		BlockPos mid = f.at().offset(WELL, 0, 0);
		Vec3 at = Vec3.atCenterOf(mid);
		if (!Loaded.made(level, mid.getX() - 2, mid.getZ() - 2, mid.getX() + 2, mid.getZ() + 2) || level.getNearestPlayer(at.x, at.y, at.z, UNSEEN, false) != null) {
			return;
		}
		cover(level, f.at(), false, STONES);
		for (int y = FLOOR + 1; y <= 0; y++) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					set(level, mid, x, y, z, mixed(x, y, z, Blocks.GRAVEL, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE));
				}
			}
		}
		keep(level, f.covered(false).holds(STONES).stones(0L));
	}
}
