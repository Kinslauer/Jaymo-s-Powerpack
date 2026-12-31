package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The rooms in a building, and what each one is (Andy, 2026-12-21, after a king held court in his castle's kitchen: "it
 * seems the issue is you dont quite know which room is which"). A building is read floor by floor: a room is floor to stand
 * on (two blocks high, a roof over it), closed in by walls and doors. Then each is named from what's in it (his picks,
 * 2026-12-22):
 * <ul>
 * <li>a room someone marked with the Room Marker ({@link RoomMarks}) is what they marked it, always;</li>
 * <li>a throne, or a chair at the end of a carpet runner: the throne room ({@link #throne});</li>
 * <li>furnaces, smokers, ovens or stoves: the kitchen;</li>
 * <li>beds: a bedroom; rows of plain beds, the barracks; the grandest bed in the building, the royal bedchamber;</li>
 * <li>an altar, or a lectern with pews: the chapel; bookshelves: the library; many chests and barrels: the storeroom;
 * anvils, grindstones and the like: a workshop;</li>
 * <li>the biggest room off the entrance with none of these: the great hall.</li>
 * </ul>
 * Court is held in the throne room ({@link #court}): on its own throne if it has one, else in the great hall; never in a
 * kitchen, a bedroom, a workshop, a storeroom or a corridor.
 */
public final class Rooms {
	/** What a room is. Its id is the Room Marker's word for it ("room:" + id in a marks file). */
	public enum Kind {
		THRONE_ROOM, GREAT_HALL, KITCHEN, ROYAL_BEDCHAMBER, BEDROOM, BARRACKS, GUARD_ROOM, CHAPEL, LIBRARY, STOREROOM, TREASURY, ARMOURY,
		WORKSHOP, STABLE, CELLS, CORRIDOR, ROOM;

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static @Nullable Kind of(String id) {
			for (Kind k : values()) {
				if (k.id().equals(id)) {
					return k;
				}
			}
			return null;
		}

		/** Never where court is held (Andy's pick r4). */
		boolean noCourt() {
			return this == KITCHEN || this == BEDROOM || this == ROYAL_BEDCHAMBER || this == BARRACKS || this == WORKSHOP || this == STOREROOM
				|| this == CORRIDOR || this == CELLS || this == STABLE;
		}
	}

	/** A throne a room has: the seat, where one stands before it (and walks to), and the way its back is. */
	public record Throne(BlockPos seat, BlockPos front, Direction back) {
	}

	/**
	 * A room: what it is, whether someone marked it, its floor's height (where one stands), the cells one stands in, its
	 * throne (if it has one), its best bed (the head) and how grand that is, and the most carpet of one colour on its floor.
	 */
	public record Room(Kind kind, boolean marked, int floor, List<BlockPos> cells, @Nullable Throne throne, @Nullable BlockPos bed, int grandeur,
		int carpet) {
		Room as(Kind kind) {
			return new Room(kind, this.marked, this.floor, this.cells, this.throne, this.bed, this.grandeur, this.carpet);
		}

		boolean has(BlockPos pos) {
			return this.cells.contains(pos);
		}

		/** Narrow (a corridor, a stair landing): no more than two blocks across one way. */
		boolean narrow() {
			int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
			for (BlockPos c : this.cells) {
				x0 = Math.min(x0, c.getX());
				x1 = Math.max(x1, c.getX());
				z0 = Math.min(z0, c.getZ());
				z1 = Math.max(z1, c.getZ());
			}
			return x1 - x0 < 2 || z1 - z0 < 2;
		}
	}

	/** Fewer cells than this is no room; the most read in one room; how far up a roof is looked for. */
	static final int LEAST = 6, MOST = 4096, ROOF_SCAN = 12;
	/** A great hall has at least this much floor; a runner at least this many carpets; barracks this many beds. */
	static final int HALL_LEAST = 20, RUNNER_LEAST = 4, BARRACKS_LEAST = 3;
	/** With no throne anywhere, a room with at least this much carpet of one colour laid on its floor is the throne room. */
	static final int CARPETED_LEAST = 8;
	/** How far down from a throne its dais' steps go, and how far its runner is followed. */
	static final int DAIS_STEPS = 4, RUNNER_REACH = 24;

	private Rooms() {
	}

	// ---- reading -------------------------------------------------------------------------------------------------------

	/**
	 * The rooms in {@code box}, each named ({@link Kind}); {@code entrance} (the cell inside its door to the outside, or
	 * null) for the great hall. Read only from loaded land.
	 */
	public static List<Room> read(ServerLevel level, BoundingBox box, @Nullable BlockPos entrance) {
		return read(level, box, entrance, ROOF_SCAN);
	}

	/** ... looking {@code roof} blocks up for one (a great hall's vault may be far over the floor). */
	static List<Room> read(ServerLevel level, BoundingBox box, @Nullable BlockPos entrance, int roof) {
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
			return List.of();
		}
		Map<BlockPos, Kind> marks = RoomMarks.marks(level, box);
		Set<BlockPos> seen = new HashSet<>();
		List<Room> rooms = new ArrayList<>();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = box.minY() + 1; y <= box.maxY() - 1; y++) {
			for (int x = box.minX(); x <= box.maxX(); x++) {
				for (int z = box.minZ(); z <= box.maxZ(); z++) {
					at.set(x, y, z);
					if (seen.contains(at) || !cell(level, at, roof)) {
						continue;
					}
					List<BlockPos> cells = flood(level, at.immutable(), box, seen, roof);
					if (cells.size() >= LEAST) {
						rooms.add(name(level, y, cells, marks));
					}
				}
			}
		}
		// the grandest bed in the building is the ruler's
		Room royal = null;
		for (Room r : rooms) {
			if (r.kind() == Kind.ROYAL_BEDCHAMBER && r.marked()) {
				royal = null;
				break;
			}
			if (!r.marked() && r.kind() == Kind.BEDROOM && (royal == null || r.grandeur() > royal.grandeur())) {
				royal = r;
			}
		}
		// no throne in the building (none found, none marked): the most carpeted room with nothing else in it is the throne room
		// (a castle's runner and dais with no seat we know for a throne: the clip's keep, where the king sat in the kitchen)
		Room carpeted = null;
		if (rooms.stream().noneMatch(r -> r.kind() == Kind.THRONE_ROOM)) {
			for (Room r : rooms) {
				if (!r.marked() && r.kind() == Kind.ROOM && !r.narrow() && r.carpet() >= CARPETED_LEAST && (carpeted == null || r.carpet() > carpeted.carpet())) {
					carpeted = r;
				}
			}
		}
		// the biggest room off the entrance with nothing else in it is the great hall
		Room hall = null;
		boolean markedHall = rooms.stream().anyMatch(r -> r.marked() && r.kind() == Kind.GREAT_HALL);
		if (!markedHall) {
			for (Room r : rooms) {
				if (r == carpeted || r.marked() || r.kind() != Kind.ROOM || r.narrow() || r.cells().size() < HALL_LEAST) {
					continue;
				}
				boolean off = entrance != null && Math.abs(r.floor() - entrance.getY()) <= 1
					&& r.cells().stream().anyMatch(c -> c.distManhattan(entrance) <= 3);
				boolean best = hall == null || off && !offEntrance(hall, entrance) || off == offEntrance(hall, entrance)
					&& r.cells().size() > hall.cells().size();
				if (best) {
					hall = r;
				}
			}
		}
		List<Room> out = new ArrayList<>(rooms.size());
		for (Room r : rooms) {
			out.add(r == royal ? r.as(Kind.ROYAL_BEDCHAMBER) : r == hall ? r.as(Kind.GREAT_HALL) : r == carpeted ? r.as(Kind.THRONE_ROOM) : r);
		}
		return out;
	}

	private static boolean offEntrance(Room r, @Nullable BlockPos entrance) {
		return entrance != null && Math.abs(r.floor() - entrance.getY()) <= 1 && r.cells().stream().anyMatch(c -> c.distManhattan(entrance) <= 3);
	}

	/** Where someone stands: two blocks to stand in, something to stand on, dry, and a roof over it. */
	static boolean cell(ServerLevel level, BlockPos at) {
		return cell(level, at, ROOF_SCAN);
	}

	private static boolean cell(ServerLevel level, BlockPos at, int roof) {
		BlockPos below = at.below();
		return passable(level, at) && passable(level, at.above()) && !passable(level, below) && level.getFluidState(at).isEmpty()
			&& Seats.roofed(level, at, roof);
	}

	/** Nothing to bump into but a carpet, a pressure plate, a torch or the like. Land that isn't made yet is no way through: reading it holds the whole server up till it is. */
	static boolean passable(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at)) {
			return false;
		}
		BlockState state = level.getBlockState(at);
		if (state.isAir()) {
			return true;
		}
		VoxelShape shape = state.getCollisionShape(level, at);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.1875;
	}

	/** The room on the floor at {@code start}'s height round it, inside {@code box}. */
	private static List<BlockPos> flood(ServerLevel level, BlockPos start, BoundingBox box, Set<BlockPos> seen, int roof) {
		List<BlockPos> cells = new ArrayList<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(start);
		seen.add(start);
		while (!queue.isEmpty() && cells.size() < MOST) {
			BlockPos c = queue.poll();
			cells.add(c);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = c.relative(d);
				if (box.isInside(n) && !seen.contains(n) && cell(level, n, roof)) {
					seen.add(n);
					queue.add(n);
				}
			}
		}
		return List.copyOf(cells);
	}

	/** The room {@code cells} on the floor at {@code y}, named by what's in it (or by a mark in it). */
	private static Room name(ServerLevel level, int y, List<BlockPos> cells, Map<BlockPos, Kind> marks) {
		Set<BlockPos> in = new HashSet<>(cells);
		Kind marked = null;
		for (BlockPos c : cells) {
			Kind k = marks.get(c);
			if (k != null) {
				marked = k;
				break;
			}
		}
		// what's in it: on its floor, up to the ceiling, and against its walls
		int fires = 0, chests = 0, shelves = 0, pews = 0, tools = 0, altars = 0, lecterns = 0;
		Map<String, Integer> bedColours = new HashMap<>();
		BlockPos bestBed = null;
		int grandeur = -1;
		Set<BlockPos> looked = new HashSet<>();
		for (BlockPos c : cells) {
			for (int dy = 0; dy <= 2; dy++) {
				looked.add(c.above(dy));
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = c.relative(d);
				if (!in.contains(n)) {
					looked.add(n);
					looked.add(n.above());
				}
			}
		}
		for (BlockPos p : looked) {
			BlockState s = level.getBlockState(p);
			if (s.isAir()) {
				continue;
			}
			String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
			if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) {
				String colour = ((BedBlock)s.getBlock()).getColor().getName();
				bedColours.merge(colour, 1, Integer::sum);
				int g = grandeur(level, p, s, in);
				if (g > grandeur) {
					grandeur = g;
					bestBed = p.immutable();
				}
			} else if (Flues.smokes(s) && !s.is(BlockTags.CAMPFIRES)) {
				fires++;
			} else if (s.getBlock() instanceof ChestBlock || s.getBlock() instanceof BarrelBlock || path.contains("crate")) {
				chests++;
			} else if (s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF) || path.contains("bookshelf")) {
				shelves++;
			} else if (s.is(Blocks.LECTERN)) {
				lecterns++;
			} else if (path.contains("altar")) {
				altars++;
			} else if (s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM && in.contains(p)) {
				pews++;
			} else if (s.is(BlockTags.ANVIL) || s.is(Blocks.GRINDSTONE) || s.is(Blocks.SMITHING_TABLE) || s.is(Blocks.STONECUTTER) || s.is(Blocks.LOOM)
				|| s.is(Blocks.FLETCHING_TABLE) || s.is(Blocks.CARTOGRAPHY_TABLE)) {
				tools++;
			}
		}
		int beds = bedColours.values().stream().mapToInt(Integer::intValue).sum();
		Throne throne = throne(level, cells, in);
		Kind kind;
		if (marked != null) {
			kind = marked;
		} else if (throne != null) {
			kind = Kind.THRONE_ROOM;
		} else if (fires >= 2 || fires >= 1 && beds == 0) {
			kind = Kind.KITCHEN;
		} else if (beds >= BARRACKS_LEAST && bedColours.values().stream().anyMatch(n -> n >= BARRACKS_LEAST)) {
			kind = Kind.BARRACKS;
		} else if (beds > 0) {
			kind = Kind.BEDROOM;
		} else if (altars > 0 || lecterns > 0 && pews >= 4 && shelves < 3) {
			kind = Kind.CHAPEL;
		} else if (shelves >= 6) {
			kind = Kind.LIBRARY;
		} else if (chests >= 4) {
			kind = Kind.STOREROOM;
		} else if (tools >= 2) {
			kind = Kind.WORKSHOP;
		} else {
			kind = Kind.ROOM;
		}
		// the carpet laid on its floor (a runner, a royal carpet), the most of one colour
		Map<Block, Integer> carpets = new HashMap<>();
		for (BlockPos c : cells) {
			BlockState s = level.getBlockState(c);
			if (s.is(BlockTags.WOOL_CARPETS)) {
				carpets.merge(s.getBlock(), 1, Integer::sum);
			}
		}
		int carpet = carpets.values().stream().mapToInt(Integer::intValue).max().orElse(0);
		Room room = new Room(kind, marked != null, y, cells, throne, bestBed, Math.max(grandeur, 0), carpet);
		if (kind == Kind.ROOM && room.narrow() && cells.size() < HALL_LEAST * 2) {
			room = room.as(Kind.CORRIDOR);
		}
		return room;
	}

	/** How grand the bed at {@code head} is: a double bed (another beside it), coloured, in a room with carpet and room to spare. */
	private static int grandeur(ServerLevel level, BlockPos head, BlockState state, Set<BlockPos> room) {
		int g = 0;
		Direction facing = state.getValue(BedBlock.FACING);
		for (Direction side : new Direction[] {facing.getClockWise(), facing.getCounterClockWise()}) {
			BlockState beside = level.getBlockState(head.relative(side));
			if (beside.getBlock() instanceof BedBlock && beside.getValue(BedBlock.PART) == BedPart.HEAD) {
				g += 100;
			}
		}
		if (((BedBlock)state.getBlock()).getColor() != net.minecraft.world.item.DyeColor.WHITE) {
			g += 20;
		}
		for (BlockPos c : room) {
			if (level.getBlockState(c).is(BlockTags.WOOL_CARPETS)) {
				g += 2;
			}
		}
		return g + Math.min(room.size(), 60);
	}

	// ---- thrones -------------------------------------------------------------------------------------------------------

	/** Whether {@code s} could be a throne: one called so, or a chair, a seat or a bottom stair. */
	private static boolean seatLike(BlockState s) {
		String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
		return path.contains("throne") || path.contains("chair") || path.endsWith("_seat")
			|| s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM;
	}

	/** Whether {@code s} is a throne by name (a furniture mod's). */
	private static boolean namedThrone(BlockState s) {
		return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("throne");
	}

	/** The way one sitting on {@code s} at {@code p} faces: a stair's open side, else the open side toward the room. */
	private static @Nullable Direction facing(ServerLevel level, BlockPos p, BlockState s, Set<BlockPos> room) {
		if (s.getBlock() instanceof StairBlock) {
			return s.getValue(StairBlock.FACING).getOpposite();
		}
		if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
			return s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (room.contains(p.relative(d)) || room.contains(p.relative(d).below())) {
				return d;
			}
		}
		return null;
	}

	/**
	 * The room's own throne, if it has one: a block called a throne, or a chair (a seat, a bottom stair) at the end of a
	 * carpet runner, on the floor or up to {@link #DAIS_STEPS} steps up a dais, with room to sit (nothing over it).
	 */
	static @Nullable Throne throne(ServerLevel level, List<BlockPos> cells, Set<BlockPos> in) {
		Set<BlockPos> candidates = new HashSet<>();
		for (BlockPos c : cells) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				for (int dy = -1; dy <= DAIS_STEPS; dy++) {
					candidates.add(c.relative(d).above(dy));
				}
			}
		}
		Throne best = null;
		int bestScore = 0;
		for (BlockPos p : candidates) {
			BlockState s = level.getBlockState(p);
			if (!seatLike(s) || !passable(level, p.above())) {
				continue;
			}
			Direction face = facing(level, p, s, in);
			if (face == null) {
				continue;
			}
			boolean named = namedThrone(s);
			int runner = runner(level, p, face);
			if (!named && runner < RUNNER_LEAST) {
				continue;
			}
			// (a staircase's steps aren't a throne: nothing of a stair straight behind it, up a step)
			if (!named && level.getBlockState(p.relative(face.getOpposite()).above()).getBlock() instanceof StairBlock) {
				continue;
			}
			BlockPos front = standing(level, p.relative(face), p.getY());
			if (front == null) {
				continue;
			}
			int score = runner + (named ? 50 : 0);
			if (score > bestScore) {
				bestScore = score;
				best = new Throne(p.immutable(), front, face.getOpposite());
			}
		}
		return best;
	}

	/** Where one sits on a throne: the seat, how high up it, and the way one faces. */
	record Sit(BlockPos seat, double height, float yaw) {
	}

	/**
	 * The throne a ruler standing at {@code front} sits on: a seat beside it (or a step up, on a dais) that faces it, our own
	 * stair throne or the room's own; null if there's none.
	 */
	static @Nullable Sit sitBefore(ServerLevel level, BlockPos front) {
		for (int dy = 0; dy <= 1; dy++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos p = front.relative(d).above(dy);
				BlockState s = level.getBlockState(p);
				if (!seatLike(s) || !passable(level, p.above()) || facing(level, p, s, Set.of(front, front.above())) != d.getOpposite()) {
					continue;
				}
				double height = SitDownTalks.seatHeight(level, p);
				if (height < 0.0) {
					// (a furniture mod's throne or chair: sit on its top)
					var shape = s.getCollisionShape(level, p);
					height = shape.isEmpty() ? 0.5 : Math.clamp(shape.max(Direction.Axis.Y), 0.3, 1.0);
				}
				return new Sit(p.immutable(), height, d.getOpposite().toYRot());
			}
		}
		return null;
	}

	/** How many carpets lie along the way {@code face} from the seat at {@code seat}, down its dais' steps. */
	private static int runner(ServerLevel level, BlockPos seat, Direction face) {
		int carpets = 0, steps = 0;
		BlockPos p = seat;
		for (int i = 1; i <= RUNNER_REACH; i++) {
			p = p.relative(face);
			BlockPos carpet = null;
			for (int dy = 1; dy >= -DAIS_STEPS - 1; dy--) {
				if (level.getBlockState(p.above(dy)).is(BlockTags.WOOL_CARPETS)) {
					carpet = p.above(dy);
					break;
				}
			}
			if (carpet != null) {
				carpets++;
				p = carpet;
				continue;
			}
			// (a step down off the dais, the runner further on)
			if (carpets == 0 && steps < DAIS_STEPS && (level.getBlockState(p).getBlock() instanceof StairBlock
				|| level.getBlockState(p.below()).getBlock() instanceof StairBlock)) {
				steps++;
				continue;
			}
			break;
		}
		return carpets;
	}

	/** Where one stands at {@code column}, within a few blocks of {@code y}; null if nowhere. */
	private static @Nullable BlockPos standing(ServerLevel level, BlockPos column, int y) {
		for (int dy : new int[] {0, -1, 1, -2, -3, -4}) {
			BlockPos p = column.atY(y + dy);
			if (passable(level, p) && passable(level, p.above()) && !passable(level, p.below())) {
				return p;
			}
		}
		return null;
	}

	// ---- court ----------------------------------------------------------------------------------------------------------

	/**
	 * Where court is held among {@code rooms} (Andy's pick r4): the throne room (one with its own throne first, one marked
	 * before one read), else the great hall; else the biggest room that's none of the rooms court is never held in (a
	 * kitchen, a bedroom, a workshop, a storeroom, a corridor); null if there's none.
	 */
	public static @Nullable Room court(List<Room> rooms) {
		Comparator<Room> order = Comparator.comparing((Room r) -> r.throne() == null).thenComparing(r -> !r.marked())
			.thenComparing(Comparator.comparingInt((Room r) -> r.cells().size()).reversed());
		for (Kind kind : new Kind[] {Kind.THRONE_ROOM, Kind.GREAT_HALL}) {
			Room best = rooms.stream().filter(r -> r.kind() == kind).min(order).orElse(null);
			if (best != null) {
				return best;
			}
		}
		return rooms.stream().filter(r -> !r.kind().noCourt() && !r.narrow() && r.cells().size() >= HALL_LEAST / 2).min(order).orElse(null);
	}

	/** The room of {@code rooms} that's {@code kind}, marked first, then the biggest; null if none. */
	public static @Nullable Room find(List<Room> rooms, Kind kind) {
		return rooms.stream().filter(r -> r.kind() == kind).min(Comparator.comparing((Room r) -> !r.marked())
			.thenComparing(Comparator.comparingInt((Room r) -> r.cells().size()).reversed())).orElse(null);
	}
}
