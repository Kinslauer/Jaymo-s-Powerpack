package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.Shrine;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The house planner (Andy's picks d2 to d4 and d7, 2026-12-10): a house drawn room by room from what the player asks
 * for: a style, a size (small to massive), one to five floors, rooms from a list, and a garden. The idea is RPG Prefab
 * Houses' room-by-room generator; the code, the styles and their names are ours.
 * <p>How it's drawn: the footprint comes from the size and the style's form (a box, a longhouse, a tower, a house on stilts,
 * a courtyard house). Each floor is {@link #STOREY} blocks. A house eleven or more wide has a hall down its middle with rooms
 * either side, partition walls between them and a doorway onto the hall; a narrower one is a chain of rooms one behind the
 * other, a doorway through each partition. A ladder climbs through every floor (at the back of the hall, or in the front
 * room's corner). The rooms asked for are laid out ground floor first (kitchen, forge, stable, crypt, the hall) then
 * upstairs (library, alchemy, chapel, bedrooms), every room left over a bedroom or a store, and each is fitted with our
 * working blocks: a kitchen with a stove and pantry cabinets, a forge with an anvil, smithing table and blast furnace, an
 * alchemy room with a brewer's alembic, brewing stand and water cauldron, a library of shelves and a lectern, a chapel corner
 * with a shrine (given to the owner's patron when they're sworn), a crypt of gravestones, a stable with hay and a trough
 * and a gate out, a store of barrels and chests. Then the roof in the style's shape, windows, and the garden in front.
 * <p>Last, every room is checked to be reachable: walked from outside the front door through doors and doorways and up the
 * ladder. A room that can't be reached has the furniture by its doorway taken away, then a doorway cut, until it can.
 * <p>A planned house is a building entry of its own ({@link #PREFIX} and its spec), so a commission's project draws it again
 * the same each time ({@link Planner#entry}). Where the styles are sold is {@link #styles}.
 */
public final class HousePlanner {
	public static final String PREFIX = "planned.";
	/** Blocks a floor: the floor layer and three of room. */
	static final int STOREY = 4;
	/** A house this wide or wider has a hall down its middle. */
	static final int HALL_WIDTH = 11;
	/** The deepest a garden goes in front of the house. */
	static final int GARDEN = 5;
	/** The most floors. */
	public static final int MOST_FLOORS = 5;
	/** How far round a town's seat its court wizard is looked for (a star tower is only sold where there is one). */
	static final double WIZARD_NEAR = 96.0;

	/** The shapes a house takes. */
	public enum Form {
		BOX, LONG, TOWER, STILTS, COURT
	}

	/** The roofs. */
	public enum Roof {
		GABLE, HIP, FLAT, TURF, SPIRE
	}

	/** Who a style is sold to: the lands it suits, or a town with something of its own. */
	public enum Home {
		ANY, REALM, COAST, HILL, WIZARD
	}

	/**
	 * The twenty styles (our own names): form, roof, the lands where its people build it (a {@link Home} besides), its
	 * walls, corners, floors, roof stairs, slab and block, windows, and the wood of its doors and furniture. Blocks are named
	 * so another mod's can stand in; a missing one falls back to oak or stone.
	 */
	public enum Style {
		GENTRY_HALL(Form.BOX, Roof.HIP, Home.REALM, Set.of(), "stone_bricks", "chiseled_stone_bricks", "dark_oak_planks", "deepslate_tile_stairs",
			"deepslate_tile_slab", "deepslate_tiles", "glass_pane", "dark_oak"),
		WARDENS_LODGE(Form.BOX, Roof.GABLE, Home.ANY, Set.of(Climate.TAIGA, Climate.PLAINS, Climate.SNOWY), "stripped_spruce_log", "spruce_log",
			"spruce_planks", "spruce_stairs", "spruce_slab", "spruce_planks", "glass_pane", "spruce"),
		CRAG_HOLD(Form.TOWER, Roof.FLAT, Home.HILL, Set.of(Climate.SNOWY, Climate.TAIGA), "cobblestone", "stone_bricks", "spruce_planks",
			"cobblestone_stairs", "cobblestone_slab", "cobblestone", "glass_pane", "spruce"),
		SETTLERS_STEADING(Form.BOX, Roof.GABLE, Home.ANY, Set.of(Climate.values()), "oak_planks", "oak_log", "oak_planks", "oak_stairs", "oak_slab",
			"oak_planks", "glass_pane", "oak"),
		STILLROOM_HOUSE(Form.BOX, Roof.GABLE, Home.ANY, Set.of(Climate.values()), "bricks", "dark_oak_log", "dark_oak_planks", "dark_oak_stairs",
			"dark_oak_slab", "dark_oak_planks", "purple_stained_glass_pane", "dark_oak"),
		FACTORS_HOUSE(Form.BOX, Roof.GABLE, Home.COAST, Set.of(), "birch_planks", "stripped_birch_log", "birch_planks", "dark_prismarine_stairs",
			"dark_prismarine_slab", "dark_prismarine", "glass_pane", "birch"),
		PALM_COURT(Form.COURT, Roof.FLAT, Home.ANY, Set.of(Climate.DESERT, Climate.BADLANDS, Climate.SAVANNA), "smooth_sandstone", "cut_sandstone",
			"sandstone", "sandstone_stairs", "smooth_sandstone_slab", "smooth_sandstone", "glass_pane", "jungle"),
		FEN_HOUSE(Form.STILTS, Roof.GABLE, Home.ANY, Set.of(Climate.SWAMP), "mangrove_planks", "mangrove_log", "mangrove_planks", "mangrove_stairs",
			"mangrove_slab", "mangrove_planks", "glass_pane", "mangrove"),
		HEARTH_LONGHOUSE(Form.LONG, Roof.GABLE, Home.ANY, Set.of(Climate.SNOWY, Climate.TAIGA), "spruce_log", "stripped_spruce_log", "spruce_planks",
			"dark_oak_stairs", "dark_oak_slab", "dark_oak_planks", "glass_pane", "spruce"),
		STAR_TOWER(Form.TOWER, Roof.SPIRE, Home.WIZARD, Set.of(), "stone_bricks", "polished_blackstone_bricks", "dark_oak_planks", "purpur_stairs",
			"purpur_slab", "purpur_block", "light_blue_stained_glass_pane", "dark_oak"),
		THATCH_NOOK(Form.BOX, Roof.GABLE, Home.ANY, Set.of(Climate.PLAINS, Climate.CHERRY), "white_terracotta", "stripped_oak_log", "oak_planks",
			"", "", "", "glass_pane", "oak"),
		BURGHERS_HOUSE(Form.BOX, Roof.GABLE, Home.REALM, Set.of(), "white_terracotta", "dark_oak_log", "spruce_planks", "brick_stairs", "brick_slab",
			"bricks", "glass_pane", "dark_oak"),
		BOWER_HUT(Form.BOX, Roof.HIP, Home.ANY, Set.of(Climate.JUNGLE, Climate.CHERRY), "mushroom_stem", "mushroom_stem", "birch_planks",
			"red_mushroom_block", "red_mushroom_block", "red_mushroom_block", "glass_pane", "birch"),
		HILL_HOLLOW(Form.BOX, Roof.TURF, Home.HILL, Set.of(), "mud_bricks", "oak_log", "oak_planks", "grass_block", "moss_carpet", "grass_block",
			"glass_pane", "oak"),
		GRIMSTONE_HOUSE(Form.BOX, Roof.SPIRE, Home.ANY, Set.of(Climate.TAIGA, Climate.SWAMP), "deepslate_bricks", "polished_deepslate",
			"dark_oak_planks", "deepslate_tile_stairs", "deepslate_tile_slab", "deepslate_tiles", "gray_stained_glass_pane", "dark_oak"),
		DEEPSTONE_HALL(Form.BOX, Roof.FLAT, Home.HILL, Set.of(Climate.BADLANDS, Climate.SNOWY), "deepslate_bricks", "chiseled_deepslate",
			"polished_deepslate", "deepslate_brick_stairs", "deepslate_brick_slab", "deepslate_bricks", "orange_stained_glass_pane", "spruce"),
		BLOSSOM_HOUSE(Form.BOX, Roof.HIP, Home.ANY, Set.of(Climate.CHERRY), "cherry_planks", "stripped_cherry_log", "bamboo_planks",
			"deepslate_tile_stairs", "deepslate_tile_slab", "deepslate_tiles", "glass_pane", "cherry"),
		SUN_VILLA(Form.COURT, Roof.HIP, Home.ANY, Set.of(Climate.SAVANNA, Climate.DESERT, Climate.PLAINS), "calcite", "stripped_acacia_log",
			"acacia_planks", "brick_stairs", "brick_slab", "bricks", "glass_pane", "acacia"),
		CANOPY_HOUSE(Form.STILTS, Roof.GABLE, Home.ANY, Set.of(Climate.JUNGLE), "jungle_planks", "jungle_log", "jungle_planks", "jungle_stairs",
			"jungle_slab", "jungle_planks", "glass_pane", "jungle"),
		SNOWLINE_CHALET(Form.BOX, Roof.GABLE, Home.ANY, Set.of(Climate.SNOWY), "spruce_planks", "spruce_log", "spruce_planks", "dark_oak_stairs",
			"dark_oak_slab", "dark_oak_planks", "glass_pane", "spruce");

		final Form form;
		final Roof roof;
		final Home home;
		final Set<Climate> lands;
		private final String wall, corner, floor, stairs, slab, roofBlock, pane, wood;

		Style(Form form, Roof roof, Home home, Set<Climate> lands, String wall, String corner, String floor, String stairs, String slab, String roofBlock,
			String pane, String wood) {
			this.form = form;
			this.roof = roof;
			this.home = home;
			this.lands = lands;
			this.wall = wall;
			this.corner = corner;
			this.floor = floor;
			this.stairs = stairs;
			this.slab = slab;
			this.roofBlock = roofBlock;
			this.pane = pane;
			this.wood = wood;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static @Nullable Style of(String key) {
			for (Style s : values()) {
				if (s.key().equals(key)) {
					return s;
				}
			}
			return null;
		}
	}

	/** The sizes: a box's width and depth; a longhouse's and a tower's own. */
	public enum Size {
		SMALL(7, 7, 7, 13, 5), MEDIUM(9, 11, 9, 17, 7), LARGE(11, 15, 9, 21, 9), GRAND(15, 19, 11, 27, 11), MASSIVE(19, 25, 13, 33, 13);

		final int w, d, longW, longD, tower;

		Size(int w, int d, int longW, int longD, int tower) {
			this.w = w;
			this.d = d;
			this.longW = longW;
			this.longD = longD;
			this.tower = tower;
		}
	}

	/** The rooms; a hall and a bedroom are in every house. Ground-floor rooms first, in the order they're given places. */
	public enum Room {
		HALL(true), KITCHEN(true), FORGE(true), STABLE(true), CRYPT(true), STORE(true), LIBRARY(false), ALCHEMY(false), CHAPEL(false), BEDROOM(false);

		final boolean ground;

		Room(boolean ground) {
			this.ground = ground;
		}

		/** Asked for in every house (not offered as a choice). */
		public boolean always() {
			return this == HALL || this == BEDROOM;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/**
	 * What's asked for. {@code cellar}: one dug under the house once it's up ({@link HouseCellars}); {@code mine}: the
	 * town's miners' deep mine down from it ({@link HouseMines}, so a cellar too). A house on stilts has neither.
	 */
	public record Spec(Style style, Size size, int floors, Set<Room> rooms, boolean garden, boolean cellar, boolean mine) {
		public Spec {
			floors = Math.max(1, Math.min(MOST_FLOORS, floors));
			EnumSet<Room> all = EnumSet.of(Room.HALL, Room.BEDROOM);
			all.addAll(rooms);
			rooms = Set.copyOf(all);
			mine = mine && style.form != Form.STILTS;
			cellar = (cellar || mine) && style.form != Form.STILTS;
		}

		public Spec(Style style, Size size, int floors, Set<Room> rooms, boolean garden) {
			this(style, size, floors, rooms, garden, false, false);
		}

		/** Whether this style can have a cellar (not on stilts). */
		public static boolean cellarFor(Style style) {
			return style.form != Form.STILTS;
		}

		/** As a building entry's id: {@code planned.<style>.<size>.<floors>.<rooms>.<extras>} (extras: 1 garden, 2 cellar, 4 mine). */
		public String id() {
			int bits = 0;
			for (Room r : this.rooms) {
				bits |= 1 << r.ordinal();
			}
			int extras = (this.garden ? 1 : 0) | (this.cellar ? 2 : 0) | (this.mine ? 4 : 0);
			return PREFIX + this.style.key() + "." + this.size.ordinal() + "." + this.floors + "." + Integer.toHexString(bits) + "." + extras;
		}

		public static @Nullable Spec parse(String id) {
			if (!id.startsWith(PREFIX)) {
				return null;
			}
			String[] p = id.substring(PREFIX.length()).split("\\.");
			if (p.length != 5) {
				return null;
			}
			try {
				Style style = Style.of(p[0]);
				int size = Integer.parseInt(p[1]), floors = Integer.parseInt(p[2]), bits = Integer.parseInt(p[3], 16);
				if (style == null || size < 0 || size >= Size.values().length) {
					return null;
				}
				EnumSet<Room> rooms = EnumSet.noneOf(Room.class);
				for (Room r : Room.values()) {
					if ((bits & 1 << r.ordinal()) != 0) {
						rooms.add(r);
					}
				}
				int extras = Integer.parseInt(p[4]);
				return new Spec(style, Size.values()[size], floors, rooms, (extras & 1) != 0, (extras & 2) != 0, (extras & 4) != 0);
			} catch (NumberFormatException e) {
				return null;
			}
		}
	}

	private HousePlanner() {
	}

	static boolean isPlanned(String id) {
		return id.startsWith(PREFIX);
	}

	/** The building entry of planned house {@code id} (never in a growth order: only put up when a player hires it). */
	static Blueprint.@Nullable Entry entry(String id) {
		Spec spec = Spec.parse(id);
		if (spec == null) {
			return null;
		}
		return new Blueprint.Entry(id, (level, faction, variant) -> draw(spec, variant, dedication(variant)), 0, Integer.MAX_VALUE);
	}

	/** A planned house's variant: its colours from {@code seed}, its chapel's shrine given to {@code player}'s patron (the low byte). */
	static long variant(long seed, ServerPlayer player) {
		Patron patron = Patron.byKey(Patrons.state(player).patron());
		int d = patron == null ? 0 : Shrine.Dedication.of(patron).ordinal();
		long v = (seed & ~0xFFL) | d;
		return v == 0L ? 0x100L : v;
	}

	private static Shrine.@Nullable Dedication dedication(long variant) {
		int d = (int)(variant & 0xFFL);
		return d > 0 && d < Shrine.Dedication.values().length ? Shrine.Dedication.values()[d] : null;
	}

	// ---- where they're sold ------------------------------------------------------------------------------------------

	/** The styles {@code f}'s builders put up: each where its people live. */
	static List<Style> styles(ServerLevel level, Faction f) {
		Climate climate = Climate.at(level, f.seat());
		boolean hill = hill(level, f), coast = coast(level, f), wizard = wizard(level, f);
		List<Style> out = new ArrayList<>();
		for (Style s : Style.values()) {
			boolean ok = switch (s.home) {
				case ANY -> s.lands.contains(climate);
				case REALM -> f.type().isRealm();
				case COAST -> coast;
				case HILL -> hill || s.lands.contains(climate);
				case WIZARD -> wizard;
			};
			if (ok) {
				out.add(s);
			}
		}
		return out;
	}

	private static String biome(ServerLevel level, BlockPos pos) {
		Holder<Biome> b = Loaded.biome(level, pos);
		return b.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
	}

	/** Hill country: the seat's land, or the land round it, is hills, meadows, slopes, plateaus or windswept. */
	private static boolean hill(ServerLevel level, Faction f) {
		for (int[] o : new int[][] {{0, 0}, {48, 0}, {-48, 0}, {0, 48}, {0, -48}}) {
			String name = biome(level, f.seat().offset(o[0], 0, o[1]));
			if (name.contains("hill") || name.contains("meadow") || name.contains("slope") || name.contains("plateau") || name.contains("windswept")
				|| name.contains("peak")) {
				return true;
			}
		}
		return false;
	}

	/** A coast town: the sea or a beach within a short walk of the seat. */
	private static boolean coast(ServerLevel level, Faction f) {
		for (int r = 16; r <= 64; r += 16) {
			for (int i = 0; i < 8; i++) {
				double a = i / 8.0 * Math.PI * 2.0;
				String name = biome(level, f.seat().offset((int)Math.round(Math.cos(a) * r), 0, (int)Math.round(Math.sin(a) * r)));
				if (name.contains("ocean") || name.contains("beach") || name.contains("shore")) {
					return true;
				}
			}
		}
		return false;
	}

	/** A town with a court wizard about its seat. */
	private static boolean wizard(ServerLevel level, Faction f) {
		return f.type().isRealm() && !Workers.near(level, new AABB(f.seat()).inflate(WIZARD_NEAR),
			w -> w.isAlive() && w.role() == Sorcery.WIZARD && w.factionId() == f.id()).isEmpty();
	}

	/** A random house in one of {@code styles} (the caller rolls again till it's one the player can pay for). */
	static Spec surprise(List<Style> styles, RandomSource r) {
		Style style = styles.get(r.nextInt(styles.size()));
		Size size = Size.values()[r.nextInt(Size.values().length)];
		int floors = style.form == Form.TOWER ? 2 + r.nextInt(4) : 1 + r.nextInt(style.form == Form.LONG ? 2 : 3);
		EnumSet<Room> rooms = EnumSet.noneOf(Room.class);
		for (Room room : Room.values()) {
			if (r.nextInt(3) == 0) {
				rooms.add(room);
			}
		}
		// (now and then a cellar; never the mine, which is the town's miners' work for days)
		return new Spec(style, size, floors, rooms, r.nextBoolean(), r.nextInt(4) == 0, false);
	}

	/** The digging a planned house's price adds, as blocks of the builders' work: its cellar and the miners' mine. */
	public static int labour(Spec spec) {
		if (!spec.cellar) {
			return 0;
		}
		int[] fp = footprint(spec);
		return fp[0] * fp[1] * HouseCellars.DEEP + (spec.mine ? HouseMines.LABOUR : 0);
	}

	/** {@link #labour} for the house {@code id} names, or 0 when it's no planned house. */
	static int labour(String id) {
		Spec spec = isPlanned(id) ? Spec.parse(id) : null;
		return spec == null ? 0 : labour(spec);
	}

	// ---- drawing ---------------------------------------------------------------------------------------------------

	/** A rectangle of floor (inclusive), on floor {@code floor}, its doorway cell (where you come in) and what it is. */
	private static final class Rect {
		final int x0, x1, z0, z1, floor;
		final int doorX, doorZ;
		Room room = Room.BEDROOM;
		/** No room was left for a bedroom: this one (the hall) has the bed. */
		boolean bed;

		Rect(int x0, int x1, int z0, int z1, int floor, int doorX, int doorZ) {
			this.x0 = x0;
			this.x1 = x1;
			this.z0 = z0;
			this.z1 = z1;
			this.floor = floor;
			this.doorX = doorX;
			this.doorZ = doorZ;
		}

		boolean in(int x, int z) {
			return x >= this.x0 && x <= this.x1 && z >= this.z0 && z <= this.z1;
		}
	}

	private static BlockState b(String name, Block fallback) {
		if (name.isEmpty()) {
			return fallback.defaultBlockState();
		}
		Identifier id = name.contains(":") ? Identifier.tryParse(name) : Identifier.withDefaultNamespace(name);
		Block block = id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(id);
		return (block == Blocks.AIR ? fallback : block).defaultBlockState();
	}

	/** {@code state} turned to face {@code facing}, if it can be. */
	static BlockState face(BlockState state, Direction facing) {
		if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			return state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
		}
		if (state.hasProperty(BlockStateProperties.FACING)) {
			return state.setValue(BlockStateProperties.FACING, facing);
		}
		return state;
	}

	/** One house's materials. */
	private record Mats(BlockState wall, BlockState corner, BlockState floor, BlockState stairs, BlockState slab, BlockState roof, BlockState pane,
		Block door, BlockState planks, BlockState log, BlockState fence, Block gate, BlockState table, BlockState bench, BlockState cabinet, BlockState bed,
		BlockState carpet, BlockState foundation) {
		static Mats of(Style s, RandomSource r) {
			String wood = s.wood;
			String[] colours = {"red", "blue", "green", "brown", "cyan", "light_gray", "yellow", "purple"};
			String colour = colours[r.nextInt(colours.length)];
			BlockState stairs = s == Style.THATCH_NOOK ? StyleBuildings.thatchStairs() : b(s.stairs, Blocks.OAK_STAIRS);
			BlockState slab = s == Style.THATCH_NOOK ? StyleBuildings.thatchSlab() : b(s.slab, Blocks.OAK_SLAB);
			BlockState roof = s == Style.THATCH_NOOK ? StyleBuildings.thatch() : b(s.roofBlock, Blocks.OAK_PLANKS);
			return new Mats(b(s.wall, Blocks.OAK_PLANKS), b(s.corner, Blocks.OAK_LOG), b(s.floor, Blocks.OAK_PLANKS), stairs, slab, roof,
				b(s.pane, Blocks.GLASS_PANE), b(wood + "_door", Blocks.OAK_DOOR).getBlock(), b(wood + "_planks", Blocks.OAK_PLANKS),
				b(wood + "_log", Blocks.OAK_LOG), b(wood + "_fence", Blocks.OAK_FENCE), b(wood + "_fence_gate", Blocks.OAK_FENCE_GATE).getBlock(),
				b("jaymoskingdoms:" + wood + "_table", Blocks.CRAFTING_TABLE), b("jaymoskingdoms:" + wood + "_bench", Blocks.OAK_SLAB),
				b("jaymoskitchen:" + wood + "_cabinet", Blocks.BARREL), b(colour + "_bed", Blocks.HAY_BLOCK), b(colour + "_carpet", Blocks.MOSS_CARPET),
				b("cobblestone", Blocks.COBBLESTONE));
		}
	}

	/** The footprint of {@code spec}'s house (without its garden): width, depth. */
	public static int[] footprint(Spec spec) {
		return switch (spec.style.form) {
			case LONG -> new int[] {spec.size.longW, spec.size.longD};
			case TOWER -> new int[] {spec.size.tower, spec.size.tower};
			default -> new int[] {spec.size.w, spec.size.d};
		};
	}

	/** How many floors {@code spec} really gets (a longhouse two at most, a burrow one, everything else as asked). */
	public static int floors(Spec spec) {
		if (spec.style == Style.HILL_HOLLOW) {
			return 1;
		}
		return spec.style.form == Form.LONG ? Math.min(2, spec.floors) : spec.floors;
	}

	/** Draws {@code spec}'s house ({@code seed}: its colours); {@code patron}: the shrine's dedication, or none. */
	static Blueprint draw(Spec spec, long seed, Shrine.@Nullable Dedication patron) {
		return new Drawing(spec, seed, patron).draw();
	}

	/** What a planned house leaves out (rooms there was no place for), filled in by {@link #draw}. */
	static List<Room> leftOut(Spec spec) {
		return new Drawing(spec, 0L, null).plan().leftOut;
	}

	private static final class Drawing {
		final Spec spec;
		final RandomSource r;
		final Mats m;
		final Shrine.@Nullable Dedication patron;
		final int w, d, floors, base, front, mid;
		final boolean stilts, hall, garden;
		final Buildings.Sketch s;
		/** Every block set (the sketch keeps them too; this is for the walk and the reachability fixes). */
		final Map<BlockPos, BlockState> at = new HashMap<>();
		/** Cells the walls of rooms make (partitions and the outer walls), not furniture. */
		final Set<BlockPos> structure = new HashSet<>();
		final List<Rect> rects = new ArrayList<>();
		final List<Room> leftOut = new ArrayList<>();
		/** The ladder's column. */
		int ladderX, ladderZ;
		Direction ladderFacing = Direction.NORTH;

		Drawing(Spec spec, long seed, Shrine.@Nullable Dedication patron) {
			this.spec = spec;
			this.r = RandomSource.create(seed ^ spec.id().hashCode());
			this.m = Mats.of(spec.style, this.r);
			this.patron = patron;
			int[] fp = footprint(spec);
			this.w = fp[0];
			this.floors = floors(spec);
			this.stilts = spec.style.form == Form.STILTS;
			this.base = this.stilts ? spec.style == Style.CANOPY_HOUSE ? 5 : 3 : 0;
			this.garden = spec.garden || spec.style.form == Form.COURT;
			this.front = this.garden ? GARDEN : 0;
			this.d = fp[1];
			this.mid = this.w / 2;
			this.hall = this.w >= HALL_WIDTH;
			this.s = new Buildings.Sketch(spec.id(), this.w, this.front + this.d, this.base + this.floors * STOREY + 16);
		}

		void set(int x, int y, int z, BlockState state) {
			this.s.set(x, y, z + this.front, state);
			this.at.put(new BlockPos(x, y, z), state);
		}

		void wall(int x, int y, int z, BlockState state) {
			set(x, y, z, state);
			this.structure.add(new BlockPos(x, y, z));
		}

		void clear(int x, int y, int z) {
			BlockPos p = new BlockPos(x, y, z);
			if (this.at.remove(p) != null) {
				this.s.set(x, y, z + this.front, Blocks.AIR.defaultBlockState());
				this.structure.remove(p);
			}
		}

		@Nullable BlockState get(int x, int y, int z) {
			return this.at.get(new BlockPos(x, y, z));
		}

		int floorY(int f) {
			return this.base + f * STOREY;
		}

		/** Lays out the rooms (no blocks): which rect is which room, and what didn't fit. */
		Drawing plan() {
			for (int f = 0; f < this.floors; f++) {
				if (this.hall) {
					// the hall down the middle; rooms either side, split along the depth
					for (int side = 0; side < 2; side++) {
						int x0 = side == 0 ? 1 : this.mid + 2, x1 = side == 0 ? this.mid - 2 : this.w - 2;
						int doorX = side == 0 ? this.mid - 1 : this.mid + 1;
						split(x0, x1, f, doorX);
					}
				} else {
					// one room behind another
					split(1, this.w - 2, f, -1);
				}
			}
			// the rooms asked for, ground floor first, then up; the rest bedrooms (and a store on the ground)
			List<Room> want = new ArrayList<>();
			for (Room room : Room.values()) {
				if (this.spec.rooms.contains(room) && room != Room.BEDROOM) {
					want.add(room);
				}
			}
			boolean bedroom = false;
			for (Room room : want) {
				Rect best = null;
				for (Rect rect : this.rects) {
					if (rect.room != Room.BEDROOM) {
						continue;
					}
					boolean ok = room.ground ? rect.floor == 0 : true;
					if (ok && (best == null || better(room, rect, best))) {
						best = rect;
					}
				}
				if (best == null) {
					this.leftOut.add(room);
				} else {
					best.room = room;
				}
			}
			// a bedroom somewhere: the last room still a bedroom keeps it, else the hall's room doubles as one
			for (Rect rect : this.rects) {
				bedroom |= rect.room == Room.BEDROOM;
			}
			if (!bedroom) {
				for (Rect rect : this.rects) {
					if (rect.room == Room.HALL) {
						rect.bed = true;
						break;
					}
				}
			}
			return this;
		}

		/** Where room {@code room} would rather be: upstairs rooms high, ground rooms low; the hall at the front. */
		private static boolean better(Room room, Rect a, Rect b) {
			if (room.ground) {
				return room == Room.HALL ? a.z0 < b.z0 : a.z0 > b.z0;
			}
			return a.floor > b.floor || a.floor == b.floor && a.z0 < b.z0;
		}

		/** Splits the strip x0..x1 (the whole depth) on floor {@code f} into rooms; {@code doorX}: the hall side's doorway column (-1: none, a chain). */
		private void split(int x0, int x1, int f, int doorX) {
			int z0 = 1, z1 = this.d - 2, depth = z1 - z0 + 1;
			// rooms four or five deep, with a partition between
			int n = Math.max(1, (depth + 1) / 5);
			int start = z0;
			for (int i = 0; i < n; i++) {
				int end = i == n - 1 ? z1 : z0 + (depth + 1) * (i + 1) / n - 2;
				int dz = (start + end) / 2;
				int dx = doorX >= 0 ? doorX : this.mid;
				// a chain's doorway is in the partition in front of the room (the first room's is the front door)
				int doorZ = doorX >= 0 ? dz : start - 1;
				this.rects.add(new Rect(x0, x1, start, end, f, dx, doorZ));
				start = end + 2;
			}
		}

		Blueprint draw() {
			plan();
			shell();
			if (this.spec.cellar && !this.stilts) {
				hatch();
			}
			for (Rect rect : this.rects) {
				fit(rect);
			}
			roof();
			if (this.garden) {
				garden();
			}
			reach();
			return this.s.done();
		}

		/**
		 * The cellar's hatch: a trapdoor in the hall's floor against an outer wall (the cellar's ladder goes on the wall under
		 * it, {@link HouseCellars}), the cell over it kept clear of furniture.
		 */
		private void hatch() {
			Rect hallRoom = null;
			for (Rect rect : this.rects) {
				if (rect.room == Room.HALL && rect.floor == 0) {
					hallRoom = rect;
				}
			}
			if (hallRoom == null) {
				return;
			}
			int[] best = null;
			for (int[] spot : wallSpots(hallRoom)) {
				Direction facing = Direction.from2DDataValue(spot[2]);
				int bx = spot[0] - facing.getStepX(), bz = spot[1] - facing.getStepZ();
				boolean outer = bx <= 0 || bx >= this.w - 1 || bz <= 0 || bz >= this.d - 1;
				if (outer && get(spot[0], 1, spot[1]) == null && get(spot[0], 2, spot[1]) == null) {
					// (the furthest from the front door)
					if (best == null || spot[1] > best[1]) {
						best = spot;
					}
				}
			}
			if (best == null) {
				return;
			}
			Direction facing = Direction.from2DDataValue(best[2]);
			BlockState trapdoor = b(this.spec.style.wood + "_trapdoor", Blocks.OAK_TRAPDOOR);
			if (trapdoor.getBlock() instanceof TrapDoorBlock) {
				trapdoor = trapdoor.setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.OPEN, false).setValue(TrapDoorBlock.FACING, facing);
			}
			set(best[0], 0, best[1], trapdoor);
			// (kept clear: nothing stands on the hatch)
			this.at.put(new BlockPos(best[0], 1, best[1]), Blocks.AIR.defaultBlockState());
		}

		/** Floors, outer walls, partitions, doorways, windows, the ladder, the front door. */
		private void shell() {
			if (this.stilts) {
				for (int x = 0; x < this.w; x++) {
					for (int z = 0; z < this.d; z++) {
						set(x, 0, z, Blocks.COARSE_DIRT.defaultBlockState());
						boolean post = (x == 0 || x == this.w - 1 || x % 4 == 0) && (z == 0 || z == this.d - 1 || z % 4 == 0);
						if (post) {
							for (int y = 1; y < this.base; y++) {
								wall(x, y, z, this.m.log);
							}
						}
					}
				}
			}
			for (int f = 0; f < this.floors; f++) {
				int fy = floorY(f);
				for (int x = 0; x < this.w; x++) {
					for (int z = 0; z < this.d; z++) {
						boolean edge = x == 0 || z == 0 || x == this.w - 1 || z == this.d - 1;
						boolean corner = (x == 0 || x == this.w - 1) && (z == 0 || z == this.d - 1);
						if (edge) {
							wall(x, fy, z, f == 0 && !this.stilts ? this.m.foundation : corner ? this.m.corner : this.m.wall);
							for (int y = fy + 1; y < fy + STOREY; y++) {
								wall(x, y, z, corner ? this.m.corner : this.m.wall);
							}
						} else {
							set(x, fy, z, this.m.floor);
						}
					}
				}
				// the hall's walls and the partitions
				for (Rect rect : this.rects) {
					if (rect.floor != f) {
						continue;
					}
					for (int y = fy + 1; y < fy + STOREY; y++) {
						if (this.hall) {
							int wx = rect.x1 < this.mid ? rect.x1 + 1 : rect.x0 - 1;
							for (int z = rect.z0 - 1; z <= rect.z1 + 1; z++) {
								if (z > 0 && z < this.d - 1) {
									wall(wx, y, z, this.m.planks);
								}
							}
						}
						if (rect.z1 + 1 < this.d - 1) {
							for (int x = rect.x0; x <= rect.x1; x++) {
								wall(x, y, rect.z1 + 1, this.m.planks);
							}
						}
					}
				}
				// doorways (two high, open)
				for (Rect rect : this.rects) {
					if (rect.floor != f) {
						continue;
					}
					if (this.hall) {
						clear(rect.doorX, fy + 1, rect.doorZ);
						clear(rect.doorX, fy + 2, rect.doorZ);
					} else if (rect.doorZ > 0) {
						clear(rect.doorX, fy + 1, rect.doorZ);
						clear(rect.doorX, fy + 2, rect.doorZ);
					}
				}
				windows(f);
			}
			// the ladder: at the back of the hall, or in the front room's corner; a hole in each floor above
			if (this.hall) {
				this.ladderX = this.mid;
				this.ladderZ = this.d - 2;
				this.ladderFacing = Direction.NORTH;
			} else {
				this.ladderX = 1;
				this.ladderZ = 1;
				this.ladderFacing = Direction.EAST;
			}
			int topY = floorY(this.floors - 1);
			if (this.floors > 1) {
				for (int y = this.base + 1; y <= topY; y++) {
					set(this.ladderX, y, this.ladderZ, face(Blocks.LADDER.defaultBlockState(), this.ladderFacing));
				}
			}
			if (this.stilts) {
				// up from the ground: a ladder on a post under the front room, through a hole in the floor
				int lx = this.mid, lz = 1;
				for (int y = 1; y <= this.base; y++) {
					if (y < this.base) {
						wall(lx, y, lz + 1, this.m.log);
					}
					set(lx, y, lz, face(Blocks.LADDER.defaultBlockState(), Direction.NORTH));
				}
				for (int y = this.base + 1; y < this.base + 3; y++) {
					// (a window over the hatch, not a door in the air)
					set(lx, y, 0, y == this.base + 2 ? this.m.pane : this.m.wall);
				}
			} else {
				set(this.mid, 1, 0, Blocks.AIR.defaultBlockState());
				this.s.door(this.mid, 1, this.front, Direction.NORTH, this.m.door);
				BlockState lower = this.m.door.defaultBlockState();
				this.at.put(new BlockPos(this.mid, 1, 0), lower);
				this.at.put(new BlockPos(this.mid, 2, 0), lower);
				this.structure.remove(new BlockPos(this.mid, 1, 0));
				this.structure.remove(new BlockPos(this.mid, 2, 0));
			}
		}

		/** Windows on the outer walls, a row a floor, clear of the partitions and the door. */
		private void windows(int f) {
			int y = floorY(f) + 2;
			for (int x = 2; x < this.w - 2; x += 3) {
				if (x != this.mid) {
					pane(x, y, 0);
				}
				pane(x, y, this.d - 1);
			}
			for (int z = 2; z < this.d - 2; z += 3) {
				pane(0, y, z);
				pane(this.w - 1, y, z);
			}
		}

		private void pane(int x, int y, int z) {
			// (never where a partition meets the wall)
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				int nx = x + dir.getStepX(), nz = z + dir.getStepZ();
				if (nx > 0 && nx < this.w - 1 && nz > 0 && nz < this.d - 1 && this.structure.contains(new BlockPos(nx, y, nz))) {
					return;
				}
			}
			set(x, y, z, this.m.pane);
		}

		/** The roof over the top floor, in the style's shape. */
		private void roof() {
			int y = floorY(this.floors);
			int x0 = 0, x1 = this.w - 1, z0 = 0, z1 = this.d - 1;
			switch (this.spec.style.roof) {
				case GABLE, TURF -> {
					// the ridge along the longer side
					if (this.d >= this.w) {
						for (int k = 0; x0 + k <= x1 - k; k++) {
							for (int z = z0; z <= z1; z++) {
								if (x0 + k == x1 - k) {
									set(x0 + k, y + k, z, this.m.slab);
								} else {
									set(x0 + k, y + k, z, face(this.m.stairs, Direction.EAST));
									set(x1 - k, y + k, z, face(this.m.stairs, Direction.WEST));
								}
							}
							for (int x = x0 + k + 1; x <= x1 - k - 1; x++) {
								set(x, y + k, z0, this.m.roof);
								set(x, y + k, z1, this.m.roof);
							}
						}
					} else {
						for (int k = 0; z0 + k <= z1 - k; k++) {
							for (int x = x0; x <= x1; x++) {
								if (z0 + k == z1 - k) {
									set(x, y + k, z0 + k, this.m.slab);
								} else {
									set(x, y + k, z0 + k, face(this.m.stairs, Direction.SOUTH));
									set(x, y + k, z1 - k, face(this.m.stairs, Direction.NORTH));
								}
							}
							for (int z = z0 + k + 1; z <= z1 - k - 1; z++) {
								set(x0, y + k, z, this.m.roof);
								set(x1, y + k, z, this.m.roof);
							}
						}
					}
				}
				case HIP, SPIRE -> {
					int rise = this.spec.style.roof == Roof.SPIRE ? 2 : 1;
					for (int k = 0; ; k++) {
						int ax0 = x0 + k, ax1 = x1 - k, az0 = z0 + k, az1 = z1 - k;
						if (ax0 > ax1 || az0 > az1) {
							break;
						}
						for (int step = 0; step < rise; step++) {
							int ry = y + k * rise + step;
							boolean outer = step == rise - 1;
							for (int x = ax0; x <= ax1; x++) {
								for (int z = az0; z <= az1; z++) {
									boolean edge = x == ax0 || x == ax1 || z == az0 || z == az1;
									if (ax0 == ax1 || az0 == az1) {
										set(x, ry, z, this.m.roof);
									} else if (edge) {
										Direction in = z == az0 ? Direction.SOUTH : z == az1 ? Direction.NORTH : x == ax0 ? Direction.EAST : Direction.WEST;
										set(x, ry, z, outer ? face(this.m.stairs, in) : this.m.roof);
									}
								}
							}
						}
						if (ax0 == ax1 || az0 == az1) {
							break;
						}
					}
				}
				case FLAT -> {
					for (int x = x0; x <= x1; x++) {
						for (int z = z0; z <= z1; z++) {
							boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
							set(x, y, z, edge ? this.m.wall : this.m.slab);
							if (edge && (x + z) % 2 == 0) {
								set(x, y + 1, z, this.m.wall);
							}
						}
					}
				}
			}
			// a lantern under the ridge of the top floor's middle (not in a partition)
			if (!this.structure.contains(new BlockPos(this.mid, y - 1, this.d / 2)) && get(this.mid, y - 1, this.d / 2) == null) {
				set(this.mid, y - 1, this.d / 2, StyleBuildings.named("lantern", Blocks.TORCH).setValue(BlockStateProperties.HANGING, true));
			}
		}

		/** The garden in front: a fence round it, a gate and a path to the door, beds of flowers, a bench; a courtyard house's is walled, with a fountain. */
		private void garden() {
			boolean court = this.spec.style.form == Form.COURT;
			String[] flowers = {"poppy", "dandelion", "cornflower", "allium", "oxeye_daisy", "azure_bluet", "lily_of_the_valley"};
			for (int x = 0; x < this.w; x++) {
				for (int gz = 0; gz < GARDEN; gz++) {
					int z = gz - GARDEN;
					boolean edge = x == 0 || x == this.w - 1 || gz == 0;
					set(x, 0, z, x == this.mid ? Blocks.DIRT_PATH.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
					if (edge) {
						if (x == this.mid && gz == 0) {
							set(x, 1, z, face(this.m.gate.defaultBlockState(), Direction.NORTH));
						} else {
							set(x, 1, z, court ? this.m.wall : this.m.fence);
							if (court) {
								set(x, 2, z, this.m.wall);
							}
						}
					} else if (x != this.mid && Math.abs(x - this.mid) > 1 && (gz == 1 || gz == GARDEN - 1) && this.r.nextInt(3) > 0) {
						set(x, 1, z, StyleBuildings.named(flowers[this.r.nextInt(flowers.length)], Blocks.POPPY));
					}
				}
			}
			if (court) {
				BlockState water = Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3);
				set(this.mid - 2, 1, -GARDEN / 2 - 1, water);
				set(this.mid + 2, 1, -GARDEN / 2 - 1, water);
			}
			set(1, 1, -2, face(this.m.bench, Direction.EAST));
		}

		/** Fits room {@code rect} with its working blocks, along its walls, clear of its doorway and the ladder. */
		private void fit(Rect rect) {
			int y = floorY(rect.floor) + 1;
			List<BlockState> along = new ArrayList<>();
			BlockState lantern = StyleBuildings.named("lantern", Blocks.TORCH);
			switch (rect.room) {
				case HALL -> {
					if (rect.bed) {
						bed(rect);
					}
					centre(rect, y, this.m.table);
					along.add(this.m.bench);
					along.add(this.m.bench);
					along.add(Blocks.CHEST.defaultBlockState());
					set((rect.x0 + rect.x1) / 2, y + 2, (rect.z0 + rect.z1) / 2, lantern.setValue(BlockStateProperties.HANGING, true));
				}
				case BEDROOM -> {
					bed(rect);
					along.add(Blocks.CHEST.defaultBlockState());
					along.add(this.m.cabinet);
				}
				case KITCHEN -> {
					along.add(b("jaymoskitchen:stove", Blocks.SMOKER));
					along.add(this.m.cabinet);
					along.add(this.m.cabinet);
					along.add(b("jaymoskitchen:cutting_board", Blocks.CRAFTING_TABLE));
					along.add(Blocks.BARREL.defaultBlockState());
					centre(rect, y, this.m.table);
				}
				case FORGE -> {
					along.add(Blocks.ANVIL.defaultBlockState());
					along.add(Blocks.SMITHING_TABLE.defaultBlockState());
					along.add(Blocks.BLAST_FURNACE.defaultBlockState());
					along.add(Blocks.GRINDSTONE.defaultBlockState());
					along.add(Blocks.CHEST.defaultBlockState());
				}
				case ALCHEMY -> {
					along.add(b("jaymospowers:brewers_alembic", Blocks.BREWING_STAND));
					along.add(Blocks.BREWING_STAND.defaultBlockState());
					along.add(Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
					along.add(b("jaymospowers:alchemy_bench", Blocks.CRAFTING_TABLE));
					along.add(Blocks.BOOKSHELF.defaultBlockState());
				}
				case LIBRARY -> {
					for (int i = 0; i < 6; i++) {
						along.add(Blocks.BOOKSHELF.defaultBlockState());
					}
					centre(rect, y, face(Blocks.LECTERN.defaultBlockState(), Direction.NORTH));
				}
				case CHAPEL -> {
					BlockState shrine = b("jaymoskingdoms:shrine", Blocks.CANDLE);
					if (this.patron != null && shrine.hasProperty(Shrine.DEDICATION)) {
						shrine = shrine.setValue(Shrine.DEDICATION, this.patron);
					}
					along.add(shrine);
					along.add(b("candle", Blocks.TORCH));
					along.add(this.m.bench);
					for (int x = rect.x0 + 1; x < rect.x1; x++) {
						set(x, y, (rect.z0 + rect.z1) / 2, this.m.carpet);
					}
				}
				case CRYPT -> {
					for (int i = 0; i < 4; i++) {
						along.add(b("jaymoskingdoms:gravestone", Blocks.COBBLESTONE_WALL));
					}
					along.add(b("candle", Blocks.TORCH));
					for (int x = rect.x0; x <= rect.x1; x++) {
						for (int z = rect.z0; z <= rect.z1; z++) {
							set(x, y - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
						}
					}
				}
				case STABLE -> {
					along.add(Blocks.HAY_BLOCK.defaultBlockState());
					along.add(b("jaymoskitchen:feeding_trough", Blocks.COMPOSTER));
					along.add(Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
					along.add(Blocks.HAY_BLOCK.defaultBlockState());
					for (int x = rect.x0; x <= rect.x1; x++) {
						for (int z = rect.z0; z <= rect.z1; z++) {
							set(x, y - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
						}
					}
					stableGate(rect);
				}
				case STORE -> {
					along.add(Blocks.BARREL.defaultBlockState());
					along.add(Blocks.BARREL.defaultBlockState());
					along.add(Blocks.CHEST.defaultBlockState());
					along.add(Blocks.BARREL.defaultBlockState());
				}
			}
			// round the walls from the back, skipping the cell inside the doorway and the ladder
			List<int[]> spots = wallSpots(rect);
			int i = 0;
			spots.removeIf(c -> get(c[0], y, c[1]) != null);
			for (int[] spot : spots) {
				if (i >= along.size()) {
					break;
				}
				set(spot[0], y, spot[1], face(along.get(i), Direction.from2DDataValue(spot[2])));
				i++;
			}
			if (rect.room != Room.HALL) {
				int[] c = spots.isEmpty() ? null : spots.get(spots.size() - 1);
				if (c != null && i < spots.size() && get(c[0], y + 2, c[1]) == null) {
					set(c[0], y + 2, c[1], face(StyleBuildings.named("wall_torch", Blocks.TORCH), Direction.from2DDataValue(c[2])));
				}
			}
		}

		/** {@code state} in the middle of {@code rect}, if that's off the way through. */
		private void centre(Rect rect, int y, BlockState state) {
			int x = (rect.x0 + rect.x1) / 2, z = (rect.z0 + rect.z1) / 2;
			if (rect.x1 - rect.x0 >= 2 && rect.z1 - rect.z0 >= 2 && !blocksWay(rect, x, z) && get(x, y, z) == null) {
				set(x, y, z, state);
			}
		}

		/** The free cells along the walls inside {@code rect}, back first: x, z, and the way they face (2D data value). */
		private List<int[]> wallSpots(Rect rect) {
			List<int[]> out = new ArrayList<>();
			for (int x = rect.x0; x <= rect.x1; x++) {
				out.add(new int[] {x, rect.z1, Direction.NORTH.get2DDataValue()});
			}
			for (int z = rect.z1 - 1; z > rect.z0; z--) {
				out.add(new int[] {rect.x0, z, Direction.EAST.get2DDataValue()});
				if (rect.x1 != rect.x0) {
					out.add(new int[] {rect.x1, z, Direction.WEST.get2DDataValue()});
				}
			}
			if (rect.z0 != rect.z1) {
				for (int x = rect.x0; x <= rect.x1; x++) {
					out.add(new int[] {x, rect.z0, Direction.SOUTH.get2DDataValue()});
				}
			}
			out.removeIf(c -> blocksWay(rect, c[0], c[1]));
			return out;
		}

		/** Furniture at x, z would block the way in or the ladder. */
		private boolean blocksWay(Rect rect, int x, int z) {
			if (x == this.ladderX && z == this.ladderZ || this.stilts && rect.floor == 0 && x == this.mid && z <= 2) {
				return true;
			}
			// the doorway's own cell and the cell inside it
			int dx = rect.doorX, dz = rect.doorZ;
			if (Math.abs(x - dx) + Math.abs(z - dz) <= 1 || Math.abs(x - dx) <= 1 && Math.abs(z - dz) <= 1) {
				return true;
			}
			// the way through a chain room to the next one's doorway
			if (!this.hall && x == this.mid) {
				return true;
			}
			// the front door
			return rect.floor == 0 && !this.stilts && z <= 1 && Math.abs(x - this.mid) <= 1;
		}

		private void bed(Rect rect) {
			int y = floorY(rect.floor) + 1;
			for (int x = rect.x0; x <= rect.x1; x++) {
				if (!blocksWay(rect, x, rect.z1) && !blocksWay(rect, x, rect.z1 - 1) && rect.z1 - 1 >= rect.z0 && get(x, y, rect.z1) == null
					&& get(x, y, rect.z1 - 1) == null) {
					BlockState bed = this.m.bed;
					if (bed.hasProperty(BlockStateProperties.BED_PART)) {
						BlockState foot = bed.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
						set(x, y, rect.z1 - 1, foot.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
						set(x, y, rect.z1, foot.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
					}
					return;
				}
			}
		}

		/** A stable on an outer wall gets a gate out (two high) for the horses. */
		private void stableGate(Rect rect) {
			int y = floorY(rect.floor) + 1;
			if (rect.x0 == 1) {
				int z = (rect.z0 + rect.z1) / 2;
				clear(0, y + 1, z);
				set(0, y, z, face(this.m.gate.defaultBlockState(), Direction.WEST));
				this.structure.remove(new BlockPos(0, y, z));
			} else if (rect.x1 == this.w - 2) {
				int z = (rect.z0 + rect.z1) / 2;
				clear(this.w - 1, y + 1, z);
				set(this.w - 1, y, z, face(this.m.gate.defaultBlockState(), Direction.EAST));
				this.structure.remove(new BlockPos(this.w - 1, y, z));
			}
		}

		// ---- every room reachable -------------------------------------------------------------------------------

		/** Walks the house; a room it doesn't reach loses the furniture by its doorway, then gets a doorway cut, till it's reached. */
		private void reach() {
			for (int pass = 0; pass < 3; pass++) {
				Set<BlockPos> walked = walk();
				boolean all = true;
				for (Rect rect : this.rects) {
					if (reached(rect, walked)) {
						continue;
					}
					all = false;
					int y = floorY(rect.floor) + 1;
					if (pass == 0) {
						for (int x = rect.doorX - 1; x <= rect.doorX + 1; x++) {
							for (int z = rect.doorZ - 1; z <= rect.doorZ + 1; z++) {
								if (rect.in(x, z) && !this.structure.contains(new BlockPos(x, y, z))) {
									clear(x, y, z);
									clear(x, y + 1, z);
								}
							}
						}
					} else {
						// a doorway through the room's front partition (or hall wall) at its middle
						int x = this.hall ? rect.x1 < this.mid ? rect.x1 + 1 : rect.x0 - 1 : (rect.x0 + rect.x1) / 2;
						int z = this.hall ? (rect.z0 + rect.z1) / 2 : rect.z0 - 1;
						clear(x, y, z);
						clear(x, y + 1, z);
					}
				}
				if (all) {
					return;
				}
			}
			JaymosKingdoms.LOGGER.warn("house planner: {} has a room no one can reach", this.spec.id());
		}

		private boolean reached(Rect rect, Set<BlockPos> walked) {
			int y = floorY(rect.floor) + 1;
			for (int x = rect.x0; x <= rect.x1; x++) {
				for (int z = rect.z0; z <= rect.z1; z++) {
					if (walked.contains(new BlockPos(x, y, z))) {
						return true;
					}
				}
			}
			return false;
		}

		/** Whether a body can be in x, y, z (nothing that stops it: air, a door, a gate, a ladder, a carpet, a lamp). */
		private boolean open(int x, int y, int z) {
			BlockState st = get(x, y, z);
			if (st == null || st.isAir()) {
				return true;
			}
			Block b = st.getBlock();
			return b instanceof DoorBlock || b instanceof FenceGateBlock || b instanceof LadderBlock || st.is(net.minecraft.tags.BlockTags.WOOL_CARPETS)
				|| b == Blocks.MOSS_CARPET || b == Blocks.LANTERN || b == Blocks.WALL_TORCH || b == Blocks.TORCH || st.getCollisionShape(
				net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
		}

		private boolean ladder(int x, int y, int z) {
			BlockState st = get(x, y, z);
			return st != null && st.getBlock() instanceof LadderBlock;
		}

		/** Whether one can stand with feet at x, y, z. */
		private boolean stand(int x, int y, int z) {
			if (!open(x, y, z) || !open(x, y + 1, z)) {
				return false;
			}
			if (ladder(x, y, z) || ladder(x, y - 1, z)) {
				return true;
			}
			boolean outside = x < 0 || x >= this.w || z < -this.front || z >= this.d;
			if (outside) {
				return y == 1;
			}
			BlockState below = get(x, y - 1, z);
			return below != null && !open(x, y - 1, z) || y == 1 && below == null;
		}

		/** Every feet position reachable from outside the front (the garden's gate, or the door). */
		private Set<BlockPos> walk() {
			Set<BlockPos> seen = new HashSet<>();
			ArrayDeque<BlockPos> queue = new ArrayDeque<>();
			BlockPos start = new BlockPos(this.mid, 1, -this.front - 1);
			seen.add(start);
			queue.add(start);
			int top = floorY(this.floors) + 2;
			while (!queue.isEmpty()) {
				BlockPos p = queue.poll();
				List<BlockPos> next = new ArrayList<>(6);
				for (Direction dir : Direction.Plane.HORIZONTAL) {
					next.add(p.relative(dir));
				}
				if (ladder(p.getX(), p.getY(), p.getZ()) || ladder(p.getX(), p.getY() - 1, p.getZ())) {
					next.add(p.above());
				}
				if (ladder(p.getX(), p.getY() - 1, p.getZ()) || ladder(p.getX(), p.getY() - 2, p.getZ())) {
					next.add(p.below());
				}
				for (BlockPos n : next) {
					if (n.getX() < -1 || n.getX() > this.w || n.getZ() < -this.front - 1 || n.getZ() > this.d || n.getY() < 1 || n.getY() > top
						|| seen.contains(n) || !stand(n.getX(), n.getY(), n.getZ())) {
						continue;
					}
					seen.add(n);
					queue.add(n);
				}
			}
			return seen;
		}
	}
}
