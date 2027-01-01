package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Once a day, every faction's people put <b>real items</b> into its storage: building materials from its land (logs
 * where it's wooded, cobblestone and stone where it isn't; never dirt) and food from its farms and herds (bread, wheat,
 * vegetables, apples, and since 0.5.1 raw meat of each kind of livestock about the seat), scaled by how many work (its
 * villagers and folk); and a realm taxes emeralds into its treasury (a fiefdom sends a share of them to its overlord).
 * Villages produce less, camps much less (they live on loot). A faction whose storehouse isn't loaded at day's turn
 * catches up when it is (up to {@link #MAX_CATCH_UP} days). Since 0.5.2 this is only what nobody gathers by hand: a
 * settlement with a woodcutter gets no logs this way, one with a miner no rock, one with a farmer half the food. Its land is surveyed (villagers, crops, woodland) whenever
 * it produces with its seat loaded; otherwise the last survey stands.
 */
public final class Production {
	/** How often it's looked at (ticks). */
	static final int CHECK_TICKS = 200;
	/** A day, in clock ticks. */
	public static final long DAY_TICKS = 24000L;
	/** The most missed days made up at once. */
	static final int MAX_CATCH_UP = 3;
	/** Labour a day: a base, plus per villager and per folk. */
	static final int LABOUR_BASE = 4, LABOUR_PER_VILLAGER = 2, LABOUR_PER_FOLK = 1;
	/** Materials (items) per unit of labour, and the most in a day. */
	static final int MATERIALS_PER_LABOUR = 2, MATERIALS_MOST = 192;
	/** Of the rock: one part in this many comes as smooth stone (the rest cobblestone). */
	static final int STONE_ONE_IN = 4;
	/** Food a day: a base, per villager, and one per this many crop blocks; the most in a day. */
	static final int FOOD_BASE = 2, FOOD_PER_VILLAGER = 1, CROPS_PER_FOOD = 4, FOOD_MOST = 128;
	/** Production by type, in percent. */
	static final int SHARE_KINGDOM = 100, SHARE_FIEFDOM = 80, SHARE_VILLAGE = 60, SHARE_CAMP = 30;
	/** Taxes (emeralds a day, realms only): a base, one per this many villagers, one per sworn member. */
	static final int TAX_BASE = 2, VILLAGERS_PER_TAX = 2, TAX_PER_MEMBER = 1;
	/** The share (percent) of a fiefdom's taxes that goes to its overlord. */
	static final int TRIBUTE_PERCENT = 30;
	/** A fiefdom costs its overlord this many emeralds a day for every this many folk (villagers and staff) in it. */
	static final int UPKEEP_FOLK = 4;
	/** The survey: villagers counted, and crops sought, this far round the seat; woodland sampled this far, this often. */
	static final int SURVEY_RANGE = 64, FARM_RANGE = 48, LAND_RANGE = 96, LAND_STEP = 6;
	/** Woodland's share (percent) is kept within these, so there's always some of each. */
	static final int FOREST_LEAST = 10, FOREST_MOST = 90;
	/** A wooded sample counts this many times over (a canopy from above hides the open ground between trees). */
	static final int FOREST_WEIGHT = 3;

	private Production() {
	}

	/** The day it is (the Overworld's clock: sleeping through the night moves it on). */
	public static long day(MinecraftServer server) {
		return Factions.level(server).getOverworldClockTime() / DAY_TICKS;
	}

	static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % CHECK_TICKS != 0) {
			return;
		}
		long today = day(server);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.holdings().storage().isEmpty()) {
				continue;
			}
			long last = f.holdings().lastDay();
			if (last < 0 || last > today) {
				// (a new storehouse, or the clock set back: start counting from today)
				Factions.update(server, f.id(), x -> x.withHoldings(x.holdings().withLastDay(today)));
				continue;
			}
			if (last == today || !Storage.loaded(level, f)) {
				continue;
			}
			int days = (int)Math.min(MAX_CATCH_UP, today - last);
			produce(level, f, days);
			Factions.update(server, f.id(), x -> x.withHoldings(x.holdings().withLastDay(today)));
		}
	}

	/** {@code days}' production for {@code faction}, into its storage (and treasury). Surveys its land first if it can. */
	public static void produce(ServerLevel level, Faction faction, int days) {
		// (the Solmeri sitting over it take their share of all of it)
		SolmereConquests.taxing(level, faction.id());
		try {
			make(level, faction, days);
		} finally {
			SolmereConquests.taxing(level, -1);
		}
	}

	private static void make(ServerLevel level, Faction faction, int days) {
		MinecraftServer server = level.getServer();
		Faction f = survey(level, faction);
		RandomSource random = level.getRandom();
		int share = switch (f.type()) {
			case KINGDOM -> SHARE_KINGDOM;
			case FIEFDOM -> SHARE_FIEFDOM;
			case VILLAGE -> SHARE_VILLAGE;
			case BARBARIAN -> SHARE_CAMP;
		};
		Faction.Holdings h = f.holdings();
		int labour = LABOUR_BASE + h.population() * LABOUR_PER_VILLAGER + h.staff() * LABOUR_PER_FOLK;
		// (0.5.12) its ruler's temper: a noble gives his buildings more, a tyrant less
		int materials = Focus.materials(server, f, Tempers.materials(f, Math.min(MATERIALS_MOST, labour * MATERIALS_PER_LABOUR) * share / 100 * days));
		// (0.5.2) what its own gatherers bring in by hand isn't counted twice: no logs with a woodcutter, no rock with a
		// miner, half the food with a farmer
		// (a forestry fiefdom fells besides what its woodcutters bring in, and all its materials are timber)
		int forest = Focus.forest(server, f, h.forest());
		int logs = h.count(Folk.WOODCUTTER) > 0 && !Focus.fells(server, f) ? 0 : materials * forest / 100;
		// (0.5.14) a mining fiefdom quarries besides what its miners dig
		int rock = h.count(Folk.MINER) > 0 && Focus.of(server, f) != Focus.Kind.MINING ? 0 : materials - materials * forest / 100;
		int stone = rock / STONE_ONE_IN;
		int food = Focus.food(server, f, Math.min(Focus.foodMost(server, f, FOOD_MOST), FOOD_BASE + h.population() * FOOD_PER_VILLAGER + h.farms() / CROPS_PER_FOOD)) * share / 100 * days
			/ (h.count(Folk.FARMER) > 0 ? 2 : 1);
		food = Tempers.food(f, food);
		int lost = 0;
		lost += Storage.put(level, f, logItem(level, f), logs);
		lost += Storage.put(level, f, Items.COBBLESTONE, rock - stone);
		lost += Storage.put(level, f, Items.STONE, stone);
		lost += Focus.ores(level, f, rock);
		// food: bread mostly, then what the fields grow, and meat from the herds kept round the seat (0.5.1)
		List<Item> crops = new ArrayList<>(List.of(Items.BREAD, Items.BREAD, Items.WHEAT, Items.CARROT, Items.POTATO, Items.BEETROOT, Items.APPLE));
		crops.addAll(meat(level, f));
		int[] counts = new int[crops.size()];
		for (int i = 0; i < food; i++) {
			counts[random.nextInt(crops.size())]++;
		}
		for (int i = 0; i < crops.size(); i++) {
			lost += Storage.put(level, f, crops.get(i), counts[i]);
		}
		long taxes = 0;
		if (f.type().isRealm()) {
			taxes = Tempers.taxes(f, (long)(TAX_BASE + h.population() / VILLAGERS_PER_TAX + f.members().size() * TAX_PER_MEMBER) * days);
			// (0.7.221) less, where its ruler has cut them to keep his people (Reforms)
			taxes = Reforms.taxes(level.getServer(), f, taxes);
			taxes += Tempers.tithe(level, f, days);
			taxes = SolmereConquests.taxes(server, f, taxes);
			long tribute = f.type() == FactionType.FIEFDOM && f.overlord() >= 0 ? taxes * TRIBUTE_PERCENT / 100 : 0;
			// (0.7.490) and some of what it keeps comes in as coin, in the settlement's own currency, to the storehouse its
			// wages are paid from: that share is put there instead of in the treasury (only what fits, at what it is worth)
			long coined = 0L;
			Currency money = Currencies.of(server, f);
			long coins = (taxes - tribute) * Currencies.TAX_COIN_PERCENT / 100;
			// (0.7.490) only up to the town's wage reserve: coin already in the storehouse counts against it, and the rest of
			// the share stays in the treasury, so coin never piles up and crowds out goods (and wealth isn't lost to it)
			long room = Math.max(0L, Currencies.TAX_COIN_RESERVE * 1000L - Currencies.stored(level, f));
			int n = (int)Math.min(Integer.MAX_VALUE, Math.min(coins * 1000L, room) / money.base);
			if (n > 0) {
				int left = Storage.put(level, f, money.item(), n);
				lost += left;
				// (rounded up: never more coin than the worth taken out of the treasury)
				coined = Math.min(coins, ((n - left) * (long)money.base + 999L) / 1000L);
			}
			long kept = Math.max(0L, taxes - tribute - coined);
			Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() + kept));
			if (tribute > 0) {
				Factions.update(server, f.overlord(), x -> x.withTreasury(x.treasury() + tribute));
			}
			if (f.type() == FactionType.FIEFDOM && f.overlord() >= 0) {
				// its overlord keeps it up: a day's upkeep for its folk, from his treasury, never below nothing
				long upkeep = (long)(h.population() + h.staff()) / UPKEEP_FOLK * days;
				if (upkeep > 0) {
					Factions.update(server, f.overlord(), x -> x.withTreasury(Math.max(0L, x.treasury() - upkeep)));
				}
			}
		}
		// (0.7.490) a haven's works make their goods besides
		HavenGrowth.produce(level, f, days);
		// and VillagersPlus' miner's houses their mines' stone and ore
		VpBuildings.produce(level, f, days);
		JaymosKingdoms.LOGGER.debug("{} produced {} logs, {} rock, {} food, {} emeralds ({} days; {} lost for want of room)", f.name(), logs, rock, food,
			taxes, days, lost);
	}

	/** The raw meat its herds give: one entry per kind of livestock grazing round its seat (none if it isn't loaded). */
	static List<Item> meat(ServerLevel level, Faction faction) {
		List<Item> out = new ArrayList<>();
		BlockPos seat = faction.seat();
		if (!level.isPositionEntityTicking(seat)) {
			return out;
		}
		AABB round = new AABB(seat).inflate(SURVEY_RANGE);
		if (!level.getEntitiesOfClass(AbstractCow.class, round, a -> a.isAlive() && !a.isBaby()).isEmpty()) {
			out.add(Items.BEEF);
		}
		if (!level.getEntitiesOfClass(Pig.class, round, a -> a.isAlive() && !a.isBaby()).isEmpty()) {
			out.add(Items.PORKCHOP);
		}
		if (!level.getEntitiesOfClass(Sheep.class, round, a -> a.isAlive() && !a.isBaby()).isEmpty()) {
			out.add(Items.MUTTON);
		}
		if (!level.getEntitiesOfClass(Chicken.class, round, a -> a.isAlive() && !a.isBaby()).isEmpty()) {
			out.add(Items.CHICKEN);
		}
		return out;
	}

	/** The log its people cut: its palette's (oak on the plains, spruce in the taiga, ...). */
	public static Item logItem(ServerLevel level, Faction faction) {
		return Palette.at(level, faction.seat()).log().getBlock().asItem();
	}

	/**
	 * Counts its villagers, its crops and its woodland, if its seat is loaded (otherwise the last survey stands), and
	 * stores what it found. Returns the faction as stored.
	 */
	public static Faction survey(ServerLevel level, Faction faction) {
		BlockPos seat = faction.seat();
		if (!level.isPositionEntityTicking(seat)) {
			return faction;
		}
		List<Villager> villagers = level.getEntitiesOfClass(Villager.class, new AABB(seat).inflate(SURVEY_RANGE), v -> v.isAlive() && !Visitors.is(v));
		int farms = 0;
		for (int dx = -FARM_RANGE; dx <= FARM_RANGE; dx++) {
			for (int dz = -FARM_RANGE; dz <= FARM_RANGE; dz++) {
				BlockPos column = seat.offset(dx, 0, dz);
				if (!com.jaymoskingdoms.Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (level.getBlockState(top).getBlock() instanceof CropBlock) {
					farms++;
				}
			}
		}
		int wooded = 0, sampled = 0;
		for (int dx = -LAND_RANGE; dx <= LAND_RANGE; dx += LAND_STEP) {
			for (int dz = -LAND_RANGE; dz <= LAND_RANGE; dz += LAND_STEP) {
				BlockPos column = seat.offset(dx, 0, dz);
				if (!com.jaymoskingdoms.Loaded.made(level, column)) {
					continue;
				}
				BlockState top = level.getBlockState(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below());
				sampled++;
				if (top.is(BlockTags.LEAVES) || top.is(BlockTags.LOGS)) {
					wooded++;
				}
			}
		}
		int forest = sampled == 0 ? faction.holdings().forest()
			: Math.max(FOREST_LEAST, Math.min(FOREST_MOST, wooded * 100 * FOREST_WEIGHT / sampled));
		int population = villagers.size();
		int crops = farms;
		Faction stored = Factions.update(level.getServer(), faction.id(), x -> x.withHoldings(x.holdings().withSurvey(population, crops, forest)));
		if (stored != null) {
			// (0.7.221) a realm whose peasants have all left falls to ruin in time (Emigrants)
			Emigrants.surveyed(level, stored);
		}
		return stored == null ? faction : stored;
	}
}
