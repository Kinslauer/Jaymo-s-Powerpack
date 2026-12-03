package com.jaymoskingdoms;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * Epic towns' interiors (Andy, 2026-12-02: "our villages have a bad problem with interiors, that is what i think prevents
 * me from seeing the active work"; his picks the same day). Read off Epic Structures: Villages' own templates: 26 of its
 * trade buildings hold no job block of their trade (a snowy butcher's with no smoker, temples with no brewing stand),
 * 37 of its 50 plain homes hold 347 job blocks as ornaments, and a fifth to two fifths of its job blocks stand where
 * nobody can walk up to them. So a villager took up a trade at a lectern in somebody's bedroom, or one it could never
 * reach, and nobody was ever seen working in the shop. Once per house, as it loads ({@link VillagePieces}):
 * <ul>
 * <li>a trade building keeps one job block of its own trade that its floor reaches; if it has none, one is set against a
 * wall of its main room where the worker can stand at it ({@link #JOB_BLOCKS});</li>
 * <li>every other job block in a house (a plain home's ornaments, a shop's unreachable or second ones, another trade's)
 * is swapped for a Hearthstead piece of furniture that looks the part and holds no job ({@link #SWAPS}): a lectern for a
 * writing desk, a loom for a weaving frame, a smoker for a cooking pot (still a home cook's stove). Without Hearthstead
 * only the blocks with a plain stand-in are swapped (a crafting table, a furnace). Barrels are left: they hold the
 * house's things;</li>
 * <li>a home with beds that has no stove, no table or nowhere to keep things gets a Hearthstead cooking pot, a table and a
 * chair, a chest, against its walls, leaving its floor walkable ({@link #furnish}; only with Hearthstead).</li>
 * </ul>
 * Farms and pens are left as they are (their composters are the farmers'). A room's floor is the walkable floor reached
 * from its door ({@link Seats#room}); nothing is set where it would cut that floor in two.
 */
final class Interiors {
	/** Each trade building (a word in its template's name) and its job block. */
	static final Map<String, Block> JOB_BLOCKS = new LinkedHashMap<>();
	static {
		JOB_BLOCKS.put("butcher", Blocks.SMOKER);
		JOB_BLOCKS.put("armorer", Blocks.BLAST_FURNACE);
		JOB_BLOCKS.put("armourer", Blocks.BLAST_FURNACE);
		JOB_BLOCKS.put("tool_smith", Blocks.SMITHING_TABLE);
		JOB_BLOCKS.put("toolsmith", Blocks.SMITHING_TABLE);
		JOB_BLOCKS.put("weaponsmith", Blocks.GRINDSTONE);
		JOB_BLOCKS.put("weapon_smith", Blocks.GRINDSTONE);
		JOB_BLOCKS.put("cartographer", Blocks.CARTOGRAPHY_TABLE);
		JOB_BLOCKS.put("fletcher", Blocks.FLETCHING_TABLE);
		JOB_BLOCKS.put("shepherd", Blocks.LOOM);
		JOB_BLOCKS.put("tannery", Blocks.CAULDRON);
		JOB_BLOCKS.put("library", Blocks.LECTERN);
		JOB_BLOCKS.put("temple", Blocks.BREWING_STAND);
		JOB_BLOCKS.put("fisher", Blocks.BARREL);
		JOB_BLOCKS.put("mason", Blocks.STONECUTTER);
	}

	/** A job block kept as an ornament: the Hearthstead furniture it becomes, and the plain block without Hearthstead (null: left). */
	record Swap(String hearth, @Nullable Block plain) {
	}

	static final Map<Block, Swap> SWAPS = Map.ofEntries(
		Map.entry(Blocks.LECTERN, new Swap("writing_desk", Blocks.BOOKSHELF)),
		Map.entry(Blocks.BREWING_STAND, new Swap("potion_shelf", null)),
		Map.entry(Blocks.SMOKER, new Swap("cooking_pot", Blocks.FURNACE)),
		Map.entry(Blocks.BLAST_FURNACE, new Swap("bread_oven", Blocks.FURNACE)),
		Map.entry(Blocks.CARTOGRAPHY_TABLE, new Swap("map_table", Blocks.CRAFTING_TABLE)),
		Map.entry(Blocks.SMITHING_TABLE, new Swap("anvil_stump", Blocks.CRAFTING_TABLE)),
		Map.entry(Blocks.GRINDSTONE, new Swap("anvil_stump", null)),
		Map.entry(Blocks.FLETCHING_TABLE, new Swap("carpenter_bench", Blocks.CRAFTING_TABLE)),
		Map.entry(Blocks.LOOM, new Swap("weaving_frame", Blocks.CRAFTING_TABLE)),
		Map.entry(Blocks.STONECUTTER, new Swap("carpenter_bench", Blocks.CRAFTING_TABLE)),
		Map.entry(Blocks.COMPOSTER, new Swap("barrel_planter", null)),
		Map.entry(Blocks.CAULDRON, new Swap("water_barrel", null)),
		Map.entry(Blocks.WATER_CAULDRON, new Swap("water_barrel", null)));

	/** Free floor a room keeps after anything is set in it (cells). */
	static final int FLOOR_LEFT = 6;

	private Interiors() {
	}

	/** Fits out the Epic house in {@code box} (its template {@code name}); true once it's done (it always is). */
	static boolean outfit(ServerLevel level, BoundingBox box, String name) {
		if (!name.contains("/houses/") || name.contains("farm") || name.contains("animal_pen") || name.contains("stable")) {
			return true;
		}
		String trade = trade(name);
		Block own = trade == null ? null : JOB_BLOCKS.get(trade);
		Seats.Room room = Seats.room(level, new Seats.Building(box, name), box.getCenter());
		Set<BlockPos> floor = room == null ? new HashSet<>() : walkable(room);
		boolean kept = false;
		for (BlockPos p : jobSites(level, box)) {
			BlockState st = level.getBlockState(p);
			if (own != null && !kept && (st.is(own) || own == Blocks.CAULDRON && st.getBlock() instanceof net.minecraft.world.level.block.AbstractCauldronBlock)
				&& (room == null || beside(floor, p))) {
				kept = true;
				continue;
			}
			if (st.getBlock() instanceof BarrelBlock) {
				// (a barrel holds the house's things: left, whoever claims it)
				continue;
			}
			swap(level, p, st);
		}
		if (own != null && !kept && room != null) {
			BlockPos at = wallSpot(level, room, floor);
			if (at != null) {
				Direction out = awayFromWall(level, at);
				level.setBlock(at, Hearthstead.facing(own, out), Block.UPDATE_ALL);
				floor.remove(at);
			}
		}
		if (trade == null && room != null && Hearthstead.LOADED && hasBed(level, box)) {
			furnish(level, box, name, room, floor);
		}
		return true;
	}

	/** The trade {@code name} is a building for (one of {@link #JOB_BLOCKS}), or null for a home. */
	static @Nullable String trade(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		int cut = n.lastIndexOf('/');
		String file = cut >= 0 ? n.substring(cut + 1) : n;
		for (String t : JOB_BLOCKS.keySet()) {
			if (file.contains(t)) {
				return t;
			}
		}
		return null;
	}

	/** The job blocks in {@code box} (any trade's, ours and other mods' too). */
	static List<BlockPos> jobSites(ServerLevel level, BoundingBox box) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState st = level.getBlockState(p);
			if (PoiTypes.hasPoi(st) && PoiTypes.forState(st).map(h -> h.is(PoiTypeTags.ACQUIRABLE_JOB_SITE)).orElse(false)) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	/** The job block at {@code p} becomes furniture that holds no job ({@link #SWAPS}); nothing if there's no stand-in. */
	static void swap(ServerLevel level, BlockPos p, BlockState st) {
		Swap s = SWAPS.get(st.getBlock());
		if (s == null) {
			return;
		}
		Direction facing = Hearthstead.facingOf(st);
		Optional<Block> hearth = Hearthstead.block(s.hearth());
		if (hearth.isPresent()) {
			level.setBlock(p, Hearthstead.facing(hearth.get(), facing.getAxis().isHorizontal() ? facing : awayFromWall(level, p)), Block.UPDATE_ALL);
		} else if (s.plain() != null) {
			level.setBlock(p, Hearthstead.facing(s.plain(), facing.getAxis().isHorizontal() ? facing : Direction.NORTH), Block.UPDATE_ALL);
		}
	}

	/** The cells of {@code room}'s floor reached from its door (all of them if it has none). */
	static Set<BlockPos> walkable(Seats.Room room) {
		Set<BlockPos> cells = new HashSet<>(room.cells());
		if (room.inside() == null || !cells.contains(room.inside())) {
			return cells;
		}
		return reached(cells, room.inside());
	}

	private static Set<BlockPos> reached(Set<BlockPos> cells, BlockPos from) {
		Set<BlockPos> seen = new HashSet<>();
		Deque<BlockPos> todo = new ArrayDeque<>();
		seen.add(from);
		todo.add(from);
		while (!todo.isEmpty()) {
			BlockPos p = todo.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = p.relative(d);
				if (cells.contains(n) && seen.add(n)) {
					todo.add(n);
				}
			}
		}
		return seen;
	}

	/** Someone on {@code floor} can stand beside the block at {@code p} (it stands on the floor, or one up on a step). */
	static boolean beside(Set<BlockPos> floor, BlockPos p) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = p.relative(d);
			if (floor.contains(n) || floor.contains(n.below())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A cell of {@code floor} against a wall, away from the door, that can take a block without cutting the floor in two
	 * or leaving it under {@link #FLOOR_LEFT}; the one nearest the room's middle, or null.
	 */
	static @Nullable BlockPos wallSpot(ServerLevel level, Seats.Room room, Set<BlockPos> floor) {
		if (floor.size() - 1 < FLOOR_LEFT) {
			return null;
		}
		BlockPos door = room.inside();
		BlockPos middle = room.middle();
		List<BlockPos> order = new ArrayList<>(floor);
		order.sort(Comparator.comparingDouble((BlockPos p) -> p.distSqr(middle)).thenComparingLong(BlockPos::asLong));
		for (BlockPos c : order) {
			if (door != null && (c.equals(door) || c.distManhattan(door) <= 1)) {
				continue;
			}
			if (!againstWall(level, c) || !level.getBlockState(c).canBeReplaced()) {
				continue;
			}
			Set<BlockPos> rest = new HashSet<>(floor);
			rest.remove(c);
			BlockPos from = door != null && rest.contains(door) ? door : rest.iterator().next();
			if (reached(rest, from).size() == rest.size() && beside(rest, c)) {
				return c;
			}
		}
		return null;
	}

	/** A wall beside {@code c}: something solid there at the feet and the head. */
	static boolean againstWall(ServerLevel level, BlockPos c) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos w = c.relative(d);
			if (!level.getBlockState(w).getCollisionShape(level, w).isEmpty() && !level.getBlockState(w.above()).getCollisionShape(level, w.above()).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** The way out of the wall beside {@code c} (what stands there faces into the room); north if no wall. */
	static Direction awayFromWall(ServerLevel level, BlockPos c) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos w = c.relative(d);
			if (!level.getBlockState(w).getCollisionShape(level, w).isEmpty() && !level.getBlockState(w.above()).getCollisionShape(level, w.above()).isEmpty()) {
				return d.getOpposite();
			}
		}
		return Direction.NORTH;
	}

	private static boolean hasBed(ServerLevel level, BoundingBox box) {
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (level.getBlockState(p).getBlock() instanceof BedBlock) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A home with nothing to cook on, eat at or keep things in gets them from Hearthstead's furniture: a cooking pot, a
	 * table with a chair at it, a chest. What it has already it keeps.
	 */
	static void furnish(ServerLevel level, BoundingBox box, String name, Seats.Room room, Set<BlockPos> floor) {
		boolean stove = false, table = false, chest = false;
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState st = level.getBlockState(p);
			String h = Hearthstead.name(st);
			stove |= WorkScenes.isStove(st) || st.is(Hearthstead.STOVES);
			table |= h != null && (Hearthstead.TABLES.contains(h) || h.equals("kitchen_counter"));
			chest |= st.getBlock() instanceof ChestBlock || st.getBlock() instanceof BarrelBlock || h != null && Hearthstead.STORAGE.containsKey(h);
		}
		String wood = name.contains("taiga") || name.contains("snowy") ? "spruce" : name.contains("savanna") || name.contains("desert") ? "birch" : "oak";
		if (!stove) {
			BlockPos at = wallSpot(level, room, floor);
			if (at != null && Hearthstead.place(level, at, "cooking_pot", awayFromWall(level, at))) {
				floor.remove(at);
			}
		}
		if (!table) {
			BlockPos at = wallSpot(level, room, floor);
			if (at != null && Hearthstead.place(level, at, wood + "_table", awayFromWall(level, at))) {
				floor.remove(at);
				// a chair at it, where that still leaves the floor whole
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos seat = at.relative(d);
					if (!floor.contains(seat) || floor.size() - 1 < FLOOR_LEFT || seat.equals(room.inside())) {
						continue;
					}
					Set<BlockPos> rest = new HashSet<>(floor);
					rest.remove(seat);
					BlockPos from = room.inside() != null && rest.contains(room.inside()) ? room.inside() : rest.iterator().next();
					if (reached(rest, from).size() == rest.size() && Hearthstead.place(level, seat, wood + "_chair", d.getOpposite())) {
						floor.remove(seat);
						break;
					}
				}
			}
		}
		if (!chest) {
			BlockPos at = wallSpot(level, room, floor);
			if (at != null) {
				level.setBlock(at, Hearthstead.facing(Blocks.CHEST, awayFromWall(level, at)), Block.UPDATE_ALL);
				floor.remove(at);
			}
		}
	}
}
