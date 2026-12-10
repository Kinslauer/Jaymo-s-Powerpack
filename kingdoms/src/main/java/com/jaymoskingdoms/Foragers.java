package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The farmstead forager's own work (Andy's picks f1 and f2, 2026-12-10). Homesteads gives the trade ("forager") and its
 * Forager Bench; the work is ours.
 * <ul>
 * <li><b>The basket round</b> (f1): of a morning they walk the woods and meadows near home with a basket, taking flowers,
 * ripe berries, mushrooms, vines and glow lichen. They never take a whole patch: a flower, a mushroom, a vine or a lichen is
 * taken only where {@link #PATCH_LEAVE} more of it grow close by; berries are picked and the bush left.</li>
 * <li><b>Sowing</b> (f2): on the way home they sow flowers from the basket, or bone meal, on bare grass near home.</li>
 * <li><b>The bench</b> (f2): dyes are TownWork's; here, bouquets ({@link #BOUQUET_FLOWERS} small flowers, MCA's bouquet)
 * and potted flowers (a flower pot from the chests with a flower in it) are made for townsfolk to buy as gifts
 * ({@link #giftFor}). A potted flower given is set out by the door of the one it's for ({@link #setOut}).</li>
 * <li><b>The dyer</b> (f2): at market their dyes go first to the town's dyer or tailor, who pays from their own purse
 * ({@link #dyer}); with none about, the storehouse takes them as before.</li>
 * </ul>
 */
final class Foragers {
	static final int RANGE = 40, PICKS = 8, PATCH_LEAVE = 2, PATCH_RADIUS = 4, SOW_MOST = 2;
	static final long FROM = 1500L, TO = 6000L;
	static final double REACH = 3.0;
	static final int BOUQUET_FLOWERS = 5, BENCH_KEEP = 4;
	/** What a townsperson pays for a bouquet or a potted flower (thousandths of an emerald). */
	static final long GIFT_PRICE = 300L;
	static final int EVERY = 40;
	static final String POTTED = "jaymoskingdoms_potted";
	private static final Identifier BOUQUET = Identifier.fromNamespaceAndPath("mca", "bouquet");

	/** Day of the last basket round, by forager. */
	private static final Map<UUID, Long> DONE = new HashMap<>();

	private Foragers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Foragers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DONE.clear());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		if (t < FROM || t >= TO) {
			return;
		}
		long day = Festivals.day(level);
		for (Steadings.Steading s : Steadings.all()) {
			for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
				if (HomesteadTrades.of(v) != HomesteadTrades.FORAGER || DONE.getOrDefault(v.getUUID(), -1L) == day || !SteadingRounds.free(v)) {
					continue;
				}
				DONE.put(v.getUUID(), day);
				round(level, s, v);
			}
		}
	}

	// ---- the basket round (f1) and sowing (f2) ---------------------------------------------------------------------------

	private static void round(ServerLevel level, Steadings.Steading s, Villager v) {
		BlockPos home = SteadingRounds.home(level, s, v);
		RandomSource random = level.getRandom();
		List<BlockPos> picks = new ArrayList<>();
		for (int tries = 0; tries < 160 && picks.size() < PICKS; tries++) {
			BlockPos column = home.offset(random.nextInt(RANGE * 2 + 1) - RANGE, 0, random.nextInt(RANGE * 2 + 1) - RANGE);
			if (column.distSqr(home) < 64 || !Loaded.made(level, column)) {
				continue;
			}
			int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
			for (int y = surface + 6; y >= surface - 3; y--) {
				BlockPos p = new BlockPos(column.getX(), y, column.getZ());
				if (pickable(level, p) && SteadingRounds.wild(level, p) && picks.stream().noneMatch(o -> o.closerThan(p, 3))) {
					picks.add(p);
					break;
				}
			}
		}
		List<BlockPos> todo = new ArrayList<>(Beekeepers.route(home, picks));
		// (f2) and bare grass near home to sow on the way back
		for (int i = 0; i < SOW_MOST; i++) {
			BlockPos grass = Beekeepers.grassNear(level, home, 12);
			if (grass != null && grass.distSqr(home) >= 16) {
				todo.add(grass);
			}
		}
		Item basket = HomesteadTrades.FORAGER.tool();
		SteadingRounds.start(level, v, s, "basket", todo, home, REACH, basket, (lvl, who, r, at) -> {
			if (lvl.getBlockState(at).is(Blocks.GRASS_BLOCK)) {
				sow(lvl, r, at);
			} else {
				pick(lvl, r, at);
			}
		});
	}

	/** Something they'd take at {@code p}: a flower, mushroom, vine or lichen with a patch to spare, or ripe berries. */
	private static boolean pickable(ServerLevel level, BlockPos p) {
		BlockState state = level.getBlockState(p);
		if (state.getBlock() instanceof SweetBerryBushBlock) {
			return state.getValue(SweetBerryBushBlock.AGE) >= 2;
		}
		if (CaveVines.hasGlowBerries(state)) {
			return true;
		}
		if (state.is(BlockTags.SMALL_FLOWERS) || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM) || state.is(Blocks.VINE)
			|| state.is(Blocks.GLOW_LICHEN)) {
			return patch(level, p, state.getBlock()) > PATCH_LEAVE;
		}
		return false;
	}

	/** How many of {@code block} grow within {@link #PATCH_RADIUS} of {@code p}, itself included. */
	private static int patch(ServerLevel level, BlockPos p, Block block) {
		int n = 0;
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-PATCH_RADIUS, -2, -PATCH_RADIUS), p.offset(PATCH_RADIUS, 2, PATCH_RADIUS))) {
			if (level.getBlockState(q).is(block)) {
				n++;
			}
		}
		return n;
	}

	/** Taken into the basket: the plant itself, or its berries with the bush left. */
	private static void pick(ServerLevel level, SteadingRounds.Round r, BlockPos at) {
		if (!pickable(level, at)) {
			return;
		}
		BlockState state = level.getBlockState(at);
		if (state.getBlock() instanceof SweetBerryBushBlock) {
			level.setBlock(at, state.setValue(SweetBerryBushBlock.AGE, 1), Block.UPDATE_CLIENTS);
			level.playSound(null, at, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 1.0F);
			r.bag.add(new ItemStack(Items.SWEET_BERRIES, 2));
			return;
		}
		if (CaveVines.hasGlowBerries(state)) {
			level.setBlock(at, state.setValue(CaveVines.BERRIES, false), Block.UPDATE_CLIENTS);
			level.playSound(null, at, SoundEvents.CAVE_VINES_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 1.0F);
			r.bag.add(new ItemStack(Items.GLOW_BERRIES));
			return;
		}
		Item item = state.getBlock().asItem();
		level.destroyBlock(at, false, r.walker);
		if (item != Items.AIR) {
			r.bag.add(new ItemStack(item));
		}
	}

	/** (f2) A flower from the basket (or the chests) sown on bare grass, or bone meal on it. */
	private static void sow(ServerLevel level, SteadingRounds.Round r, BlockPos grass) {
		if (!level.getBlockState(grass.above()).isAir()) {
			return;
		}
		for (ItemStack stack : r.bag) {
			if (!stack.isEmpty() && HomesteadTrades.block(stack, BlockTags.SMALL_FLOWERS) && stack.getItem() instanceof BlockItem bi
				&& bi.getBlock().defaultBlockState().canSurvive(level, grass.above())) {
				level.setBlock(grass.above(), bi.getBlock().defaultBlockState(), Block.UPDATE_ALL);
				level.playSound(null, grass, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
				stack.shrink(1);
				return;
			}
		}
		Steadings.Steading s = Steadings.get(r.steading);
		if (s != null && Storage.loaded(level, s.faction()) && !Storage.take(level, s.faction(), Items.BONE_MEAL, 1).isEmpty()) {
			Beekeepers.boneMeal(level, grass);
		}
	}

	// ---- the bench: bouquets and potted flowers (f2) ------------------------------------------------------------------------

	private static @Nullable Item bouquet() {
		return BuiltInRegistries.ITEM.getOptional(BOUQUET).orElse(null);
	}

	/** A bouquet, or a potted flower made at the bench: what townsfolk buy as gifts, and the forager's make for market. */
	static boolean flowerGift(ItemStack s) {
		Item b = bouquet();
		return b != null && s.is(b) || potted(s) != null;
	}

	/** The flower in a potted flower made at the bench, or null if {@code s} isn't one. */
	static @Nullable Block potted(ItemStack s) {
		if (!s.is(Items.FLOWER_POT)) {
			return null;
		}
		CustomData data = s.get(DataComponents.CUSTOM_DATA);
		String id = data == null ? null : data.copyTag().getString(POTTED).orElse(null);
		return id == null ? null : BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElse(null);
	}

	/** A flower pot with {@code flower} in it, named for it. */
	static ItemStack pot(Block flower) {
		ItemStack s = new ItemStack(Items.FLOWER_POT);
		CustomData.update(DataComponents.CUSTOM_DATA, s, tag -> tag.putString(POTTED, BuiltInRegistries.BLOCK.getKey(flower).toString()));
		s.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.potted_flower", flower.getName()));
		return s;
	}

	/**
	 * (TownWork, f2) At the Forager Bench: a bouquet from {@link #BOUQUET_FLOWERS} small flowers, or a flower potted in a pot
	 * from the chests, while there are fewer than {@link #BENCH_KEEP} of each put by. False if neither could be made.
	 */
	static boolean bench(ServerLevel level, @Nullable Faction f, BlockPos site) {
		if (f == null || !Storage.loaded(level, f)) {
			return false;
		}
		Item b = bouquet();
		boolean pot = level.getRandom().nextBoolean();
		for (int attempt = 0; attempt < 2; attempt++, pot = !pot) {
			if (pot && Storage.count(level, f, s -> potted(s) != null) < BENCH_KEEP && Storage.count(level, f, s -> s.is(Items.FLOWER_POT) && potted(s) == null) > 0
				&& Storage.count(level, f, s -> HomesteadTrades.block(s, BlockTags.SMALL_FLOWERS)) > 0) {
				ItemStack flower = Storage.take(level, f, s -> HomesteadTrades.block(s, BlockTags.SMALL_FLOWERS), 1);
				Block block = flower.getItem() instanceof BlockItem bi ? bi.getBlock() : null;
				if (block == null || pottedBlock(block) == null) {
					Storage.put(level, f, flower);
					continue;
				}
				Storage.take(level, f, s -> s.is(Items.FLOWER_POT) && potted(s) == null, 1);
				made(level, f, site, pot(block));
				return true;
			}
			if (!pot && b != null && Storage.count(level, f, b) < BENCH_KEEP
				&& Storage.count(level, f, s -> HomesteadTrades.block(s, BlockTags.SMALL_FLOWERS)) >= BOUQUET_FLOWERS) {
				int got = 0;
				while (got < BOUQUET_FLOWERS) {
					ItemStack some = Storage.take(level, f, s -> HomesteadTrades.block(s, BlockTags.SMALL_FLOWERS), BOUQUET_FLOWERS - got);
					if (some.isEmpty()) {
						break;
					}
					got += some.getCount();
				}
				made(level, f, site, new ItemStack(b));
				return true;
			}
		}
		return false;
	}

	private static void made(ServerLevel level, Faction f, BlockPos site, ItemStack stack) {
		ItemStack left = Storage.put(level, f, stack);
		if (!left.isEmpty()) {
			Block.popResource(level, site.above(), left);
		}
		level.playSound(null, site, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
	}

	/** The flower-pot block holding {@code flower}, or null if there's none. */
	private static @Nullable Block pottedBlock(Block flower) {
		for (Block b : BuiltInRegistries.BLOCK) {
			if (b instanceof FlowerPotBlock pot && pot.getPotted() == flower) {
				return b;
			}
		}
		return null;
	}

	/**
	 * (Routines' GIFT) Something {@code v} buys from the town's stores to take a friend: a bouquet or a potted flower, paid
	 * for from their purse into the treasury; empty if there's none put by or they can't pay.
	 */
	static ItemStack giftFor(ServerLevel level, Faction f, Villager v) {
		if (!Storage.loaded(level, f) || NpcPockets.purse(level, v) < GIFT_PRICE || Storage.count(level, f, Foragers::flowerGift) == 0) {
			return ItemStack.EMPTY;
		}
		ItemStack got = Storage.take(level, f, Foragers::flowerGift, 1);
		if (got.isEmpty()) {
			return got;
		}
		long paid = NpcPockets.take(level, v, GIFT_PRICE).value();
		long whole = paid / com.jaymoskingdoms.money.Money.UNIT;
		if (whole > 0 && f.id() > 0) {
			Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() + whole));
		}
		return got;
	}

	/** (HomeErrands) A potted flower given to {@code friend}: set out by their door. False if {@code gift} isn't one or there's no room. */
	static boolean setOut(ServerLevel level, Villager friend, ItemStack gift) {
		Block flower = potted(gift);
		Block pot = flower == null ? null : pottedBlock(flower);
		BlockPos door = pot == null ? null : HomeErrands.door(level, friend);
		if (door == null) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(door.offset(-2, -1, -2), door.offset(2, 1, 2))) {
			int dx = Math.abs(p.getX() - door.getX()), dz = Math.abs(p.getZ() - door.getZ());
			// (beside the doorway, never in it or on the step in front of it)
			if (dx + dz < 2 || dx == 0 || dz == 0 || !Loaded.made(level, p)) {
				continue;
			}
			if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
				&& level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(p)).isEmpty()) {
				level.setBlock(p.immutable(), pot.defaultBlockState(), Block.UPDATE_ALL);
				level.playSound(null, p, SoundEvents.DECORATED_POT_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
				return true;
			}
		}
		return false;
	}

	// ---- the dyer (f2) ------------------------------------------------------------------------------------------------------

	/** (SteadingTrips' market) The town's dyer or tailor about near {@code town}, to sell dyes to; null if none is. */
	static @Nullable Villager dyer(ServerLevel level, BlockPos town) {
		if (!level.isLoaded(town)) {
			return null;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, new AABB(town).inflate(Routines.WATCHED),
			o -> o.isAlive() && !o.isBaby() && (o.getVillagerData().profession().value() == Professions.DYER
				|| o.getVillagerData().profession().is(VillagerProfession.SHEPHERD)));
		return near.isEmpty() ? null : near.getFirst();
	}

	/** {@code stack} is dye (what goes to the dyer). */
	static boolean dye(ItemStack stack) {
		return stack.is(ItemTags.DYES);
	}
}
