package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jspecify.annotations.Nullable;

/**
 * The adventurers' guild's taverns (Andy's Taverns & Adventurers picks r1 and r2, 2026-12-18: "the exact taverns we need
 * ... and more importantly, ROOM"). Taverns & Adventurers (YourLocalHyper, MIT) has eight tiers of tavern, from a
 * 15 x 20 lodge to a 50 x 39 hall with a stable and a training yard; {@code tools/library_import.py} ships them as the
 * pattern books {@code ta_tavern_tier1} to {@code 8} (credits in {@code LIBRARY-CREDITS.md}), our bounty board where
 * their expedition board hung.
 * <ul>
 * <li><b>Which tier.</b> A village or a fiefdom raises tier 2 or 3, a kingdom's town 4 or 5, a capital ({@link
 * TownSmelteries#capital}) or a trade city 6 to 8. Its wealth picks within the band: a poor one the lowest, a wealthy one
 * the highest, one between the middle (or, in a band of two, either). Any settlement of {@link #MIN_SIZE} or more
 * people builds one ({@link Planner#eligible}).</li>
 * <li><b>Its land.</b> The spruce turns into the land's wood (birch in a birch wood, dark oak in a dark forest) and the
 * stone bricks and cobble into the land's stone ({@link Palette}); the banners are those of one of the
 * guild's three houses ({@link GuildHouses}), kept in the variant too ({@link #HOUSE_BITS}).</li>
 * <li><b>Where it goes.</b> The first try is the tier; if no ground in the land takes it, the second is a tier smaller;
 * the third and after are the taverns from before (D&amp;T's, a pattern book's, the 5x5 method's, ours).</li>
 * <li><b>Its spots.</b> Every chair at a table is a seat, every fire indoors has places by it, and the smoker a cook's
 * place ({@link Spots}): the big halls are past the size a building is looked through for them.</li>
 * </ul>
 * The tier is chosen when the tavern is staked and kept in its variant ({@link #tag}: {@link #MARK} on top, the tier
 * below it), so it's drawn the same however the town fares after; taverns staked before keep drawing as they were. In
 * the wild, tiers 4 and 5 stand as adventurers' lodges ({@link TavernLodges}).
 */
final class GuildTaverns {
	/** The top 16 bits of a variant drawn from the guild's taverns. */
	static final long MARK = 0x7A7EL << 48;
	/** Where a marked variant keeps its tier (less one: 0 to 7). */
	static final int TIER_SHIFT = 44;
	static final long TIER_BITS = 7L << TIER_SHIFT;
	/** And which of the three houses' colours it flies (one more than the house's place in {@link GuildHouses.House}; 0: by its settlement's seat). */
	static final int HOUSE_SHIFT = 42;
	static final long HOUSE_BITS = 3L << HOUSE_SHIFT;
	static final int TIERS = 8;
	/** People a settlement needs before it builds a tavern. */
	static final int MIN_SIZE = 24;
	/** The largest across a crew puts one up (the biggest tiers are 50 x 39). */
	static final int MAX_SIDE = 50;
	static final String BOOK = "ta_tavern_tier";
	/** Places by one fire indoors. */
	static final int BY_FIRE = 3;

	private record Key(int tier, String wood, Palette land) {
	}

	/** Each tier in each land's wood and stone, with its spots (empty: can't be read). */
	private static final Map<Key, Optional<Blueprint>> CACHE = new HashMap<>();

	private GuildTaverns() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CACHE.clear();
			BANNERS.clear();
			GROWN.clear();
		});
	}

	// ---- the variant --------------------------------------------------------------------------------------------------

	/**
	 * A variant just picked for {@code entry} ({@link Planner#variant}): a tavern's first two tries are the guild's, the
	 * first at {@code f}'s tier, the second a tier smaller. Other buildings, and later tries, as they were.
	 */
	static long tag(ServerLevel level, Faction f, String entry, long variant, int attempt) {
		if (!entry.equals(Planner.TAVERN) || attempt > 1 || !takes(level, f)) {
			return variant;
		}
		int tier = Math.max(1, tier(level, f, variant) - attempt);
		return withHouse(variant & ~(CtovHalls.MARK_BITS | TIER_BITS) | MARK | (long)(tier - 1) << TIER_SHIFT, GuildHouses.at(level, f.seat()));
	}

	static boolean marked(long variant) {
		return (variant & CtovHalls.MARK_BITS) == MARK;
	}

	/** {@code variant}, flying {@code house}'s colours. */
	static long withHouse(long variant, GuildHouses.House house) {
		return variant & ~HOUSE_BITS | (long)(house.ordinal() + 1) << HOUSE_SHIFT;
	}

	/** The house whose colours a marked variant of {@code f}'s flies. */
	static GuildHouses.House houseOf(ServerLevel level, Faction f, long variant) {
		int kept = (int)((variant & HOUSE_BITS) >>> HOUSE_SHIFT);
		return kept == 0 ? GuildHouses.at(level, f.seat()) : GuildHouses.House.values()[kept - 1];
	}

	/** The marked variant for tier {@code tier} (a player's own tavern, ordered from a town's builders: {@link HouseOrders}). */
	static long variant(int tier) {
		return MARK | (long)(Math.clamp(tier, 1, TIERS) - 1) << TIER_SHIFT;
	}

	/** Tier {@code tier}'s offset into tier {@code tier + 1}, which is built round it (null: not found yet), by tier. */
	private static final Map<Integer, int[]> GROWN = new HashMap<>();

	/**
	 * Where tier {@code small}'s blocks stand in {@code big} (the next tier, which takes it in: their tiers were drawn one
	 * round the last): the offset {dx, dy, dz} at which most of the smaller one's blocks are the same in the bigger. Looked
	 * for on a sample of its blocks, then kept.
	 */
	static int[] within(int tier, Blueprint small, Blueprint big) {
		int[] known = GROWN.get(tier);
		if (known != null) {
			return known;
		}
		Map<Long, Block> at = new HashMap<>();
		for (Blueprint.Placement p : big.blocks()) {
			at.put(p.offset().asLong(), p.state().getBlock());
		}
		List<Blueprint.Placement> sample = new ArrayList<>();
		int every = Math.max(1, small.blocks().size() / 300);
		for (int i = 0; i < small.blocks().size(); i += every) {
			if (!small.blocks().get(i).state().isAir()) {
				sample.add(small.blocks().get(i));
			}
		}
		int[] best = {0, 0, 0};
		int most = -1;
		for (int dy = -2; dy <= 2; dy++) {
			for (int dx = -small.width(); dx <= big.width(); dx++) {
				for (int dz = -small.depth(); dz <= big.depth(); dz++) {
					int same = 0;
					for (Blueprint.Placement p : sample) {
						BlockPos o = p.offset();
						if (at.get(BlockPos.asLong(o.getX() + dx, o.getY() + dy, o.getZ() + dz)) == p.state().getBlock()) {
							same++;
						}
					}
					if (same > most) {
						most = same;
						best = new int[] {dx, dy, dz};
					}
				}
			}
		}
		GROWN.put(tier, best);
		return best;
	}

	/** The tier a marked variant was staked at. */
	static int tierOf(long variant) {
		return (int)((variant & TIER_BITS) >>> TIER_SHIFT) + 1;
	}

	/** Settlements that build the guild's taverns: not a camp, nor the Blossom land or a haven (they build their own way). */
	static boolean takes(ServerLevel level, Faction f) {
		if (f.type() == FactionType.BARBARIAN) {
			return false;
		}
		return Palette.at(level, f.seat()) != Palette.CHERRY && Havens.of(level.getServer(), f).isEmpty();
	}

	/** The tier {@code f} raises now, by its kind and wealth. */
	static int tier(ServerLevel level, Faction f, long variant) {
		MinecraftServer server = level.getServer();
		int low, high;
		if (TownSmelteries.capital(server, f) || TradeCities.cityAt(level, f.seat()) != null) {
			low = 6;
			high = 8;
		} else if (f.type() == FactionType.KINGDOM) {
			low = 4;
			high = 5;
		} else {
			low = 2;
			high = 3;
		}
		if (Wealth.atLeast(server, f, Wealth.Tier.WEALTHY)) {
			return high;
		}
		if (!Wealth.atLeast(server, f, Wealth.Tier.PROSPEROUS)) {
			return low;
		}
		return high - low >= 2 ? low + 1 : (variant >>> 21 & 1L) == 0L ? low : high;
	}

	// ---- the building -------------------------------------------------------------------------------------------------

	/** The guild's tavern for a marked {@code variant}, else {@code before} (the taverns from before). */
	static Blueprint draw(ServerLevel level, Faction f, long variant, Supplier<Blueprint> before) {
		if (marked(variant)) {
			Blueprint bp = blueprint(level, f, tierOf(variant));
			if (bp != null) {
				return bp.withBlocks(Library.banners(houseOf(level, f, variant).field.getName(), bp).blocks());
			}
		}
		return before.get();
	}

	/** Tier {@code tier} as {@code f}'s crew puts it up: in its land's wood and stone, its banners as they were drawn; or null. */
	static @Nullable Blueprint blueprint(ServerLevel level, Faction f, int tier) {
		MinecraftServer server = level.getServer();
		Palette land = Palette.at(level, f.seat());
		String wood = wood(Loaded.biome(level, f.seat()), land);
		return CACHE.computeIfAbsent(new Key(tier, wood, land), k -> Optional.ofNullable(make(server, k))).orElse(null);
	}

	/** Each tier's banners alone (every land's stand in the same places). */
	private static final Map<Integer, Blueprint> BANNERS = new HashMap<>();

	/** Tier {@code tier} with nothing in it but its banners, or null if it can't be read. */
	static @Nullable Blueprint banners(ServerLevel level, Faction f, int tier) {
		Blueprint known = BANNERS.get(tier);
		if (known != null) {
			return known;
		}
		Blueprint bp = blueprint(level, f, tier);
		if (bp == null) {
			return null;
		}
		Blueprint only = bp.withBlocks(bp.blocks().stream().filter(pl -> pl.state().is(BlockTags.BANNERS)).toList());
		BANNERS.put(tier, only);
		return only;
	}

	private static @Nullable Blueprint make(MinecraftServer server, Key key) {
		Library.Book book = Library.book(BOOK + key.tier());
		var tag = book == null ? null : Library.template(server, book);
		Blueprint raw = tag == null ? null : CtovHalls.convert(Planner.TAVERN, tag, MAX_SIDE, CtovHalls.MAX_HEIGHT, Designs.MAX_BLOCKS, false);
		if (raw == null) {
			JaymosKingdoms.LOGGER.warn("The guild's tavern, tier {}, can't be read", key.tier());
			return null;
		}
		List<Blueprint.Placement> blocks = new ArrayList<>(raw.blocks().size());
		for (Blueprint.Placement pl : raw.blocks()) {
			blocks.add(new Blueprint.Placement(pl.offset(), reskin(pl.state(), key.wood(), key.land())));
		}
		return new Blueprint(raw.id(), raw.width(), raw.depth(), raw.height(), List.copyOf(blocks), spots(blocks));
	}

	// ---- wood and stone -----------------------------------------------------------------------------------------------

	/** The wood of {@code land} (its planks'), or of the wood the biome is (birch, dark oak, pale oak). */
	static String wood(Holder<Biome> biome, Palette land) {
		String id = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		if (id.contains("birch")) {
			return "birch";
		}
		if (id.contains("dark_forest")) {
			return "dark_oak";
		}
		if (id.contains("pale")) {
			return "pale_oak";
		}
		String planks = BuiltInRegistries.BLOCK.getKey(land.planks().getBlock()).getPath();
		return planks.endsWith("_planks") ? planks.substring(0, planks.length() - "_planks".length()) : "spruce";
	}

	/** One of the guild's blocks in {@code wood} and {@code land}'s stone, standing and facing as it did. */
	static BlockState reskin(BlockState s, String wood, Palette land) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
		if (!id.getNamespace().equals("minecraft")) {
			return s;
		}
		String path = id.getPath();
		if (path.contains("spruce")) {
			return wood.equals("spruce") ? s : like(path.replace("spruce", wood), s);
		}
		return switch (path) {
			case "stone_bricks" -> land.wall();
			case "cracked_stone_bricks" -> land.cracked();
			case "mossy_stone_bricks" -> land.mossy();
			case "chiseled_stone_bricks" -> land.trim();
			case "cobblestone" -> stony(land) ? s : land.mossy();
			case "stone_brick_stairs" -> land.stairs().getBlock().withPropertiesOf(s);
			case "stone_brick_slab" -> land.slab().getBlock().withPropertiesOf(s);
			case "stone_brick_wall", "cobblestone_wall" -> {
				String stairs = BuiltInRegistries.BLOCK.getKey(land.stairs().getBlock()).getPath();
				yield stairs.endsWith("_stairs") ? like(stairs.substring(0, stairs.length() - "_stairs".length()) + "_wall", s) : s;
			}
			default -> s;
		};
	}

	/** A land built of grey stone (its cobble stays cobble). */
	private static boolean stony(Palette land) {
		Block wall = land.wall().getBlock();
		return wall == Blocks.STONE_BRICKS || wall == Blocks.COBBLESTONE || wall == Blocks.MOSSY_STONE_BRICKS || wall == Blocks.MOSSY_COBBLESTONE;
	}

	/** The block named {@code path} with {@code s}'s facing, half and the rest; {@code s} if there's none of that name. */
	private static BlockState like(String path, BlockState s) {
		return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(path)).map(b -> b.withPropertiesOf(s)).orElse(s);
	}

	// ---- spots --------------------------------------------------------------------------------------------------------

	/** Seats at the tables, places by the fires indoors and the cook's place at the smoker ({@link Spots}). */
	static List<Blueprint.Spot> spots(List<Blueprint.Placement> blocks) {
		Map<BlockPos, BlockState> at = new HashMap<>();
		int top = 0;
		for (Blueprint.Placement pl : blocks) {
			at.put(pl.offset(), pl.state());
			top = Math.max(top, pl.offset().getY());
		}
		List<Blueprint.Spot> out = new ArrayList<>();
		for (Blueprint.Placement pl : blocks) {
			BlockPos p = pl.offset();
			BlockState s = pl.state();
			if (s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM && !at.containsKey(p.above())
				&& roofed(at, p, top)) {
				// a chair: a stair drawn up to a table (a top slab, an upside-down stair, a fence with something on it)
				Direction back = s.getValue(StairBlock.FACING);
				for (Direction side : new Direction[] {back.getOpposite(), back.getClockWise(), back.getCounterClockWise()}) {
					if (table(at, p.relative(side))) {
						out.add(new Blueprint.Spot(p, "seat", side));
						break;
					}
				}
			} else if (s.getBlock() instanceof CampfireBlock && roofed(at, p, top)) {
				int by = 0;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos side = p.relative(d);
					if (by < BY_FIRE && standable(at, side)) {
						out.add(new Blueprint.Spot(side, "hearth", d.getOpposite()));
						by++;
					}
				}
			} else if (s.is(Blocks.SMOKER)) {
				Direction front = s.getValue(BlockStateProperties.HORIZONTAL_FACING);
				BlockPos stand = p.relative(front);
				if (standable(at, stand)) {
					out.add(new Blueprint.Spot(stand, "cook", front.getOpposite()));
				}
			}
		}
		return List.copyOf(out);
	}

	/**
	 * A table: a top slab, an upside-down stair, a fence with something on it, or a whole block (the guild's log tables)
	 * with nothing taller than a carpet on it, as {@link Adventurers} finds them in the world.
	 */
	private static boolean table(Map<BlockPos, BlockState> at, BlockPos p) {
		BlockState s = at.get(p);
		if (s == null) {
			return false;
		}
		BlockState over = at.get(p.above());
		return s.getBlock() instanceof SlabBlock && s.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.TOP
			|| s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.TOP
			|| s.getBlock() instanceof FenceBlock && over != null
			|| !(s.getBlock() instanceof StairBlock) && Block.isShapeFullBlock(s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))
				&& (over == null || over.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y) < 0.5);
	}

	/** Somewhere to stand: nothing there or over it, a floor under it. */
	private static boolean standable(Map<BlockPos, BlockState> at, BlockPos p) {
		BlockState below = at.get(p.below());
		return !at.containsKey(p) && !at.containsKey(p.above()) && below != null
			&& !(below.getBlock() instanceof CampfireBlock) && !(below.getBlock() instanceof FenceBlock);
	}

	/** Under a roof: something stands over {@code p} in the building. */
	private static boolean roofed(Map<BlockPos, BlockState> at, BlockPos p, int top) {
		for (int y = p.getY() + 1; y <= top; y++) {
			if (at.containsKey(new BlockPos(p.getX(), y, p.getZ()))) {
				return true;
			}
		}
		return false;
	}
}
