package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.player.gear.Crude;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "work scenes should run everywhere, they shouldnt be working for no reason, everything should
 * realistically add to their stores, and the whole village working together only gets more wealth, more population, and
 * more prosperity". Every batch of work, in a realm or out of it, in any world, is real goods taken out of the town's
 * stores and made into better ones put back ({@link #working}); with nothing to work on, nobody works, and nothing is shown
 * ({@link WorkScenes}). The stores are the realm's own ({@link Storage}); a town of no realm's are the barrels and chests
 * near the workplace that no player put there.
 * <p>
 * What the work adds (the goods' worth after, less before: {@link Economy#worth}) is the town's prosperity: a realm takes a
 * share of it into its treasury ({@link #TAX_PERCENT}), and every {@link #SETTLER} of it brings a new villager, while there
 * is food put by for everyone ({@link #FOOD_EACH}) and a bed free. Nobody comes to a town under attack.
 */
final class TownWork {
	/** A batch that was made is worked at this long (ticks); with nothing to make, the stores are looked in again after this long. */
	static final long BATCH = 1200L, LOOK_AGAIN = 300L;
	/** A town of no realm: its stores this near the workplace, at most so many; a town is this wide (blocks). */
	static final int STORES_NEAR = 10, STORES_MOST = 6, TOWN = 64;
	/** The realm's share of what work adds. Worth is in milli: an emerald is {@link #EMERALD}. */
	static final int TAX_PERCENT = 25;
	static final long EMERALD = 1000L, SETTLER = 20L * EMERALD;
	/** A newcomer comes only with this much food put by for each who lives there, eats this much settling in, and needs a bed this near. */
	static final int FOOD_EACH = 3, FOOD_SETTLING = 8, BED = 48;
	/** Wool off a sheep, and the sheep this near the shepherd; crops a farmer keeps for sowing; water this near a fisher. */
	static final int WOOL_MOST = 3, SHEEP = 16, FARMER_KEEPS = 12, WATER = 10;

	/** Per town: what its work has added toward a newcomer, and (key {@code t<id>}) toward an emerald in the treasury, in milli. */
	static final AttachmentType<Map<String, Long>> ADDED = AttachmentRegistry.create(JaymosKingdoms.id("town_work"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** {@code n} of {@code in} (and {@code n2} of {@code in2}) made into {@code m} of {@code out}, keeping {@code keep} of {@code in} back; up to {@code times} a batch. */
	private record Make(Item in, int n, @Nullable Item in2, int n2, Item out, int m, int keep, int times) {
		static Make of(Item in, int n, Item out, int m, int times) {
			return new Make(in, n, null, 0, out, m, 0, times);
		}
	}

	private static final Make[] SMITH = {
		new Make(Items.RAW_IRON, 8, Items.COAL, 1, Items.IRON_INGOT, 8, 0, 1), new Make(Items.RAW_COPPER, 8, Items.COAL, 1, Items.COPPER_INGOT, 8, 0, 1),
		new Make(Items.RAW_GOLD, 8, Items.COAL, 1, Items.GOLD_INGOT, 8, 0, 1), new Make(Items.RAW_IRON, 8, Items.CHARCOAL, 1, Items.IRON_INGOT, 8, 0, 1),
		new Make(Items.RAW_COPPER, 8, Items.CHARCOAL, 1, Items.COPPER_INGOT, 8, 0, 1)};
	/** A smith with no ore forges something of the iron to spare. */
	private static final Make ARMORER = new Make(Items.IRON_INGOT, 5, null, 0, Items.IRON_HELMET, 1, 32, 1),
		TOOLSMITH = new Make(Items.IRON_INGOT, 3, Items.STICK, 2, Items.IRON_PICKAXE, 1, 32, 1),
		WEAPONSMITH = new Make(Items.IRON_INGOT, 2, Items.STICK, 1, Items.IRON_SWORD, 1, 32, 1);
	private static final Make[] BUTCHER = {Make.of(Items.BEEF, 1, Items.COOKED_BEEF, 1, 8), Make.of(Items.PORKCHOP, 1, Items.COOKED_PORKCHOP, 1, 8),
		Make.of(Items.MUTTON, 1, Items.COOKED_MUTTON, 1, 8), Make.of(Items.CHICKEN, 1, Items.COOKED_CHICKEN, 1, 8),
		Make.of(Items.RABBIT, 1, Items.COOKED_RABBIT, 1, 8), Make.of(Items.COD, 1, Items.COOKED_COD, 1, 8), Make.of(Items.SALMON, 1, Items.COOKED_SALMON, 1, 8)};
	private static final Make[] MASON = {new Make(Items.CLAY_BALL, 4, Items.COAL, 1, Items.BRICK, 4, 0, 1),
		new Make(Items.COBBLESTONE, 8, Items.COAL, 1, Items.STONE, 8, 128, 1), new Make(Items.STONE, 4, null, 0, Items.STONE_BRICKS, 4, 32, 2)};
	private static final Make[] FLETCHER = {new Make(Items.FLINT, 1, Items.FEATHER, 1, Items.ARROW, 4, 0, 2),
		new Make(Items.GRAVEL, 4, null, 0, Items.FLINT, 1, 0, 1)};
	private static final Make[] PAPER = {new Make(Items.PAPER, 3, Items.LEATHER, 1, Items.BOOK, 1, 0, 1), Make.of(Items.SUGAR_CANE, 3, Items.PAPER, 3, 2)};
	private static final Make[] LEATHER = {Make.of(Items.RABBIT_HIDE, 4, Items.LEATHER, 1, 2), new Make(Items.LEATHER, 4, null, 0, Items.LEATHER_BOOTS, 1, 8, 1)};
	private static final Make[] CLERIC = {Make.of(Items.GLASS, 3, Items.GLASS_BOTTLE, 3, 1), new Make(Items.SAND, 8, Items.COAL, 1, Items.GLASS, 8, 16, 1),
		Make.of(Items.BONE, 1, Items.BONE_MEAL, 3, 2)};
	private static final Make[] BAKE = {new Make(Items.WHEAT, 3, null, 0, Items.BREAD, 1, 12, 4)};
	private static final Make[] CHEF_WHEAT = {Make.of(Items.BEEF, 1, Items.COOKED_BEEF, 1, 4), Make.of(Items.PORKCHOP, 1, Items.COOKED_PORKCHOP, 1, 4),
		Make.of(Items.MUTTON, 1, Items.COOKED_MUTTON, 1, 4), Make.of(Items.CHICKEN, 1, Items.COOKED_CHICKEN, 1, 4),
		Make.of(Items.RABBIT, 1, Items.COOKED_RABBIT, 1, 4), Make.of(Items.COD, 1, Items.COOKED_COD, 1, 4), Make.of(Items.SALMON, 1, Items.COOKED_SALMON, 1, 4),
		Make.of(Items.POTATO, 1, Items.BAKED_POTATO, 1, 6), Make.of(Items.WHEAT, 3, Items.BREAD, 1, 4), Make.of(Items.KELP, 1, Items.DRIED_KELP, 1, 6)};
	private static Make @Nullable [] chefFlour;

	/**
	 * (Andy's mill picks b1, b2) What a cook makes: with Kitchen, bread from flour (three flour and water, two dough, two
	 * loaves), never straight from wheat; without it, from wheat as ever.
	 */
	private static Make[] chef() {
		Item flour = KitchenCompat.item("flour");
		if (flour == null) {
			return CHEF_WHEAT;
		}
		if (chefFlour == null) {
			Make[] made = CHEF_WHEAT.clone();
			for (int i = 0; i < made.length; i++) {
				if (made[i].in() == Items.WHEAT) {
					made[i] = Make.of(flour, 3, Items.BREAD, 2, 4);
				}
			}
			chefFlour = made;
		}
		return chefFlour;
	}

	/** (b1, b2) A farmer bakes the town's wheat into bread only without Kitchen; with it the wheat goes to the mill and the baker. */
	private static Make[] bake() {
		return KitchenCompat.item("flour") == null ? BAKE : new Make[0];
	}

	/** A trade another mod adds, that we know nothing of: the town's common work. */
	/** (Homesteads' trades) The Wood Work Log: logs cut to planks, planks to sticks. */
	private static final Make[] LUMBERJACK = {Make.of(Items.OAK_LOG, 1, Items.OAK_PLANKS, 4, 2), Make.of(Items.SPRUCE_LOG, 1, Items.SPRUCE_PLANKS, 4, 2),
		Make.of(Items.BIRCH_LOG, 1, Items.BIRCH_PLANKS, 4, 2), Make.of(Items.DARK_OAK_LOG, 1, Items.DARK_OAK_PLANKS, 4, 2),
		Make.of(Items.JUNGLE_LOG, 1, Items.JUNGLE_PLANKS, 4, 2), Make.of(Items.ACACIA_LOG, 1, Items.ACACIA_PLANKS, 4, 2),
		new Make(Items.OAK_PLANKS, 2, null, 0, Items.STICK, 4, 32, 1)};
	/** The Tanning Rack: rotten flesh and rabbit hides tanned to leather. */
	/** The Honey Bottling Station: honey bottled, comb and string made candles. */
	private static final Make[] BEEKEEPER = {new Make(Items.HONEY_BLOCK, 1, Items.GLASS_BOTTLE, 4, Items.HONEY_BOTTLE, 4, 0, 1),
		new Make(Items.HONEYCOMB, 1, Items.STRING, 1, Items.CANDLE, 1, 16, 2)};
	/** The Forager Bench: flowers ground to dyes, bones to meal for the beds. */
	private static final Make[] FORAGER = {Make.of(Items.DANDELION, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.YELLOW), 1, 4), Make.of(Items.POPPY, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.RED), 1, 4),
		Make.of(Items.CORNFLOWER, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.BLUE), 1, 4), Make.of(Items.LILY_OF_THE_VALLEY, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.WHITE), 1, 4),
		Make.of(Items.BLUE_ORCHID, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE), 1, 4), Make.of(Items.ALLIUM, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.MAGENTA), 1, 4),
		Make.of(Items.OXEYE_DAISY, 1, Items.DYE.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY), 1, 4), Make.of(Items.BONE, 1, Items.BONE_MEAL, 3, 2)};
	private static final Make[] ANY = {new Make(Items.GRAVEL, 4, null, 0, Items.FLINT, 1, 0, 1), Make.of(Items.BONE, 1, Items.BONE_MEAL, 3, 2),
		new Make(Items.SAND, 8, Items.COAL, 1, Items.GLASS, 8, 16, 1)};

	private static final class State {
		long next;
		boolean worked;
		/** What the batch was made of, and what it made (to be seen on the board and the stove), or null. */
		Item @Nullable [] dish;
	}

	/** What the batch being made now is of and makes ({@link #note}). */
	private static Item @Nullable [] noted;

	private static final Map<UUID, State> STATES = new HashMap<>();

	private TownWork() {
	}

	static void register() {
		java.util.Objects.requireNonNull(ADDED);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** {@code v} looked in the stores a moment ago and there was nothing to do: no point sending them to work. */
	static boolean nothingToDo(Villager v) {
		State s = STATES.get(v.getUUID());
		return s != null && !s.worked && v.level().getGameTime() < s.next;
	}

	/**
	 * {@code v}, at their workplace, is really working: a batch of their trade's goods has been made, and this is the time it
	 * takes. Makes the next when that's up. False with nothing to work on.
	 */
	static boolean working(ServerLevel level, Villager v, Holder<VillagerProfession> trade, BlockPos site) {
		return working(level, v, trade, site, false);
	}

	/** As {@link #working}, a cook at {@code kitchen}. */
	static boolean cooking(ServerLevel level, Villager v, BlockPos kitchen) {
		return working(level, v, v.getVillagerData().profession(), kitchen, true);
	}

	/** {@code in} was made into {@code out} in the batch being made. */
	static void note(Item in, Item out) {
		if (noted == null) {
			noted = new Item[] {in, out};
		}
	}

	/** What {@code v} is working on: the raw goods and what they become, or null if nobody said. */
	static Item @Nullable [] dish(Villager v) {
		State s = STATES.get(v.getUUID());
		return s == null ? null : s.dish;
	}

	private static boolean working(ServerLevel level, Villager v, Holder<VillagerProfession> trade, BlockPos site, boolean cook) {
		long now = level.getGameTime();
		State s = STATES.computeIfAbsent(v.getUUID(), id -> new State());
		if (now < s.next && s.next - now <= BATCH) {
			return s.worked;
		}
		noted = null;
		s.worked = batch(level, v, trade, site, cook);
		s.dish = noted;
		s.next = now + (s.worked ? FoodVariety.adjustBatch(v, BATCH) : LOOK_AGAIN);
		if (s.worked) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 2.1, v.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
			VillagerDiary.recordWork(level, v, s.dish);
		} else if (level.getRandom().nextInt(3) == 0) {
			ThoughtBubbles.show(level, v, ThoughtBubbles.MISSING_TOOL);
		}
		return s.worked;
	}

	static @Nullable Faction realm(ServerLevel level, BlockPos at) {
		Faction f = level == Factions.level(level.getServer()) ? Factions.around(level.getServer(), level, at, Economy.POPULATION_RANGE) : null;
		return f == null || f.fallen() ? null : f;
	}

	private static boolean batch(ServerLevel level, Villager v, Holder<VillagerProfession> trade, BlockPos site, boolean cook) {
		Faction f = realm(level, site);
		List<Container> stores;
		if (f != null) {
			if (!Storage.loaded(level, f)) {
				return false;
			}
			stores = Storage.containers(level, f);
		} else {
			stores = stores(level, site);
		}
		long before = worth(level.getServer(), stores);
		boolean made = cook ? f != null ? Meals.batch(level, f, level.getRandom()) : make(stores, chef())
			: f != null && Jobs.batch(level, f, v, trade) || craft(level, v, trade, site, stores, f);
		if (made) {
			added(level, f, site, worth(level.getServer(), stores) - before);
		}
		return made;
	}

	// ---- the stores ------------------------------------------------------------------------------------------------

	/** A town of no realm's stores about {@code site}: barrels and chests no player set down, not one whose find is still to be rolled. */
	private static List<Container> stores(ServerLevel level, BlockPos site) {
		List<Container> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(site.offset(-STORES_NEAR, -4, -STORES_NEAR), site.offset(STORES_NEAR, 4, STORES_NEAR))) {
			if (!Loaded.made(level, p)) {
				continue;
			}
			BlockState state = level.getBlockState(p);
			if ((state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ChestBlock) && !Placed.any(level, p)
				&& level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity box && box.getLootTable() == null) {
				out.add(box);
				if (out.size() >= STORES_MOST) {
					break;
				}
			}
			// (a Hearthstead pantry shelf is the house's larder, HearthFurniture)
			Container pantry = HearthFurniture.pantry(level, p.immutable(), state);
			if (pantry != null && !Placed.any(level, p)) {
				out.add(pantry);
				if (out.size() >= STORES_MOST) {
					break;
				}
			}
		}
		return out;
	}

	/** The town has nowhere to put anything: one who brings something in sets a barrel down by the workplace for it. */
	private static List<Container> storesFor(ServerLevel level, BlockPos site, List<Container> stores, @Nullable Faction f) {
		if (!stores.isEmpty() || f != null || Placed.any(level, site)) {
			return stores;
		}
		for (BlockPos p : BlockPos.betweenClosed(site.offset(-2, -1, -2), site.offset(2, 1, 2))) {
			BlockPos under = p.below();
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(under).isFaceSturdy(level, under, net.minecraft.core.Direction.UP)) {
				level.setBlockAndUpdate(p.immutable(), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, net.minecraft.core.Direction.UP));
				level.playSound(null, p, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
				return stores(level, site);
			}
		}
		return stores;
	}

	private static int count(List<Container> stores, Item item) {
		int n = 0;
		for (Container c : stores) {
			n += c.countItem(item);
		}
		return n;
	}

	private static void take(List<Container> stores, Item item, int n) {
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
				if (c.getItem(i).is(item)) {
					n -= c.removeItem(i, n).getCount();
					c.setChanged();
				}
			}
		}
	}

	/** Puts {@code stack} in; what didn't fit. */
	private static ItemStack put(List<Container> stores, ItemStack stack) {
		ItemStack left = stack.copy();
		for (int pass = 0; pass < 2; pass++) {
			for (Container c : stores) {
				for (int i = 0; i < c.getContainerSize() && !left.isEmpty(); i++) {
					ItemStack there = c.getItem(i);
					int n;
					if (pass == 0 && !there.isEmpty() && ItemStack.isSameItemSameComponents(there, left)) {
						n = Math.min(left.getCount(), Math.min(c.getMaxStackSize(there), there.getMaxStackSize()) - there.getCount());
						if (n > 0) {
							there.grow(n);
							left.shrink(n);
							c.setChanged();
						}
					} else if (pass == 1 && there.isEmpty() && c.canPlaceItem(i, left)) {
						c.setItem(i, left.split(Math.min(left.getCount(), left.getMaxStackSize())));
						c.setChanged();
					}
				}
			}
		}
		return left;
	}

	private static boolean room(List<Container> stores, Item item) {
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack there = c.getItem(i);
				if (there.isEmpty() && c.canPlaceItem(i, new ItemStack(item)) || there.is(item) && there.getCount() + 16 <= there.getMaxStackSize()) {
					return true;
				}
			}
		}
		return false;
	}

	private static long worth(MinecraftServer server, List<Container> stores) {
		long sum = 0L;
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack s = c.getItem(i);
				if (!s.isEmpty()) {
					sum += Economy.worth(server, s.getItem()) * s.getCount();
				}
			}
		}
		return sum;
	}

	private static int food(List<Container> stores) {
		int n = 0;
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				if (Storage.isFood(c.getItem(i))) {
					n += c.getItem(i).getCount();
				}
			}
		}
		return n;
	}

	// ---- the trades ------------------------------------------------------------------------------------------------

	/** Extra tool recipes a toolsmith can prioritize when standing stock orders call for them. */
	private static final Make[] TOOL_ORDERS = {
		new Make(Items.IRON_INGOT, 3, Items.STICK, 2, Items.IRON_AXE, 1, 8, 1),
		new Make(Items.IRON_INGOT, 3, Items.STICK, 2, Items.IRON_PICKAXE, 1, 8, 1),
		new Make(Items.IRON_INGOT, 2, Items.STICK, 2, Items.IRON_HOE, 1, 8, 1),
		new Make(Items.IRON_INGOT, 1, Items.STICK, 2, Items.IRON_SHOVEL, 1, 8, 1),
		new Make(Items.COBBLESTONE, 3, Items.STICK, 2, Items.STONE_AXE, 1, 32, 1),
		new Make(Items.COBBLESTONE, 3, Items.STICK, 2, Items.STONE_PICKAXE, 1, 32, 1),
		new Make(Items.COBBLESTONE, 2, Items.STICK, 2, Items.STONE_HOE, 1, 32, 1),
		new Make(Items.COBBLESTONE, 1, Items.STICK, 2, Items.STONE_SHOVEL, 1, 32, 1)};

	private static boolean craft(ServerLevel level, Villager v, Holder<VillagerProfession> trade, BlockPos site, List<Container> stores, @Nullable Faction f) {
		if (trade.is(VillagerProfession.FARMER)) {
			return harvest(v, storesFor(level, site, stores, f)) | makeOrdered(level, f, stores, bake());
		}
		if (trade.is(VillagerProfession.SHEPHERD)) {
			return shear(level, v, storesFor(level, site, stores, f));
		}
		String name = BuiltInRegistries.VILLAGER_PROFESSION.getKey(trade.value()).getPath();
		if (trade.is(VillagerProfession.FISHERMAN) || name.equals("oceanographer")) {
			return fish(level, v, storesFor(level, site, stores, f), f, site);
		}
		if (trade.is(VillagerProfession.ARMORER)) {
			return makeShortOnly(level, f, stores, ARMORER) || makeOrdered(level, f, stores, SMITH) || make(stores, ARMORER);
		}
		if (trade.is(VillagerProfession.TOOLSMITH)) {
			return makeShortOnly(level, f, stores, TOOL_ORDERS) || makeOrdered(level, f, stores, SMITH) || make(stores, TOOLSMITH);
		}
		if (trade.is(VillagerProfession.WEAPONSMITH)) {
			return makeShortOnly(level, f, stores, WEAPONSMITH) || makeOrdered(level, f, stores, SMITH) || make(stores, WEAPONSMITH);
		}
		if (trade.is(VillagerProfession.LIBRARIAN) || trade.is(VillagerProfession.CARTOGRAPHER)) {
			return makeOrdered(level, f, stores, PAPER);
		}
		// ((Andy's pick w2) Homesteads' five at their benches: wood cut, hides tanned, honey bottled, gravel sifted, dyes made)
		HomesteadTrades homestead = HomesteadTrades.of(trade);
		if (homestead != null) {
			return switch (homestead) {
				case LUMBERJACK -> makeOrdered(level, f, stores, LUMBERJACK);
				// ((t3) hides hang on the rack a day before they're leather: scraping while one hangs)
				case TRAPPER -> Trappers.tending(level, site);
				case BEEKEEPER -> makeOrdered(level, f, stores, BEEKEEPER);
				// ((p1) gravel through the sieve for flint, nuggets, now and then raw ore)
				case PROSPECTOR -> Prospectors.sift(level, f, site) || makeOrdered(level, f, stores, SMITH);
				// ((f2) dyes, and bouquets and potted flowers for townsfolk to give)
				case FORAGER -> level.getRandom().nextInt(3) == 0 ? Foragers.bench(level, f, site) || makeOrdered(level, f, stores, FORAGER)
					: makeOrdered(level, f, stores, FORAGER) || Foragers.bench(level, f, site);
			};
		}
		return makeOrdered(level, f, stores, trade.is(VillagerProfession.BUTCHER) ? BUTCHER : trade.is(VillagerProfession.MASON) ? MASON
			: trade.is(VillagerProfession.FLETCHER) ? FLETCHER : trade.is(VillagerProfession.LEATHERWORKER) ? LEATHER
			: trade.is(VillagerProfession.CLERIC) ? CLERIC : ANY);
	}

	/** Prioritizes recipes whose output is short of a standing stock order ({@link StockOrders}), then falls back to normal order. */
	private static boolean makeOrdered(ServerLevel level, @Nullable Faction f, List<Container> stores, Make... makes) {
		if (f != null && makeShortOnly(level, f, stores, makes)) {
			return true;
		}
		return make(stores, makes);
	}

	private static boolean makeShortOnly(ServerLevel level, @Nullable Faction f, List<Container> stores, Make... makes) {
		if (f == null) {
			return false;
		}
		for (Make m : makes) {
			if (StockOrders.shortfall(level, f, m.out()) > 0 && make(stores, m)) {
				return true;
			}
		}
		return false;
	}

	/** The first of {@code makes} the stores have the goods for, made. */
	private static boolean make(List<Container> stores, Make... makes) {
		for (Make m : makes) {
			int times = Math.min(m.times(), (count(stores, m.in()) - m.keep()) / m.n());
			if (m.in2() != null) {
				times = Math.min(times, count(stores, m.in2()) / m.n2());
			}
			if (times <= 0 || !room(stores, m.out())) {
				continue;
			}
			take(stores, m.in(), m.n() * times);
			if (m.in2() != null) {
				take(stores, m.in2(), m.n2() * times);
			}
			note(m.in(), m.out());
			for (int left = m.m() * times; left > 0;) {
				int n = Math.min(left, m.out().getDefaultMaxStackSize());
				// (a stone tool goes in as Jaymo's Powers' Tinkers one, Crude)
				put(stores, Crude.crude(m.out()) ? Crude.stack(m.out()) : new ItemStack(m.out(), n));
				left -= n;
			}
			return true;
		}
		return false;
	}

	/** What a farmer has cut, but for what they keep to sow. */
	private static boolean harvest(Villager v, List<Container> stores) {
		SimpleContainer bag = v.getInventory();
		boolean gave = false;
		for (Item crop : List.of(Items.WHEAT, Items.CARROT, Items.POTATO, Items.BEETROOT)) {
			int spare = bag.countItem(crop) - FARMER_KEEPS;
			for (int i = 0; i < bag.getContainerSize() && spare > 0; i++) {
				if (bag.getItem(i).is(crop)) {
					ItemStack part = bag.removeItem(i, spare);
					ItemStack left = put(stores, part);
					gave |= left.getCount() < part.getCount();
					spare -= part.getCount();
					if (!left.isEmpty()) {
						bag.addItem(left);
						spare = 0;
					}
				}
			}
		}
		return gave;
	}

	/** One sheep near the shepherd shorn (not a led or a named one, nor one in a player's pen), its wool into the stores. */
	private static boolean shear(ServerLevel level, Villager v, List<Container> stores) {
		for (Sheep sheep : level.getEntitiesOfClass(Sheep.class, v.getBoundingBox().inflate(SHEEP, 6.0, SHEEP),
			s -> s.readyForShearing() && !s.isLeashed() && !s.hasCustomName() && !ShutIn.playerBuilt(level, s.blockPosition()))) {
			Item wool = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(sheep.getColor().getName() + "_wool")).orElse(Items.STRING);
			if (!room(stores, wool)) {
				return false;
			}
			sheep.setSheared(true);
			level.playSound(null, sheep, SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 1.0F, 1.0F);
			put(stores, new ItemStack(wool, 1 + v.getRandom().nextInt(WOOL_MOST)));
			return true;
		}
		return false;
	}

	/** A fisher casts into open water near them (a real body of it: {@link OpenWater}); what they land goes into the stores as it's landed ({@link Anglers}). */
	private static boolean fish(ServerLevel level, Villager v, List<Container> stores, @Nullable Faction f, BlockPos site) {
		if (Anglers.angling(v)) {
			return true;
		}
		if (stores.isEmpty()) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(v.blockPosition().offset(-WATER, -4, -WATER), v.blockPosition().offset(WATER, 1, WATER))) {
			if (level.getFluidState(p).is(FluidTags.WATER) && level.getBlockState(p.above()).isAir() && OpenWater.fishable(level, p)) {
				return Anglers.cast(level, v, new Vec3(p.getX() + 0.5, p.getY() + 0.9, p.getZ() + 0.5), fish -> {
					put(f != null ? Storage.containers(level, f) : stores(level, site), fish);
					added(level, f, site, Economy.worth(level.getServer(), fish.getItem()) * fish.getCount());
				});
			}
		}
		return false;
	}

	/** How many meals (cooked food, bread, stew) are in the stores about {@code stove}; {@code raw}: and what could be cooked. */
	static int meals(ServerLevel level, BlockPos stove, boolean raw) {
		int n = 0;
		for (Container c : larderOf(level, stove)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack s = c.getItem(i);
				if (Storage.isFood(s) && (raw || !raw(s))) {
					n += s.getCount();
				}
			}
		}
		return n;
	}

	/** One meal out of the stores about {@code stove}, or empty. */
	static ItemStack serve(ServerLevel level, BlockPos stove) {
		for (Container c : larderOf(level, stove)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack s = c.getItem(i);
				if (Storage.isFood(s) && !raw(s)) {
					ItemStack one = c.removeItem(i, 1);
					c.setChanged();
					return one;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	private static List<Container> larderOf(ServerLevel level, BlockPos stove) {
		Faction f = realm(level, stove);
		return f == null ? stores(level, stove) : Storage.loaded(level, f) ? Storage.containers(level, f) : List.of();
	}

	/** Meat, fish and the like that goes through the kitchen first. */
	private static boolean raw(ItemStack s) {
		for (Make m : chef()) {
			if (s.is(m.in())) {
				return true;
			}
		}
		return s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO);
	}

	/** There's something a cook could cook in the stores about {@code stove}. */
	static boolean larder(ServerLevel level, BlockPos stove) {
		Faction f = realm(level, stove);
		List<Container> stores = f == null ? stores(level, stove) : Storage.containers(level, f);
		for (Make m : chef()) {
			if (count(stores, m.in()) >= m.n()) {
				return true;
			}
		}
		return false;
	}

	/** {@code stack} brought in to {@code site}'s stores: what didn't fit. Its worth is the town's. */
	static ItemStack bring(ServerLevel level, BlockPos site, ItemStack stack) {
		Faction f = realm(level, site);
		ItemStack left = put(f != null ? Storage.containers(level, f) : storesFor(level, site, stores(level, site), null), stack);
		added(level, f, site, Economy.worth(level.getServer(), stack.getItem()) * (stack.getCount() - left.getCount()));
		// (there's meat now: no waiting to look again)
		STATES.values().removeIf(s -> !s.worked);
		return left;
	}

	// ---- what comes of it --------------------------------------------------------------------------------------------

	/** {@code milli} of worth was added by work at {@code site}: the realm's share, and the town's way to its next newcomer. */
	static void added(ServerLevel level, @Nullable Faction f, BlockPos site, long milli) {
		if (milli <= 0L) {
			return;
		}
		Map<String, Long> all = new HashMap<>(level.getAttachedOrElse(ADDED, Map.of()));
		if (f != null) {
			String taxes = "t" + f.id();
			long due = all.getOrDefault(taxes, 0L) + milli * TAX_PERCENT / 100L;
			if (due >= EMERALD) {
				long paid = due / EMERALD;
				Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() + paid));
			}
			all.put(taxes, due % EMERALD);
		}
		String town = f != null ? "f" + f.id() : Math.floorDiv(site.getX(), TOWN) + "," + Math.floorDiv(site.getZ(), TOWN);
		long sum = Math.min(SETTLER * 3L, all.getOrDefault(town, 0L) + milli);
		if (sum >= SETTLER && settle(level, f, f != null ? f.seat() : site)) {
			sum -= SETTLER;
		}
		all.put(town, sum);
		level.setAttached(ADDED, Map.copyOf(all));
	}

	/** Word of a town doing well brings someone to live there, if there's food for them and a bed; whether one came. */
	private static boolean settle(ServerLevel level, @Nullable Faction f, BlockPos middle) {
		MinecraftServer server = level.getServer();
		if (f != null && (f.type() == FactionType.BARBARIAN || Economy.underAttack(server, f))) {
			return false;
		}
		List<Container> stores = f != null ? Storage.containers(level, f) : stores(level, middle);
		int people = level.getEntitiesOfClass(Villager.class, new AABB(middle).inflate(TOWN), v -> v.isAlive() && !Visitors.is(v) && !Envoys.is(v)).size();
		if (food(stores) < people * FOOD_EACH + FOOD_SETTLING || f != null && !Economy.hasFood(level, f)) {
			return false;
		}
		Optional<BlockPos> bed = freeBed(level, middle);
		if (bed.isEmpty()) {
			return false;
		}
		BlockPos at = Construction.standable(level, bed.get(), 2);
		Villager v = McaCompat.newVillager(level, Vec3.atBottomCenterOf(at));
		if (v == null) {
			return false;
		}
		v.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		v.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		v.setPersistenceRequired();
		level.addFreshEntity(v);
		// (its chunk and the ones round it, which this looks over, are loaded: freeBed picked it so)
		if (level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, p) -> p.equals(bed.get()), bed.get(), 1).isPresent()) {
			v.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed.get()));
		}
		int eaten = FOOD_SETTLING;
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize() && eaten > 0; i++) {
				if (Storage.isFood(c.getItem(i))) {
					eaten -= c.removeItem(i, eaten).getCount();
					c.setChanged();
				}
			}
		}
		JaymosKingdoms.LOGGER.info("{} has drawn a new villager ({} live there)", f != null ? f.name() : "the town at " + middle.toShortString(), people + 1);
		return true;
	}

	/**
	 * The nearest bed within {@link #BED} of {@code middle} that nobody's taken, read only from chunks that are made and
	 * loaded, with the chunks round them loaded too. This runs from villagers' work, often round a realm's seat far from
	 * anyone; a PoiManager search over the whole square reads the beds of every chunk not loaded from disk and waits for
	 * them on the server thread, which ran past the watchdog on the Deck while land was being made. A bed in land not
	 * loaded is missed; the next work done there tries again.
	 */
	private static Optional<BlockPos> freeBed(ServerLevel level, BlockPos middle) {
		PoiManager pois = level.getPoiManager();
		BlockPos best = null;
		double bestDist = (double)BED * BED;
		for (int cx = (middle.getX() - BED) >> 4; cx <= (middle.getX() + BED) >> 4; cx++) {
			for (int cz = (middle.getZ() - BED) >> 4; cz <= (middle.getZ() + BED) >> 4; cz++) {
				// (the chunk and the ring round it: taking the bed after looks over the chunks next to it as well)
				if (!loadedAround(level, cx, cz)) {
					continue;
				}
				for (BlockPos p : pois.getInChunk(type -> type.is(PoiTypes.HOME), new ChunkPos(cx, cz), PoiManager.Occupancy.HAS_SPACE)
					.map(r -> r.getPos()).toList()) {
					double d = p.distSqr(middle);
					if (d <= bestDist) {
						best = p;
						bestDist = d;
					}
				}
			}
		}
		return Optional.ofNullable(best);
	}

	/** The chunk at {@code cx, cz} and the eight round it are made and loaded. */
	private static boolean loadedAround(ServerLevel level, int cx, int cz) {
		for (int x = cx - 1; x <= cx + 1; x++) {
			for (int z = cz - 1; z <= cz + 1; z++) {
				if (level.getChunkSource().getChunkNow(x, z) == null) {
					return false;
				}
			}
		}
		return true;
	}
}
