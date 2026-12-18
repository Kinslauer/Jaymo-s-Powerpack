package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's bigger camps picks, 2026-12-18) A barbarian camp laid out from other people's open builds, made ours: the tents,
 * workshop, stores, fire site, archery range and lumber and store tents of hisyamap's <b>Deserters Camps</b>, and the cage
 * pen of Faboslav's <b>It Takes a Pillage</b> (both MIT: their notices are beside the pieces, under
 * {@code data/jaymoskingdoms/structure/camp/}, and in {@code licenses/}). The pieces are read as they were saved, then made
 * a barbarian camp's: their white and grey hides brown and black, the chief's blue his camp's colour, their oak the land's
 * own wood, the cages' deepslate cobblestone, the cells' iron doors wooden ones a slipped captive can open (no levers), no
 * lanterns in the pen or on the range beside it to light a captive working at his shackle, and the magician's tent the chief's great tent (his chest
 * and skulls on its shelves). Entities and loot in the files (armour stands, frames, the illagers) are left out.
 *
 * <p>A new camp is pitched on the <b>medium</b> layout (pick c3): the fire site, the chief's great tent at the back, a
 * sleeping tent and the workshop either side of the fire, the stores and the cage pen by the gate, on the far side of the
 * fire from the chief (pick m3). As its band grows its builders add the <b>big</b> layout's pieces, one at a time, where
 * the layout keeps room for them ({@link #SLOTS}): two bunk tents, the lumber and store tents, the walls (Deserters' wall,
 * logs and stripped logs under a fence, round a square {@link #WALL} out) and the archery range. The planner never picks
 * them, and keeps everything else it builds off the room kept for them ({@link #reserved}).
 *
 * <p>Our own hide tents and palisade ({@link CampBuildings#build}) still raise a camp whose land round it isn't made yet,
 * bandit camps and the camps pitched by ruins.
 */
final class CampLayouts {
	/** The camp's inside reaches this far from the fire each way (blocks); its walls stand this far out; ground levelled this far. */
	static final int HALF = 19, WALL = 21, CLEAR = 30;
	/** The gate's gap in the front wall: this far either side of the middle. */
	static final int GATE_GAP = 2;
	/** A circle round the fire with the whole camp, walls and all, inside it (blocks). */
	static final int RING = 31;
	/** The first watch post, by the gate on the stores' side (camp frame: right of the gate, just inside it). */
	static final int FIRST_POST_X = 5, FIRST_POST_Z = -17;
	/** How often the builders are looked at for the next piece (ticks). */
	static final int GROW_EVERY = 400;
	/** Wall heights: its tall posts (logs, then a fence), the rest (logs), the gate's posts (logs, then a skull). */
	static final int WALL_POST = 3, WALL_LOW = 2, GATE_POST = 5;

	static final String FIRE_SITE = "camp_fire_site", GREAT_TENT = "camp_great_tent", SLEEPING_TENT = "camp_sleeping_tent",
		WORKSHOP = "camp_workshop_tent", STORES = "camp_stores", CAGES = "camp_cages", BUNK_TENT_1 = "camp_bunk_tent_1",
		BUNK_TENT_2 = "camp_bunk_tent_2", LUMBER = "camp_lumber_tent", STORE_TENT = "camp_store_tent", ARCHERY = "camp_archery_range",
		WALL_BACK = "camp_wall_back", WALL_LEFT = "camp_wall_left", WALL_RIGHT = "camp_wall_right", WALL_FRONT_LEFT = "camp_wall_front_left",
		WALL_FRONT_RIGHT = "camp_wall_front_right";

	/** Which way a piece's front looks, in the camp's frame: at the gate, or across the camp to its right or left. */
	enum Face {
		GATE, RIGHT, LEFT
	}

	/**
	 * One piece of the layout: its building entry, what it is ({@code null}: a stretch of wall, drawn here, {@code length}
	 * long; its file is in {@link #SOURCES}), its middle in the camp's frame (x to the right of the gate's way in, z away from the gate), the way its front
	 * looks, and the band it waits for (0: pitched with the camp).
	 */
	record Slot(String entry, @Nullable String kind, int x, int z, Face face, int band, int length) {
		boolean founding() {
			return this.band == 0;
		}

		boolean wall() {
			return this.kind == null;
		}
	}

	/** A piece read from its file and made north-facing: its blocks, and the places in it kept for captives. */
	private record Raw(Blueprint bp, List<BlockPos> captives) {
	}

	/** Where a piece's file is and which side its front was saved on. */
	private record Source(String path, Direction front) {
	}

	private static final Map<String, Source> SOURCES = Map.ofEntries(
		Map.entry(FIRE_SITE, new Source("camp/deserters/campfire_site", Direction.NORTH)),
		Map.entry(GREAT_TENT, new Source("camp/deserters/big_magician_tent", Direction.EAST)),
		Map.entry(SLEEPING_TENT, new Source("camp/deserters/sleeping_tent", Direction.EAST)),
		Map.entry(WORKSHOP, new Source("camp/deserters/workshop_tent", Direction.NORTH)),
		Map.entry(STORES, new Source("camp/deserters/storage", Direction.EAST)),
		Map.entry(CAGES, new Source("camp/itap/cages", Direction.SOUTH)),
		Map.entry(BUNK_TENT_1, new Source("camp/deserters/big_sleeping_tent", Direction.EAST)),
		Map.entry(BUNK_TENT_2, new Source("camp/deserters/big_sleeping_tent", Direction.EAST)),
		Map.entry(LUMBER, new Source("camp/deserters/big_lumber_storage", Direction.WEST)),
		Map.entry(STORE_TENT, new Source("camp/deserters/big_storage_tent", Direction.WEST)),
		Map.entry(ARCHERY, new Source("camp/deserters/archery_range", Direction.WEST)));

	/**
	 * The layout, founding pieces first, then the big layout's in the order its builders add them, with the band each waits
	 * for (Andy's pick c3: more sleeping tents, then the walls and the archery range). Laid out a block apart at least, so
	 * that none overlaps, the gate's way (5 wide) runs clear from the gate to the fire, and all of it stands inside the walls.
	 */
	static final List<Slot> SLOTS = List.of(
		new Slot(FIRE_SITE, "fire", 0, 0, Face.GATE, 0, 0),
		new Slot(GREAT_TENT, "tent", 0, 15, Face.GATE, 0, 0),
		new Slot(SLEEPING_TENT, "tent", -14, 4, Face.RIGHT, 0, 0),
		new Slot(WORKSHOP, "tent", 14, 3, Face.LEFT, 0, 0),
		new Slot(STORES, "tent", 15, -10, Face.LEFT, 0, 0),
		new Slot(CAGES, "pen", -12, -15, Face.RIGHT, 0, 0),
		new Slot(BUNK_TENT_1, "tent", -14, 15, Face.GATE, 6, 0),
		new Slot(BUNK_TENT_2, "tent", 14, 15, Face.GATE, 9, 0),
		new Slot(LUMBER, "tent", 15, -18, Face.LEFT, 8, 0),
		new Slot(STORE_TENT, "tent", 16, -4, Face.LEFT, 8, 0),
		new Slot(WALL_BACK, null, 0, WALL, Face.GATE, 10, 2 * WALL + 1),
		new Slot(WALL_LEFT, null, -WALL, 0, Face.RIGHT, 10, 2 * WALL - 1),
		new Slot(WALL_RIGHT, null, WALL, 0, Face.LEFT, 10, 2 * WALL - 1),
		new Slot(WALL_FRONT_LEFT, null, -(WALL + GATE_GAP + 1) / 2, -WALL, Face.GATE, 10, WALL - GATE_GAP),
		new Slot(WALL_FRONT_RIGHT, null, (WALL + GATE_GAP + 1) / 2, -WALL, Face.GATE, 10, WALL - GATE_GAP),
		new Slot(ARCHERY, "range", -12, -6, Face.RIGHT, 11, 0));

	/** Pieces read from their files, by entry (cleared when the server stops: a data pack may change them). */
	private static final Map<String, Optional<Raw>> RAW = new HashMap<>();
	/** Which camps are laid out this way, as last looked up (cleared when the server stops). */
	private static final Map<Integer, Boolean> LAID = new HashMap<>();

	/** Blocks of the ground the files were saved on, left out (the camp stands on its own). */
	private static final Set<String> GROUND = Set.of("grass_block", "dirt", "coarse_dirt", "dirt_path", "gravel", "rooted_dirt", "podzol", "short_grass",
		"tall_grass", "fern", "large_fern", "dandelion", "poppy", "mud", "sand");

	private CampLayouts() {
	}

	static void register() {
		for (Slot s : SLOTS) {
			// (never planned: minimum population out of reach. The layout's own tick stakes them; founding places its own)
			Blueprint.register(FactionType.BARBARIAN, new Blueprint.Entry(s.entry(), (level, f) -> make(level, f, s), 1, Integer.MAX_VALUE));
		}
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % GROW_EVERY == 17) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RAW.clear();
			LAID.clear();
		});
	}

	// ---- which camps ----------------------------------------------------------------------------------------------------

	/** Whether camp {@code id} is laid out this way (it has a great tent of the layout's among its buildings). */
	static boolean is(MinecraftServer server, int id) {
		return LAID.computeIfAbsent(id, k -> Works.of(server, k).count(GREAT_TENT) > 0);
	}

	/** (Pick m4) our own hide tents and palisade aren't for a camp laid out this way: its tents and walls are the layout's. */
	static boolean skips(MinecraftServer server, Faction f, String entry) {
		return ("camp_tent".equals(entry) || "camp_palisade".equals(entry)) && is(server, f.id());
	}

	/** How far from its fire a camp reaches, walls and all (blocks): a circle round it. */
	static int ring(MinecraftServer server, int id) {
		return is(server, id) ? RING : CampBuildings.PALISADE_RADIUS;
	}

	/** How far from its fire its edge inside the walls is (blocks), for those with no room in the tents. */
	static int inner(MinecraftServer server, int id) {
		return is(server, id) ? HALF - 2 : CampBuildings.PALISADE_RADIUS - 3;
	}

	/** Whether the land a camp laid out this way would cover round {@code at} is made and loaded (its ground can be levelled). */
	static boolean landReady(ServerLevel level, BlockPos at) {
		return Loaded.made(level, at.getX() - CLEAR - 1, at.getZ() - CLEAR - 1, at.getX() + CLEAR + 1, at.getZ() + CLEAR + 1);
	}

	// ---- the pieces -------------------------------------------------------------------------------------------------------

	/** {@code s}'s building for camp {@code f}: its file made the camp's (or its wall drawn); a hide tent if the file is missing. */
	static Blueprint make(ServerLevel level, Faction f, Slot s) {
		if (s.wall()) {
			return wall(level, f, s);
		}
		Raw raw = raw(level.getServer(), s.entry());
		if (raw == null) {
			return CampBuildings.tent(level, f);
		}
		Palette p = CampBuildings.palette(level, f);
		List<Blueprint.Placement> out = new ArrayList<>();
		for (Blueprint.Placement pl : raw.bp().blocks()) {
			// (no lanterns in the pen, nor on the archery range beside it, to light a captive working at his shackle: StoryHard)
			BlockState state = ours(pl.state(), f, p, s.entry().equals(CAGES) || s.entry().equals(ARCHERY));
			if (!state.isAir()) {
				out.add(new Blueprint.Placement(pl.offset(), state));
			}
		}
		return raw.bp().withBlocks(List.copyOf(out));
	}

	/** {@code entry}'s piece as read from its file, made north-facing (null if it can't be read). */
	private static @Nullable Raw raw(MinecraftServer server, String entry) {
		return RAW.computeIfAbsent(entry, k -> Optional.ofNullable(read(server, k))).orElse(null);
	}

	private static @Nullable Raw read(MinecraftServer server, String entry) {
		Source src = SOURCES.get(entry);
		if (src == null) {
			return null;
		}
		Identifier id = Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, src.path());
		Optional<StructureTemplate> template;
		try {
			template = server.getStructureTemplateManager().get(id);
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Camp piece {} can't be read: {}", id, e.toString());
			return null;
		}
		if (template.isEmpty()) {
			JaymosKingdoms.LOGGER.warn("Camp piece {} is missing", id);
			return null;
		}
		try {
			return normalise(entry, template.get().save(new CompoundTag()), src.front());
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Camp piece {} can't be used: {}", id, e.toString());
			return null;
		}
	}

	/**
	 * A saved piece made a north-facing blueprint: its ground layer (the lowest, which the files were saved on) left out,
	 * jigsaws, air and voids dropped (a jigsaw for a prisoner kept as a captive's place), turned so the side its front was
	 * saved on is north (row z = 0), and trimmed to what's there. The great tent's shelves become the chief's chest (the
	 * first on the floor), a barrel, and skulls (the upper ones).
	 */
	private static @Nullable Raw normalise(String entry, CompoundTag tag, Direction front) {
		ListTag palette = tag.getList("palette").orElseGet(() -> tag.getListOrEmpty("palettes").getListOrEmpty(0));
		List<BlockState> states = new ArrayList<>();
		for (int i = 0; i < palette.size(); i++) {
			states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, palette.getCompoundOrEmpty(i)));
		}
		Rotation turn = switch (front) {
			case EAST -> Rotation.COUNTERCLOCKWISE_90;
			case SOUTH -> Rotation.CLOCKWISE_180;
			case WEST -> Rotation.CLOCKWISE_90;
			default -> Rotation.NONE;
		};
		List<Blueprint.Placement> raw = new ArrayList<>();
		List<BlockPos> captives = new ArrayList<>();
		ListTag blocks = tag.getListOrEmpty("blocks");
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompoundOrEmpty(i);
			int s = b.getIntOr("state", -1);
			if (s < 0 || s >= states.size()) {
				continue;
			}
			BlockState state = states.get(s);
			ListTag pos = b.getListOrEmpty("pos");
			int x = pos.getIntOr(0, 0), y = pos.getIntOr(1, 0), z = pos.getIntOr(2, 0);
			if (state.is(Blocks.JIGSAW)) {
				if (b.getCompoundOrEmpty("nbt").getStringOr("pool", "").contains("prisoner")) {
					captives.add(spin(x, y - 1, z, turn));
				}
				continue;
			}
			if (state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.STRUCTURE_BLOCK)) {
				continue;
			}
			if (y == 0 && GROUND.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath())) {
				continue;
			}
			if (y == 0) {
				// (nothing else stands in the ground layer of the pieces used: a stray block there is left out with it)
				continue;
			}
			raw.add(new Blueprint.Placement(spin(x, y - 1, z, turn), state.rotate(turn)));
		}
		if (raw.isEmpty()) {
			return null;
		}
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE,
			maxZ = Integer.MIN_VALUE;
		for (Blueprint.Placement pl : raw) {
			BlockPos o = pl.offset();
			minX = Math.min(minX, o.getX());
			minY = Math.min(minY, o.getY());
			minZ = Math.min(minZ, o.getZ());
			maxX = Math.max(maxX, o.getX());
			maxY = Math.max(maxY, o.getY());
			maxZ = Math.max(maxZ, o.getZ());
		}
		BlockPos shift = new BlockPos(-minX, -minY, -minZ);
		List<Blueprint.Placement> placed = new ArrayList<>();
		for (Blueprint.Placement pl : raw) {
			placed.add(new Blueprint.Placement(pl.offset().offset(shift), pl.state()));
		}
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos c : captives) {
			spots.add(c.offset(shift));
		}
		if (GREAT_TENT.equals(entry)) {
			placed = greatTent(placed);
		}
		placed.sort(Comparator.<Blueprint.Placement>comparingInt(pl -> pl.offset().getY()).thenComparingInt(pl -> pl.offset().getZ())
			.thenComparingInt(pl -> pl.offset().getX()));
		return new Raw(new Blueprint(entry, maxX - minX + 1, maxZ - minZ + 1, maxY - minY + 1, List.copyOf(placed)), List.copyOf(spots));
	}

	/** {@code (x, y, z)} turned by {@code turn} about the origin (before trimming). */
	private static BlockPos spin(int x, int y, int z, Rotation turn) {
		return switch (turn) {
			case COUNTERCLOCKWISE_90 -> new BlockPos(z, y, -x);
			case CLOCKWISE_90 -> new BlockPos(-z, y, x);
			case CLOCKWISE_180 -> new BlockPos(-x, y, -z);
			default -> new BlockPos(x, y, z);
		};
	}

	/** (Pick m1) The magician's tent made the chief's: the first shelf on its floor his chest, the rest on the floor barrels, the upper ones skulls. */
	private static List<Blueprint.Placement> greatTent(List<Blueprint.Placement> in) {
		List<Blueprint.Placement> shelves = new ArrayList<>();
		for (Blueprint.Placement pl : in) {
			if (pl.state().is(Blocks.CHISELED_BOOKSHELF)) {
				shelves.add(pl);
			}
		}
		shelves.sort(Comparator.<Blueprint.Placement>comparingInt(pl -> pl.offset().getY()).thenComparingInt(pl -> pl.offset().getZ())
			.thenComparingInt(pl -> pl.offset().getX()));
		Map<BlockPos, BlockState> swap = new HashMap<>();
		boolean chest = false;
		for (Blueprint.Placement pl : shelves) {
			Direction facing = pl.state().getValue(HorizontalDirectionalBlock.FACING);
			if (pl.offset().getY() == 0) {
				swap.put(pl.offset(), chest ? Blocks.BARREL.defaultBlockState()
					: Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
				chest = true;
			} else {
				swap.put(pl.offset(), Blocks.SKELETON_SKULL.defaultBlockState());
			}
		}
		List<Blueprint.Placement> out = new ArrayList<>();
		for (Blueprint.Placement pl : in) {
			BlockState s = swap.get(pl.offset());
			out.add(s == null ? pl : new Blueprint.Placement(pl.offset(), s));
		}
		return out;
	}

	/**
	 * (Pick m1) A block of a piece made camp {@code f}'s: hides brown and black (the files' white and grey), the chief's blue his
	 * camp's colour; the oak the land's own wood; the cages' deepslate cobblestone, their iron doors the land's wooden ones;
	 * shelves barrels; levers and flower pots left out (air), and in the {@code pen} its lanterns.
	 */
	static BlockState ours(BlockState state, Faction f, Palette p, boolean pen) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		if (id.equals("lever") || id.equals("flower_pot") || id.startsWith("potted_") || pen && id.equals("lantern")) {
			return Blocks.AIR.defaultBlockState();
		}
		if (id.equals("chiseled_bookshelf")) {
			return Blocks.BARREL.defaultBlockState();
		}
		for (String kind : new String[] {"_wool", "_carpet", "_bed", "_banner", "_wall_banner"}) {
			if (id.endsWith(kind)) {
				String colour = id.substring(0, id.length() - kind.length());
				String to = switch (colour) {
					case "white" -> "brown";
					case "light_gray", "gray" -> "black";
					case "blue" -> f.color().getName();
					default -> colour;
				};
				return to.equals(colour) ? state : like(state, to + kind);
			}
		}
		switch (id) {
			case "deepslate_tiles" -> {
				return Blocks.COBBLESTONE.defaultBlockState();
			}
			case "deepslate_tile_wall" -> {
				return like(state, "cobblestone_wall");
			}
			case "deepslate_tile_stairs" -> {
				return like(state, "cobblestone_stairs");
			}
			case "deepslate_tile_slab" -> {
				return like(state, "cobblestone_slab");
			}
			default -> {
			}
		}
		String wood = wood(p);
		if (id.equals("iron_door")) {
			return like(state, wood + "_door");
		}
		if (!wood.equals("oak")) {
			if (id.startsWith("oak_")) {
				return like(state, wood + id.substring(3).replace("_log", log(wood)).replace("_wood", wood(wood)));
			}
			if (id.startsWith("stripped_oak_")) {
				return like(state, "stripped_" + wood + id.substring("stripped_oak".length()).replace("_log", log(wood)).replace("_wood", wood(wood)));
			}
		}
		return state;
	}

	/** The land's wood ({@code spruce}, {@code dark_oak}...), from its palette's logs: oak if it can't be told. */
	static String wood(Palette p) {
		String log = BuiltInRegistries.BLOCK.getKey(p.log().getBlock()).getPath();
		for (String end : new String[] {"_log", "_stem"}) {
			if (log.endsWith(end) && !log.startsWith("stripped_")) {
				return log.substring(0, log.length() - end.length());
			}
		}
		return "oak";
	}

	/** A wood's log's ending ({@code _stem} for the Nether's). */
	private static String log(String wood) {
		return wood.equals("crimson") || wood.equals("warped") ? "_stem" : "_log";
	}

	private static String wood(String wood) {
		return wood.equals("crimson") || wood.equals("warped") ? "_hyphae" : "_wood";
	}

	/** The block named {@code id} (vanilla), with as much of {@code state}'s state as it shares; {@code state} itself if there's none. */
	static BlockState like(BlockState state, String id) {
		Block block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
		if (block == Blocks.AIR) {
			return state;
		}
		BlockState out = block.defaultBlockState();
		for (Property<?> prop : state.getProperties()) {
			Property<?> to = block.getStateDefinition().getProperty(prop.getName());
			if (to != null) {
				out = set(out, to, name(prop, state));
			}
		}
		return out;
	}

	private static <T extends Comparable<T>> String name(Property<T> prop, BlockState state) {
		return prop.getName(state.getValue(prop));
	}

	private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> prop, String value) {
		return prop.getValue(value).map(v -> state.setValue(prop, v)).orElse(state);
	}

	/**
	 * (Pick c3) A stretch of wall, {@code s.length()} long, drawn along x facing north: Deserters' wall, a log post three high
	 * under a fence every fourth block, a stripped log two high between, the land's wood. A front stretch has a tall gate post
	 * topped with a skull at each end.
	 */
	static Blueprint wall(ServerLevel level, Faction f, Slot s) {
		CampBuildings.Draft t = new CampBuildings.Draft();
		Palette p = CampBuildings.palette(level, f);
		BlockState log = p.log(), stripped = like(log, "stripped_" + BuiltInRegistries.BLOCK.getKey(log.getBlock()).getPath()), fence = p.fence();
		boolean front = s.entry().equals(WALL_FRONT_LEFT) || s.entry().equals(WALL_FRONT_RIGHT);
		for (int x = 0; x < s.length(); x++) {
			boolean gatePost = front && (x == 0 || x == s.length() - 1);
			if (gatePost) {
				for (int y = 0; y < GATE_POST; y++) {
					t.set(x, y, 0, log);
				}
				t.set(x, GATE_POST, 0, Blocks.SKELETON_SKULL.defaultBlockState());
			} else if (x % 4 == 0) {
				for (int y = 0; y < WALL_POST; y++) {
					t.set(x, y, 0, log);
				}
				t.set(x, WALL_POST, 0, fence);
			} else if (x % 4 == 2) {
				for (int y = 0; y < WALL_LOW; y++) {
					t.set(x, y, 0, log);
				}
				t.set(x, WALL_LOW, 0, fence);
			} else {
				for (int y = 0; y < WALL_LOW; y++) {
					t.set(x, y, 0, stripped);
				}
			}
		}
		return t.done(s.entry());
	}

	// ---- where a piece goes -----------------------------------------------------------------------------------------------

	/** Which way {@code s}'s front looks in the world, for a camp whose gate faces {@code gate}. */
	static Direction facing(Slot s, Direction gate) {
		return switch (s.face()) {
			case GATE -> gate;
			case RIGHT -> gate.getClockWise();
			case LEFT -> gate.getCounterClockWise();
		};
	}

	/** {@code s}'s corner (lowest x and z, at the floor) for {@code bp}, turned by {@code rotation}, round fire {@code fire}. */
	static BlockPos corner(Slot s, Blueprint bp, Rotation rotation, BlockPos fire, Direction gate) {
		BlockPos middle = new CampBuildings.Placer(fire, gate, 0).at(s.x(), 0, s.z());
		int[] size = Planner.turned(bp, rotation);
		return middle.offset(-size[0] / 2, 0, -size[1] / 2);
	}

	/** Where {@code offset} of {@code bp} lands, placed from {@code corner} turned by {@code rotation}. */
	static BlockPos world(Blueprint bp, BlockPos offset, BlockPos corner, Rotation rotation) {
		return corner.offset(Planner.turn(bp, offset, rotation));
	}

	/** Places {@code bp} at once from {@code corner} turned by {@code rotation} (its footprint's air cleared first). Returns its containers. */
	static List<BlockPos> place(ServerLevel level, Blueprint bp, BlockPos corner, Rotation rotation) {
		int[] size = Planner.turned(bp, rotation);
		for (int x = 0; x < size[0]; x++) {
			for (int z = 0; z < size[1]; z++) {
				for (int y = 0; y < bp.height() + 1; y++) {
					BlockPos at = corner.offset(x, y, z);
					if (!level.getBlockState(at).isAir()) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), CampBuildings.QUIET);
					}
				}
			}
		}
		List<BlockPos> containers = new ArrayList<>();
		for (Blueprint.Placement pl : bp.blocks()) {
			BlockPos at = world(bp, pl.offset(), corner, rotation);
			BlockState state = pl.state().rotate(rotation);
			level.setBlock(at, state, Block.UPDATE_CLIENTS);
			if (state.is(Blocks.CHEST) || state.is(Blocks.BARREL)) {
				containers.add(at.immutable());
			}
		}
		return containers;
	}

	/** The box {@code bp} takes from {@code corner} turned by {@code rotation}, as a camp's building. */
	private static Works.Built built(String entry, Blueprint bp, BlockPos corner, Rotation rotation, long now) {
		int[] size = Planner.turned(bp, rotation);
		return new Works.Built(entry, corner, corner.offset(size[0] - 1, bp.height() - 1, size[1] - 1), Optional.of(rotation), 0L, 0L, now);
	}

	// ---- founding -------------------------------------------------------------------------------------------------------

	/**
	 * (Pick c3) Pitches camp {@code f} round {@code fire} on the medium layout, its gate facing {@code gate}: the ground levelled
	 * {@link #CLEAR} round, the founding pieces placed and kept as its buildings, the chief's chest stocked. Null if a piece's
	 * file can't be read (the caller pitches our own camp instead).
	 */
	static CampBuildings.@Nullable Layout found(ServerLevel level, Faction f, BlockPos fire, Direction gate) {
		MinecraftServer server = level.getServer();
		for (Slot s : SLOTS) {
			if (s.founding() && raw(server, s.entry()) == null) {
				return null;
			}
		}
		CampBuildings.level(level, fire, CLEAR, CampBuildings.CLEAR_HEIGHT);
		long now = level.getGameTime();
		List<Works.Built> built = new ArrayList<>();
		List<BlockPos> storage = new ArrayList<>();
		BlockPos depot = fire, chiefSpot = fire, chiefChest = null;
		for (Slot s : SLOTS) {
			if (!s.founding()) {
				continue;
			}
			Blueprint bp = make(level, f, s);
			Rotation rotation = Planner.facing(facing(s, gate));
			BlockPos corner = corner(s, bp, rotation, fire, gate);
			if (s.entry().equals(FIRE_SITE)) {
				// (its own fire set on the camp's: the seat)
				BlockPos flame = campfire(bp);
				if (flame != null) {
					corner = corner.offset(fire.subtract(world(bp, flame, corner, rotation)));
				}
			}
			corner = corner.atY(fire.getY());
			List<BlockPos> containers = place(level, bp, corner, rotation);
			built.add(built(s.entry(), bp, corner, rotation, now));
			if (s.entry().equals(STORES)) {
				storage.addAll(containers);
				depot = world(bp, new BlockPos(bp.width() / 2, 0, 0), corner, rotation).relative(facing(s, gate));
			} else if (s.entry().equals(GREAT_TENT)) {
				for (BlockPos c : containers) {
					if (level.getBlockState(c).is(Blocks.CHEST)) {
						chiefChest = c;
					}
				}
				chiefSpot = world(bp, new BlockPos(bp.width() / 2, 0, bp.depth() / 2), corner, rotation);
			}
		}
		// the camp's own fire stands on the seat, whatever the fire site's file held there
		if (!level.getBlockState(fire).is(Blocks.CAMPFIRE)) {
			level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		Works.update(server, f.id(), s -> {
			List<Works.Built> all = new ArrayList<>(s.built());
			all.addAll(built);
			return s.withBuilt(all);
		});
		LAID.put(f.id(), true);
		if (chiefChest != null) {
			CampBuildings.stockChiefChest(level, chiefChest, level.getRandom());
		}
		return new CampBuildings.Layout(fire, storage, depot, Construction.standable(level, chiefSpot, 3), chiefChest == null ? chiefSpot : chiefChest);
	}

	/** Where {@code bp}'s campfire is (offset), or null. */
	private static @Nullable BlockPos campfire(Blueprint bp) {
		for (Blueprint.Placement pl : bp.blocks()) {
			if (pl.state().is(Blocks.CAMPFIRE)) {
				return pl.offset();
			}
		}
		return null;
	}

	// ---- growing --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		for (var e : Camps.all(server).entrySet()) {
			int id;
			try {
				id = Integer.parseInt(e.getKey());
			} catch (NumberFormatException x) {
				continue;
			}
			Faction f = Factions.get(server, id);
			if (f == null || f.fallen() || !is(server, id) || !level.isPositionEntityTicking(e.getValue().center())) {
				continue;
			}
			grow(level, f, e.getValue());
		}
	}

	/**
	 * (Pick c3) Camp {@code f}'s builders start the next piece of the big layout its band has grown for, once they've nothing
	 * under way: in the layout's order, each in its place.
	 */
	static void grow(ServerLevel level, Faction f, Camps.CampData data) {
		Works.Site works = Works.of(level.getServer(), f.id());
		if (!works.projects().isEmpty()) {
			return;
		}
		int band = f.holdings().count(Folk.BARBARIAN);
		for (Slot s : SLOTS) {
			if (s.founding() || band < s.band() || works.count(s.entry()) > 0) {
				continue;
			}
			Blueprint bp = make(level, f, s);
			Rotation rotation = Planner.facing(facing(s, data.gate()));
			BlockPos corner = corner(s, bp, rotation, data.center(), data.gate()).atY(data.center().getY());
			int[] size = Planner.turned(bp, rotation);
			if (!Loaded.made(level, corner, corner.offset(size[0], 0, size[1]))) {
				return;
			}
			Planner.startAt(level, f, s.entry(), corner, rotation);
			return;
		}
	}

	/**
	 * The ground kept for every camp laid out this way: each piece it hasn't built yet, its walls' line and the gate's way in,
	 * as {minX, minZ, maxX, maxZ} boxes (the planner builds nothing else there: {@link Planner#taken}).
	 */
	static List<int[]> reserved(ServerLevel level) {
		MinecraftServer server = level.getServer();
		List<int[]> out = new ArrayList<>();
		for (var e : Camps.all(server).entrySet()) {
			int id;
			try {
				id = Integer.parseInt(e.getKey());
			} catch (NumberFormatException x) {
				continue;
			}
			if (!is(server, id)) {
				continue;
			}
			Faction f = Factions.get(server, id);
			if (f == null || f.fallen()) {
				continue;
			}
			BlockPos fire = e.getValue().center();
			Direction gate = e.getValue().gate();
			Works.Site works = Works.of(server, id);
			for (Slot s : SLOTS) {
				if (works.count(s.entry()) > 0) {
					continue;
				}
				int[] drawn = drawn(server, s);
				if (drawn == null) {
					continue;
				}
				Rotation rotation = Planner.facing(facing(s, gate));
				int[] size = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90 ? new int[] {drawn[1], drawn[0]} : drawn;
				BlockPos middle = new CampBuildings.Placer(fire, gate, 0).at(s.x(), 0, s.z());
				BlockPos c = middle.offset(-size[0] / 2, 0, -size[1] / 2);
				out.add(new int[] {c.getX(), c.getZ(), c.getX() + size[0] - 1, c.getZ() + size[1] - 1});
			}
			// the way in, from the gate to the fire
			CampBuildings.Placer frame = new CampBuildings.Placer(fire, gate, 0);
			BlockPos a = frame.at(-GATE_GAP, 0, -WALL), b = frame.at(GATE_GAP, 0, -3);
			out.add(new int[] {Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ())});
		}
		return out;
	}

	/** {@code s}'s size as drawn facing north, {width, depth} (null if its file can't be read). */
	private static int @Nullable [] drawn(MinecraftServer server, Slot s) {
		if (s.wall()) {
			return new int[] {s.length(), 1};
		}
		Raw raw = raw(server, s.entry());
		return raw == null ? null : new int[] {raw.bp().width(), raw.bp().depth()};
	}

	// ---- captives -------------------------------------------------------------------------------------------------------

	/**
	 * (Pick m3) A place in camp {@code id}'s cage pen for a captive: in one of its cells, a step or so off its middle, at its
	 * floor. Null if the camp has no pen of the layout's.
	 */
	static @Nullable BlockPos captiveSpot(ServerLevel level, int id, RandomSource random) {
		MinecraftServer server = level.getServer();
		if (!is(server, id)) {
			return null;
		}
		Raw raw = raw(server, CAGES);
		if (raw == null || raw.captives().isEmpty()) {
			return null;
		}
		for (Works.Built b : Works.of(server, id).built()) {
			if (!b.entry().equals(CAGES) || b.ruined() != 0L) {
				continue;
			}
			Rotation rotation = b.rotation().orElse(Rotation.NONE);
			BlockPos cell = world(raw.bp(), raw.captives().get(random.nextInt(raw.captives().size())), b.min(), rotation);
			return cell.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
		}
		return null;
	}
}
