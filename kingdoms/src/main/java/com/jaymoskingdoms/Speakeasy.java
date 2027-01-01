package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.blasts.Collapse;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.211) The blocks of the {@link Underworld}: a realm's speakeasy, and its cells.
 *
 * <p>The den is dug under the town, its way in hidden ({@link DenWays}); the oldest kind of way in, still dug in the open: a spruce hatch in the grass with a hay bale by it, a
 * ladder down a stone-lined shaft, and a low room {@link #DEPTH} below, plank-floored and stone-walled under a dark ceiling,
 * lit by hanging lanterns: a bar of barrels with the fence penned behind it, a red runner before it, a dice table with
 * a green cloth and stools, crates, cobwebs in the corners. Everything is measured from the hatch.
 *
 * <p>(0.7.224) The fight pit ({@link #digPit}): a backroom dug off the den through a doorway, with a fenced ring in
 * it on a beaten-earth floor and an aisle round it for the crowd; where there's no room for that, a makeshift ring, a
 * smaller room that is all ring, posts at its corners ({@link FightPit}).
 *
 * <p>The pit ({@link #cell}) is a sealed stone room under a village's seat: a lantern, a bale to sleep on, an iron door and a
 * ladder up. It's a village's lock-up; a realm keeps a cell block instead ({@link Gaols}).
 * Digging out is breaking out ({@link Busts}).
 */
public final class Speakeasy {
	/** The den's floor is this far under the hatch; its room this wide (x), deep (z) and high inside. */
	static final int DEPTH = 9, WIDTH = 9, LENGTH = 7, HEIGHT = 4;
	/**
	 * The way the den's ladder faces (it hangs on the shaft's north side), and so its hatch. Open, a trapdoor over a ladder
	 * is a rung only when it faces as the ladder does; facing any other way it leaves the ladder a block short of the top,
	 * and nobody climbs out.
	 */
	static final Direction LADDER_FACING = Direction.SOUTH;
	/** At least this much earth over the den's ceiling, everywhere over it. */
	static final int COVER = 2;
	/** How far up over the hatch must be open (or only leaves). */
	static final int ROOF_CHECK = 24;
	/** The cells: this far under the seat, tried again this much deeper if the ground there is taken (so many times). */
	static final int CELL_DEPTH = 12, CELL_STEP = 6, CELL_TRIES = 3;
	/** (0.7.571) How far the passage runs east from the cell door before the shaft goes up (blocks). */
	static final int PASSAGE_RUN = 3;
	/** The share of a wall's stones that are mossy, and cracked. */
	static final float MOSSY = 0.2F, CRACKED = 0.12F;

	private Speakeasy() {
	}

	// ---- measures ------------------------------------------------------------------------------------------------------

	static int floor(BlockPos hatch) {
		return hatch.getY() - DEPTH;
	}

	/** The room's inside (where the den's people are, and a player in it has found it). */
	public static AABB room(BlockPos hatch) {
		int fy = floor(hatch) + 1;
		return new AABB(hatch.getX() - 2, fy, hatch.getZ(), hatch.getX() - 2 + WIDTH, fy + HEIGHT, hatch.getZ() + LENGTH);
	}

	/** (0.7.412) Where a hideout's guest wakes: the middle of the floor, clear of the bar, the table and the ladder. */
	static Vec3 wakeSpot(BlockPos hatch) {
		return new Vec3(hatch.getX() + 1.5, floor(hatch) + 1, hatch.getZ() + 2.5);
	}

	/** Where the fence stands, behind his bar. */
	static Vec3 fenceSpot(BlockPos hatch) {
		return new Vec3(hatch.getX() + 5.5, floor(hatch) + 1, hatch.getZ() + 3.5);
	}

	/** (0.7.224) Where the bookie stands, by the way through to the pit. */
	static Vec3 bookieSpot(BlockPos hatch) {
		return new Vec3(hatch.getX() + 1.5, floor(hatch) + 1, hatch.getZ() + 5.5);
	}

	/** Where the dice-thrower stands, at the end of his table. */
	static Vec3 diceSpot(BlockPos hatch) {
		return new Vec3(hatch.getX() + 1.5, floor(hatch) + 1, hatch.getZ() + 4.5);
	}

	/** Where a body the den's people have seen to is laid, out of the way against the back wall past the dice table. */
	static Vec3 backSpot(BlockPos hatch) {
		return new Vec3(hatch.getX() + 1.5, floor(hatch) + 1, hatch.getZ() + LENGTH - 0.5);
	}

	/** Behind the bar, where the den's hands hide when something frightens them down there ({@code i}: which of them). */
	static Vec3 hideSpot(BlockPos hatch, int i) {
		int[] z = {1, 5, 2, 4, 3};
		return new Vec3(hatch.getX() + 5.5 + (i >= z.length ? 1 : 0), floor(hatch) + 1, hatch.getZ() + z[Math.floorMod(i, z.length)] + 0.5);
	}

	// ---- the site --------------------------------------------------------------------------------------------------------

	/** The top block of the ground at {@code x, z} (loaded only), or null. */
	static @Nullable BlockPos ground(ServerLevel level, int x, int z) {
		if (!com.jaymoskingdoms.Loaded.made(level, new BlockPos(x, 0, z))) {
			return null;
		}
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
	}

	static boolean fits(ServerLevel level, Faction f, BlockPos hatch) {
		BlockPos above = hatch.above();
		BlockState ground = level.getBlockState(hatch);
		if (!(ground.is(BlockTags.DIRT) || ground.is(BlockTags.SAND)) || !roofless(level, above) || !level.getFluidState(above).isEmpty()
			|| !(level.getBlockState(above).isAir() || level.getBlockState(above).canBeReplaced())) {
			return false;
		}
		Faction law = Theft.lawAt(level, above);
		if (law == null || law.id() != f.id()) {
			return false;
		}
		int fy = floor(hatch), ceiling = fy + HEIGHT + 1;
		if (fy <= level.getMinY() + 2) {
			return false;
		}
		int x0 = hatch.getX() - 3, x1 = hatch.getX() + WIDTH - 2, z0 = hatch.getZ() - 1, z1 = hatch.getZ() + LENGTH;
		// earth over all of it: the den mustn't open out of a hillside
		for (int x = x0; x <= x1; x += (x1 - x0) / 2) {
			for (int z = z0; z <= z1; z += (z1 - z0) / 2) {
				BlockPos top = ground(level, x, z);
				if (top == null || top.getY() < ceiling + COVER) {
					return false;
				}
			}
		}
		// nothing anyone keeps down there (a chest, a spawner, a mine's works), no water or lava
		for (BlockPos p : BlockPos.betweenClosed(x0, fy, z0, x1, ceiling, z1)) {
			if (level.getBlockEntity(p) != null || !level.getFluidState(p).isEmpty()) {
				return false;
			}
		}
		for (int y = ceiling; y < hatch.getY(); y++) {
			BlockPos p = new BlockPos(hatch.getX(), y, hatch.getZ());
			if (level.getBlockEntity(p) != null || !level.getFluidState(p).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Nothing built over {@code pos} (a tree's leaves may hang over it; a roof, a floor or a trunk may not). */
	static boolean roofless(ServerLevel level, BlockPos pos) {
		for (int dy = 0; dy < ROOF_CHECK; dy++) {
			BlockState s = level.getBlockState(pos.above(dy));
			if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.canBeReplaced()) {
				return false;
			}
		}
		return true;
	}

	// ---- building ------------------------------------------------------------------------------------------------------

	/** Digs and fits out the den under {@code hatch}, with a ladder down to it and a bale by the hatch. */
	static void build(ServerLevel level, BlockPos hatch) {
		buildRoom(level, hatch);
		buildShaft(level, hatch, true);
	}

	/** The den's room, measured from {@code hatch} as ever (its way in is dug apart: {@link #buildShaft}, {@link DenWays}). */
	static void buildRoom(ServerLevel level, BlockPos hatch) {
		RandomSource random = level.getRandom();
		int hx = hatch.getX(), hz = hatch.getZ(), fy = floor(hatch), top = fy + HEIGHT + 1;
		// the shell: plank floor, stone walls, a dark ceiling, the inside cleared
		for (int x = hx - 3; x <= hx + WIDTH - 2; x++) {
			for (int z = hz - 1; z <= hz + LENGTH; z++) {
				for (int y = fy; y <= top; y++) {
					boolean edge = x == hx - 3 || x == hx + WIDTH - 2 || z == hz - 1 || z == hz + LENGTH || y == fy || y == top;
					BlockState s = !edge ? Blocks.AIR.defaultBlockState() : y == fy ? Blocks.SPRUCE_PLANKS.defaultBlockState()
						: y == top ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : stone(random);
					set(level, x, y, z, s);
				}
			}
		}
		int y1 = fy + 1, ceil = fy + HEIGHT;
		// the bar: barrels across the room, the fence penned behind it; shelves of barrels at its ends; a red runner before it
		BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
		for (int z = hz; z < hz + LENGTH; z++) {
			set(level, hx + 4, y1, z, barrel);
		}
		for (int y = y1; y <= y1 + 1; y++) {
			set(level, hx + 6, y, hz, barrel);
			set(level, hx + 6, y, hz + LENGTH - 1, barrel);
		}
		BlockState runner = colored("red_carpet");
		for (int z = hz + 1; z < hz + LENGTH - 1; z++) {
			set(level, hx + 3, y1, z, runner);
		}
		// the dice table: a green cloth on two posts, a stool either side
		for (int x = hx - 1; x <= hx; x++) {
			set(level, x, y1, hz + 4, Blocks.SPRUCE_FENCE.defaultBlockState());
			set(level, x, y1 + 1, hz + 4, colored("green_carpet"));
			set(level, x, y1, hz + 5, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
			set(level, x, y1, hz + 3, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
		}
		// a side table with a lamp on it
		set(level, hx + 2, y1, hz + 1, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(level, hx + 2, y1 + 1, hz + 1, Blocks.LANTERN.defaultBlockState());
		// crates in the far corner
		set(level, hx - 2, y1, hz + LENGTH - 1, barrel);
		set(level, hx - 2, y1 + 1, hz + LENGTH - 1, barrel);
		set(level, hx - 1, y1, hz + LENGTH - 1, barrel);
		set(level, hx - 2, y1, hz + LENGTH - 2, barrel);
		// lanterns hung from the ceiling, cobwebs in the corners
		BlockState hung = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		set(level, hx + 5, ceil, hz + 3, hung);
		set(level, hx, ceil, hz + 4, hung);
		set(level, hx - 1, ceil, hz + 1, hung);
		set(level, hx - 2, ceil, hz, Blocks.COBWEB.defaultBlockState());
		set(level, hx + 6, ceil, hz + LENGTH - 1, Blocks.COBWEB.defaultBlockState());
	}

	/**
	 * The ladder down to {@code hatch}'s room: stone round the shaft, the ladder against its north side, the hatch over it
	 * (in the floor of a building, under a rug, it's set into the floor itself); in the open, a bale by it ({@code bale}),
	 * as if it were only somebody's fodder.
	 */
	static void buildShaft(ServerLevel level, BlockPos hatch, boolean bale) {
		RandomSource random = level.getRandom();
		int hx = hatch.getX(), hz = hatch.getZ(), gy = hatch.getY(), fy = floor(hatch), top = fy + HEIGHT + 1;
		for (int y = top + 1; y < gy; y++) {
			set(level, hx - 1, y, hz, stone(random));
			set(level, hx + 1, y, hz, stone(random));
			set(level, hx, y, hz - 1, stone(random));
			set(level, hx, y, hz + 1, stone(random));
		}
		for (int y = fy + 1; y < gy; y++) {
			set(level, hx, y, hz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, LADDER_FACING));
		}
		set(level, hx, gy, hz, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
			.setValue(TrapDoorBlock.OPEN, false).setValue(TrapDoorBlock.FACING, LADDER_FACING));
		BlockPos by = new BlockPos(hx + 1, gy + 1, hz);
		if (bale && level.getBlockState(by).canBeReplaced() && level.getBlockState(by.below()).isFaceSturdy(level, by.below(), Direction.UP)) {
			set(level, by.getX(), by.getY(), by.getZ(), Blocks.HAY_BLOCK.defaultBlockState());
		}
	}

	/**
	 * Room for the den's room under {@code hatch} (its floor {@link #DEPTH} below it): above the world's floor, loaded, earth
	 * over all of it, and nothing in it that anyone built or keeps (a cellar, a mine's works, a chest), nor water or lava.
	 */
	static boolean roomFits(ServerLevel level, BlockPos hatch) {
		int fy = floor(hatch), ceiling = fy + HEIGHT + 1;
		if (fy <= level.getMinY() + 2) {
			return false;
		}
		int x0 = hatch.getX() - 3, x1 = hatch.getX() + WIDTH - 2, z0 = hatch.getZ() - 1, z1 = hatch.getZ() + LENGTH;
		if (!com.jaymoskingdoms.Loaded.made(level, x0, z0, x1, z1)) {
			return false;
		}
		for (int x = x0; x <= x1; x += (x1 - x0) / 2) {
			for (int z = z0; z <= z1; z += (z1 - z0) / 2) {
				BlockPos top = ground(level, x, z);
				if (top == null || top.getY() < ceiling + COVER) {
					return false;
				}
			}
		}
		for (BlockPos p : BlockPos.betweenClosed(x0, fy, z0, x1, ceiling, z1)) {
			BlockState s = level.getBlockState(p);
			if (level.getBlockEntity(p) != null || !s.getFluidState().isEmpty() || !s.isAir() && Collapse.built(level, p, s)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The den under {@code hatch} filled in and grassed over (moved to a hidden way in, {@link DenWays}): its room, its
	 * ladder's shaft and its pit, if it had one. What was in its barrels is buried with it.
	 */
	static void fill(ServerLevel level, BlockPos hatch, @Nullable Pit pit) {
		int hx = hatch.getX(), hz = hatch.getZ(), gy = hatch.getY(), fy = floor(hatch), top = fy + HEIGHT + 1;
		BlockState dirt = Blocks.DIRT.defaultBlockState();
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
		for (BlockPos p : BlockPos.betweenClosed(hx - 3, fy, hz - 1, hx + WIDTH - 2, top, hz + LENGTH)) {
			level.setBlock(p, dirt, flags);
		}
		for (int y = top + 1; y < gy; y++) {
			level.setBlock(new BlockPos(hx, y, hz), dirt, flags);
		}
		if (level.getBlockState(hatch).getBlock() instanceof TrapDoorBlock) {
			level.setBlock(hatch, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
		}
		BlockPos bale = new BlockPos(hx + 1, gy + 1, hz);
		if (level.getBlockState(bale).is(Blocks.HAY_BLOCK)) {
			level.setBlock(bale, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		if (pit != null) {
			for (BlockPos p : BlockPos.betweenClosed(pit.min().offset(-1, -1, -1), pit.max().offset(1, 1, 1))) {
				level.setBlock(p, dirt, flags);
			}
		}
	}

	// ---- getting in and out -------------------------------------------------------------------------------------------

	/**
	 * The hatch turned to face as its ladder does, so that open it's the ladder's last rung (dens dug before facing it so
	 * are put right the next time they're looked at).
	 */
	static void fitHatch(ServerLevel level, BlockPos hatch) {
		BlockState s = level.getBlockState(hatch), below = level.getBlockState(hatch.below());
		if (s.getBlock() instanceof TrapDoorBlock && below.is(Blocks.LADDER) && s.getValue(TrapDoorBlock.FACING) != below.getValue(LadderBlock.FACING)) {
			level.setBlock(hatch, s.setValue(TrapDoorBlock.FACING, below.getValue(LadderBlock.FACING)), Block.UPDATE_CLIENTS);
		}
	}

	/** The open hatch let fall shut (a wooden one; it's somebody's fodder hole, not a well to walk into). */
	static void shutHatch(ServerLevel level, BlockPos hatch) {
		BlockState s = level.getBlockState(hatch);
		if (s.getBlock() instanceof TrapDoorBlock && !s.is(Blocks.IRON_TRAPDOOR) && s.getValue(TrapDoorBlock.OPEN)) {
			level.setBlock(hatch, s.setValue(TrapDoorBlock.OPEN, false), Block.UPDATE_ALL);
			level.playSound(null, hatch, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 1.0F);
			SecretHatches.moved(level, hatch, false);
		}
	}

	/**
	 * Nothing in {@code box} (a den's room or its pit) is anybody's work site or meeting place: a barrel is a fisherman's
	 * work site and a bell a meeting place, and townsfolk who took one walked to it, fell down the shaft and stayed there.
	 */
	static void clearWorkSites(ServerLevel level, AABB box) {
		PoiManager pois = level.getPoiManager();
		BlockPos center = BlockPos.containing(box.getCenter());
		int r = (int)Math.ceil(Math.max(box.getXsize(), box.getZsize()) / 2.0) + 1;
		// only land already loaded: the search would read an unloaded chunk's sites from disk and wait for them on the
		// server thread (the den keeper runs this every pass, and tries again on the next)
		if (!com.jaymoskingdoms.Loaded.poiReady(level, center, r)) {
			return;
		}
		List<BlockPos> taken = pois.getInSquare(type -> true, center, r, PoiManager.Occupancy.ANY).map(PoiRecord::getPos)
			.filter(p -> box.contains(Vec3.atCenterOf(p))).toList();
		taken.forEach(pois::remove);
	}

	// ---- the fight pit (0.7.224) ---------------------------------------------------------------------------------------

	/** A pit room's inside: this many blocks square for a full pit, and for a makeshift ring. */
	static final int PIT_FULL = 9, PIT_MAKESHIFT = 5;
	/** The ring's half-width (blocks from its middle to its last floor block inside the ropes). */
	static final int RING_HALF = 2;
	/** Keep this far from the realm's cells. */
	static final double PIT_CELL_CLEAR = 10.0;

	/** A fight pit: the middle of its ring, its room (inside), and whether it's only a makeshift ring. */
	record Pit(BlockPos center, BlockPos min, BlockPos max, boolean makeshift) {
		static final Codec<Pit> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("center").forGetter(Pit::center),
			BlockPos.CODEC.fieldOf("min").forGetter(Pit::min),
			BlockPos.CODEC.fieldOf("max").forGetter(Pit::max),
			Codec.BOOL.fieldOf("makeshift").forGetter(Pit::makeshift)).apply(i, Pit::new));

		/** The room, inside. */
		AABB room() {
			return new AABB(Vec3.atLowerCornerOf(this.min), Vec3.atLowerCornerOf(this.max).add(1.0, 1.0, 1.0));
		}

		/** The ring's floor, inside the ropes. */
		AABB ring() {
			return new AABB(this.center.getX() - RING_HALF, this.center.getY(), this.center.getZ() - RING_HALF,
				this.center.getX() + RING_HALF + 1, this.center.getY() + 2, this.center.getZ() + RING_HALF + 1);
		}
	}

	/** The doorways a pit may be dug through: the den's south, west and north walls (the bar is to the east). */
	private static final Direction[] PIT_WAYS = {Direction.SOUTH, Direction.WEST, Direction.NORTH};

	private static BlockPos pitDoor(BlockPos hatch, Direction way) {
		int y1 = floor(hatch) + 1;
		return switch (way) {
			case WEST -> new BlockPos(hatch.getX() - 3, y1, hatch.getZ() + 3);
			case NORTH -> new BlockPos(hatch.getX() + 2, y1, hatch.getZ() - 1);
			default -> new BlockPos(hatch.getX() + 2, y1, hatch.getZ() + LENGTH);
		};
	}

	/** The block {@code out} blocks beyond the door and {@code side} to its side, at height {@code y}. */
	private static BlockPos pitAt(BlockPos door, Direction way, int out, int side, int y) {
		Direction lateral = way.getClockWise();
		return new BlockPos(door.getX() + way.getStepX() * out + lateral.getStepX() * side, y, door.getZ() + way.getStepZ() * out + lateral.getStepZ() * side);
	}

	/**
	 * Digs {@code hatch}'s den a fight pit: a full one through the first wall with room behind it, else a makeshift ring;
	 * null if there's room for neither ({@code cells}: the realm's cells, to keep clear of).
	 */
	static @Nullable Pit digPit(ServerLevel level, BlockPos hatch, @Nullable BlockPos cells) {
		for (int n : new int[] {PIT_FULL, PIT_MAKESHIFT}) {
			for (Direction way : PIT_WAYS) {
				BlockPos door = pitDoor(hatch, way);
				if (pitFits(level, hatch, door, way, n, cells)) {
					return buildPit(level, hatch, door, way, n);
				}
			}
		}
		return null;
	}

	private static boolean pitFits(ServerLevel level, BlockPos hatch, BlockPos door, Direction way, int n, @Nullable BlockPos cells) {
		int h = n / 2, fy = floor(hatch), top = fy + HEIGHT + 1;
		if (cells != null && door.distSqr(cells) < (PIT_CELL_CLEAR + n) * (PIT_CELL_CLEAR + n)) {
			return false;
		}
		for (int out = 1; out <= n + 1; out++) {
			for (int side = -h - 1; side <= h + 1; side++) {
				BlockPos column = pitAt(door, way, out, side, top);
				if (!com.jaymoskingdoms.Loaded.made(level, column)) {
					return false;
				}
				// earth over it all (checked at its corners and middle)
				boolean corner = (out == 1 || out == n + 1 || out == h + 1) && (side == -h - 1 || side == h + 1 || side == 0);
				if (corner) {
					BlockPos ground = ground(level, column.getX(), column.getZ());
					if (ground == null || ground.getY() < top + COVER) {
						return false;
					}
				}
				for (int y = fy; y <= top; y++) {
					BlockPos p = new BlockPos(column.getX(), y, column.getZ());
					// (nor through a hidden way's stair down: DenWays)
					if (level.getBlockEntity(p) != null || !level.getFluidState(p).isEmpty() || level.getBlockState(p).is(Blocks.LADDER)
						|| level.getBlockState(p).getBlock() instanceof StairBlock) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private static Pit buildPit(ServerLevel level, BlockPos hatch, BlockPos door, Direction way, int n) {
		RandomSource random = level.getRandom();
		int h = n / 2, fy = floor(hatch), y1 = fy + 1, top = fy + HEIGHT + 1, ceil = fy + HEIGHT;
		boolean makeshift = n == PIT_MAKESHIFT;
		BlockState earth = Blocks.COARSE_DIRT.defaultBlockState(), planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
		// the shell: stone walls, a dark ceiling; a beaten-earth ring, planks round it
		for (int out = 1; out <= n + 1; out++) {
			for (int side = -h - 1; side <= h + 1; side++) {
				boolean wall = out == n + 1 || side == -h - 1 || side == h + 1;
				int dOut = Math.abs(out - (h + 1)), dSide = Math.abs(side);
				boolean inRing = makeshift || Math.max(dOut, dSide) <= RING_HALF + 1;
				for (int y = fy; y <= top; y++) {
					BlockPos p = pitAt(door, way, out, side, y);
					BlockState state = wall && y > fy && y < top ? stone(random) : y == fy ? (inRing && !wall ? earth : planks)
						: y == top ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState();
					set(level, p.getX(), p.getY(), p.getZ(), state);
				}
			}
		}
		// the way through from the den
		set(level, door.getX(), y1, door.getZ(), Blocks.AIR.defaultBlockState());
		set(level, door.getX(), y1 + 1, door.getZ(), Blocks.AIR.defaultBlockState());
		BlockState fence = Blocks.SPRUCE_FENCE.defaultBlockState();
		if (makeshift) {
			// posts at its corners, a lantern on each by the door
			for (int out : new int[] {1, n}) {
				for (int side : new int[] {-h, h}) {
					BlockPos p = pitAt(door, way, out, side, y1);
					set(level, p.getX(), p.getY(), p.getZ(), fence);
					if (out == n) {
						set(level, p.getX(), p.getY() + 1, p.getZ(), Blocks.LANTERN.defaultBlockState());
					}
				}
			}
		} else {
			// the ropes: a fence round the ring, a gate on the door's side
			int r = RING_HALF + 1;
			for (int out = h + 1 - r; out <= h + 1 + r; out++) {
				for (int side = -r; side <= r; side++) {
					if (Math.max(Math.abs(out - (h + 1)), Math.abs(side)) != r) {
						continue;
					}
					BlockPos p = pitAt(door, way, out, side, y1);
					BlockState s = out == h + 1 - r && side == 0
						? Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, way)
						: fence;
					set(level, p.getX(), p.getY(), p.getZ(), s);
				}
			}
			// benches for the crowd along the far wall, crates in its corners
			for (int side = -h + 1; side <= h - 1; side += 2) {
				BlockPos p = pitAt(door, way, n, side, y1);
				set(level, p.getX(), p.getY(), p.getZ(), Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, way));
			}
			BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
			for (int side : new int[] {-h, h}) {
				BlockPos p = pitAt(door, way, n, side, y1);
				set(level, p.getX(), p.getY(), p.getZ(), barrel);
			}
		}
		// lanterns over the ring, and one by the door
		BlockState hung = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		BlockPos over = pitAt(door, way, h + 1, 0, ceil);
		set(level, over.getX(), over.getY(), over.getZ(), hung);
		if (!makeshift) {
			for (int side : new int[] {-h, h}) {
				BlockPos p = pitAt(door, way, h + 1, side, ceil);
				set(level, p.getX(), p.getY(), p.getZ(), hung);
			}
		}
		BlockPos center = pitAt(door, way, h + 1, 0, y1);
		BlockPos a = pitAt(door, way, 1, -h, y1), b = pitAt(door, way, n, h, y1 + HEIGHT - 1);
		BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), y1, Math.min(a.getZ(), b.getZ()));
		BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), y1 + HEIGHT - 1, Math.max(a.getZ(), b.getZ()));
		return new Pit(center, min, max, makeshift);
	}

	/**
	 * {@code f}'s pit under its seat (a village's lock-up; a realm's is {@link Gaols}), dug if it isn't yet ({@code known}:
	 * where it was dug, or null): the spot a prisoner stands in.
	 */
	static BlockPos cell(ServerLevel level, Faction f, @Nullable BlockPos known) {
		if (known != null && level.getBlockState(known.below()).is(Blocks.COBBLESTONE)) {
			return known;
		}
		BlockPos seat = f.seat();
		level.getChunk(seat);
		RandomSource random = level.getRandom();
		BlockPos at = null;
		for (int i = 0; i < CELL_TRIES; i++) {
			BlockPos c = seat.below(CELL_DEPTH + i * CELL_STEP);
			at = c;
			boolean clear = true;
			for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, -1, -2), c.offset(2, 3, 2))) {
				if (level.getBlockEntity(p) != null || !level.getFluidState(p).isEmpty()) {
					clear = false;
					break;
				}
			}
			if (clear) {
				break;
			}
		}
		int cx = at.getX(), cy = at.getY(), cz = at.getZ();
		for (int x = cx - 2; x <= cx + 2; x++) {
			for (int z = cz - 2; z <= cz + 2; z++) {
				for (int y = cy - 1; y <= cy + 3; y++) {
					if (level.getBlockEntity(new BlockPos(x, y, z)) != null) {
						continue;
					}
					boolean edge = x == cx - 2 || x == cx + 2 || z == cz - 2 || z == cz + 2 || y == cy - 1 || y == cy + 3;
					set(level, x, y, z, !edge ? Blocks.AIR.defaultBlockState() : y == cy - 1 ? Blocks.COBBLESTONE.defaultBlockState() : stone(random));
				}
			}
		}
		set(level, cx - 1, cy, cz - 1, Blocks.HAY_BLOCK.defaultBlockState());
		set(level, cx + 1, cy + 2, cz + 1, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		return at;
	}

	/** (0.7.412) The lower half of the cell door at {@code cell} (the story's sentences set one in the east wall): a prisoner's way out. */
	static BlockPos doorAt(BlockPos cell) {
		return cell.offset(2, 0, 0);
	}

	/**
	 * (0.7.412) Sets an iron door in the east wall of the cell at {@code cell}, shut (locked: a prisoner picks it or pays at
	 * it). (0.7.571) Andy: "you should not just teleport out of the jail cell upon lockpicking": behind the door the cells
	 * now have a way up ({@link #passage}), dug the first time, so a door that opens is walked out of.
	 */
	static void cellDoor(ServerLevel level, BlockPos cell) {
		BlockPos low = doorAt(cell);
		passage(level, cell);
		BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST).setValue(DoorBlock.OPEN, false);
		set(level, low.getX(), low.getY(), low.getZ(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(level, low.getX(), low.getY() + 1, low.getZ(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	/** (0.7.571) The cell door at {@code cell} swings open (picked, paid, or the sentence served): the prisoner walks out. */
	static void openDoor(ServerLevel level, BlockPos cell) {
		BlockPos low = doorAt(cell);
		if (!level.getBlockState(low).is(Blocks.IRON_DOOR)) {
			cellDoor(level, cell);
		}
		for (BlockPos p : new BlockPos[] {low, low.above()}) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.IRON_DOOR)) {
				level.setBlock(p, state.setValue(DoorBlock.OPEN, true), Block.UPDATE_CLIENTS);
			}
		}
	}

	/**
	 * (0.7.571) The jailer's way down to the cells at {@code cell} (dug once): a passage on from the door
	 * ({@link #PASSAGE_RUN} blocks east), then a laddered shaft up to a trapdoor in the first floor above the cells, by the
	 * seat. Anything with a block entity is left be.
	 */
	static void passage(ServerLevel level, BlockPos cell) {
		int cx = cell.getX(), cy = cell.getY(), cz = cell.getZ();
		int sx = cx + 2 + PASSAGE_RUN;
		if (level.getBlockState(new BlockPos(sx, cy, cz)).is(Blocks.LADDER)) {
			return;
		}
		RandomSource random = level.getRandom();
		// the passage: two high, walled, on a cobbled floor
		for (int x = cx + 3; x <= sx; x++) {
			wall(level, x, cy - 1, cz, Blocks.COBBLESTONE.defaultBlockState());
			wall(level, x, cy + 2, cz, stone(random));
			for (int y = cy; y <= cy + 1; y++) {
				clear(level, x, y, cz);
				shore(level, x, y, cz - 1, random);
				shore(level, x, y, cz + 1, random);
			}
		}
		// the shaft: from the passage up to the first open floor above the cells (no higher than a little over the seat)
		// (the cells lie at least CELL_DEPTH under the seat: a cave nearer the cells than the seat's floor doesn't count)
		int highest = Math.max(cy + 4, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx, cz));
		int top = highest;
		for (int y = Math.min(highest, cy + CELL_DEPTH - 3); y <= highest; y++) {
			BlockPos p = new BlockPos(sx, y, cz);
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getFluidState(p).isEmpty()) {
				top = y;
				break;
			}
		}
		shore(level, sx + 1, cy - 1, cz, random);
		for (int y = cy; y < top; y++) {
			shore(level, sx + 1, y, cz, random);
			if (y > cy + 1) {
				shore(level, sx - 1, y, cz, random);
				shore(level, sx, y, cz - 1, random);
				shore(level, sx, y, cz + 1, random);
			}
			if (y < top - 1 && level.getBlockEntity(new BlockPos(sx, y, cz)) == null) {
				set(level, sx, y, cz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
			}
		}
		// the hatch, shut, in the floor it comes up through
		if (level.getBlockEntity(new BlockPos(sx, top - 1, cz)) == null) {
			set(level, sx, top - 1, cz, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
				.setValue(TrapDoorBlock.FACING, Direction.WEST).setValue(TrapDoorBlock.OPEN, false));
		}
	}

	private static void clear(ServerLevel level, int x, int y, int z) {
		if (level.getBlockEntity(new BlockPos(x, y, z)) == null) {
			set(level, x, y, z, Blocks.AIR.defaultBlockState());
		}
	}

	private static void wall(ServerLevel level, int x, int y, int z, BlockState state) {
		if (level.getBlockEntity(new BlockPos(x, y, z)) == null) {
			set(level, x, y, z, state);
		}
	}

	/** A wall stone where there's air or water (a cave, an aquifer): the passage stays sealed. */
	private static void shore(ServerLevel level, int x, int y, int z, RandomSource random) {
		BlockPos p = new BlockPos(x, y, z);
		BlockState state = level.getBlockState(p);
		if (level.getBlockEntity(p) == null && (state.isAir() || !level.getFluidState(p).isEmpty() || state.canBeReplaced())) {
			set(level, x, y, z, stone(random));
		}
	}

	/** Where a prisoner is let out: open ground by the seat. */
	static Vec3 release(ServerLevel level, Faction f) {
		BlockPos seat = f.seat();
		int x = seat.getX() + 3, z = seat.getZ() + 3;
		level.getChunk(new BlockPos(x, 0, z));
		return new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
	}

	static BlockState stone(RandomSource random) {
		float r = random.nextFloat();
		return (r < MOSSY ? Blocks.MOSSY_STONE_BRICKS : r < MOSSY + CRACKED ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
	}

	/** A coloured block by name (they have no {@code Blocks} fields in 26.3). */
	private static BlockState colored(String name) {
		Block b = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name));
		return b.defaultBlockState();
	}

	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
	}
}
