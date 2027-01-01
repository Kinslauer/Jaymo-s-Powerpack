package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Crude;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * What a villager's errand ({@link Routines}) looks like and leaves behind (Andy, 2026-12-09: "more concrete actions, visible
 * lives"; picks h1, h2, e1 to e7).
 * <ul>
 * <li>(h1) The thing for it in hand from the moment they set off: a hoe to the garden, a brush to the doorstep, a book to
 * the lectern, a basket to the market, wheat for the animals, a candle to the temple. Only ever into an empty hand, and only
 * what is still the errand's is taken back, so nothing of theirs is lost ({@link #hold}, {@link #letGo}).</li>
 * <li>(h2) The errand in their thought bubble, for one who knows them and is looking ({@link #bubble}).</li>
 * <li>(e2) The garden: weeds pulled from the beds, a crop brought on a stage, a ripe one cut into the storehouse and the
 * stalk left to grow again ({@link #garden}).</li>
 * <li>(e3) The market: something for the house bought from a stallholder (their own purse) or had from the stores, carried
 * home in hand and put in the chest by their bed ({@link #buy}, {@link #stow}).</li>
 * <li>(e4) Sweeping clears the step: snow, leaf litter, junk lying about, blood stains ({@link #sweep}).</li>
 * <li>(e5) The animals fed, wool off a sheep that's grown it, eggs and feathers picked up, a cow milked into a pail from the
 * stores, and a small pen brought into the mood for young once a day, on feed from the stores ({@link #animals}).</li>
 * <li>(e6) Housework: the stove's fuel topped up from the stores, a full composter emptied for bone meal, the house's
 * campfire lit at dusk, things left lying on the floor put in the chest, and an empty cauldron filled ({@link #housework},
 * {@link #tidy}, {@link #dry}).</li>
 * <li>(e7) What they read is on their mind for a day, and comes up when they talk ({@link #read}, {@link #readLine}).</li>
 * </ul>
 * Water fetched home (e1) is {@link WaterChores#fetchHome}, with the barrel kept outside the house ({@link RainBarrels#outside}).
 */
final class ErrandWork {
	/** Thought bubble icons for errands start here ({@link ThoughtBubbles}): this plus the errand's {@link Routines.Kind} ordinal. */
	static final byte ICON_BASE = 20;
	/** How often held props are looked over (ticks). */
	static final int EVERY = 20;
	/** Junk lying this long (ticks) is swept up; things on a floor this long are put away. */
	static final int JUNK_AGE = 1200, TIDY_AGE = 6000;
	/** How far round them a sweep reaches; a garden is tended; a house is kept (blocks from the bed). */
	static final int SWEEP_REACH = 2, GARDEN_REACH = 4, HOUSE_REACH = 6;
	/** A pen under this many of a kind (within {@link #PEN_REACH}) is brought on, once a day a realm and a kind. */
	static final int PEN_SMALL = 6;
	static final double PEN_REACH = 16.0;
	/** What a thing at the market costs (thousandths of an emerald). */
	static final long PRICE = 250L;
	/** Fuel put in a stove at once. */
	static final int FUEL = 4;
	/** What was read is talked of this many times, within this many days. */
	static final int READ_TELLS = 3;
	static final long READ_DAYS = 1L;
	/** Lines each family has (lang {@code errand.jaymoskingdoms.<family>.N}). */
	static final int LINES = 3;
	/** What is read when the book isn't a written one. */
	private static final String[] TOPICS = {"almanac", "herbal", "history", "prayers", "tales", "ledger"};

	private record Held(Villager who, Item item) {
	}

	private record Read(@Nullable String title, String topic, long day, int told) {
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final Map<UUID, Read> READ = new HashMap<>();
	/** Realm and kind of animal ({@code "3:minecraft:cow"}) to the day a pen of them was last brought on. */
	private static final Map<String, Long> BRED = new HashMap<>();
	/** Cow to the day it was last milked. */
	private static final Map<UUID, Long> MILKED = new HashMap<>();
	/** (e6) Stoves lit at dusk, to the game time they burn down by. */
	private static final Map<BlockPos, Long> LIT = new HashMap<>();
	/** (e6) How long a stove lit at dusk burns (ticks): into the night. */
	static final long BURNS = 4000L;

	private ErrandWork() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ErrandWork::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			READ.clear();
			BRED.clear();
			MILKED.clear();
			LIT.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Held h : new ArrayList<>(HELD.values())) {
			Villager v = h.who();
			if (v.isRemoved() || !v.isAlive()) {
				HELD.remove(v.getUUID());
			} else if (!Routines.busy(v)) {
				// (the errand's over, or was broken off: the thing for it put away)
				letGo(v);
			}
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		LIT.entrySet().removeIf(e -> {
			if (e.getValue() > now) {
				return false;
			}
			BlockPos pos = e.getKey();
			if (level.isLoaded(pos)) {
				BlockState st = level.getBlockState(pos);
				// (burnt down, unless something's been put in to cook since: then it's the stove's own to keep)
				if (st.hasProperty(AbstractFurnaceBlock.LIT) && st.getValue(AbstractFurnaceBlock.LIT)
					&& level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity stove && stove.getItem(0).isEmpty()) {
					level.setBlock(pos, st.setValue(AbstractFurnaceBlock.LIT, false), Block.UPDATE_ALL);
				}
			}
			return true;
		});
		if (server.getTickCount() % 24000 == 0) {
			long day = Factions.level(server).getGameTime() / 24000L;
			READ.values().removeIf(r -> day - r.day() > READ_DAYS);
			MILKED.values().removeIf(d -> day - d > 1);
			BRED.values().removeIf(d -> day - d > 1);
		}
	}

	// ---- in hand (h1) and in mind (h2) -----------------------------------------------------------------------------------

	/** (h1) What {@code kind} is done with, in hand from setting off; null for nothing. */
	static @Nullable Item prop(Routines.Kind kind) {
		return switch (kind) {
			case WATER -> Items.BUCKET;
			case GARDEN -> Items.WOODEN_HOE;
			case MARKET, SHOP -> Items.BUNDLE;
			case SWEEP -> Items.BRUSH;
			case READ -> Items.BOOK;
			case LUNCH -> Items.BREAD;
			case ANIMALS -> Items.WHEAT;
			case STONES -> Items.FLINT;
			case PRAY -> Items.CANDLE;
			case DRINK -> Items.GLASS_BOTTLE;
			case FIRE -> Items.STICK;
			case FIREWOOD -> Items.WOODEN_AXE;
			case VISIT -> Items.BREAD;
			case DUSK -> Items.TORCH;
			case HELP -> Items.BUNDLE;
			case QUERN -> Items.WHEAT;
			default -> null;
		};
	}

	/** (h2) What stands for {@code kind} in a thought bubble; null for none (a game, a step away from danger). */
	static @Nullable Item icon(Routines.Kind kind) {
		return switch (kind) {
			case WATER -> Items.WATER_BUCKET;
			case GARDEN -> Items.WOODEN_HOE;
			case MARKET -> Items.BUNDLE;
			case CHAT -> Items.WRITABLE_BOOK;
			case STROLL -> Items.LEATHER_BOOTS;
			case FIRE -> Items.CAMPFIRE;
			case HOME, SHUT -> Items.OAK_DOOR;
			case CHORES -> Items.BARREL;
			case READ -> Items.BOOK;
			case SWEEP -> Items.BRUSH;
			case LUNCH -> Items.BREAD;
			case SHOP -> Items.GOLD_NUGGET;
			case ANIMALS -> Items.WHEAT;
			case WATCH -> Items.SPYGLASS;
			case DANCE -> Items.NOTE_BLOCK;
			case STONES -> Items.FLINT;
			case DRINK -> Items.GLASS_BOTTLE;
			case FORAGE -> Items.SWEET_BERRIES;
			case PRAY -> Items.CANDLE;
			case CARRY -> Items.CHEST;
			case FIREWOOD -> Items.OAK_LOG;
			case WASH, HANG -> Items.CARPET.white();
			case GIFT -> Items.PAPER;
			case VISIT -> Items.POPPY;
			case MEND -> Items.OAK_FENCE;
			case DUSK -> Items.LANTERN;
			case HELP -> Items.BUNDLE;
			case QUERN -> Items.WHEAT;
			case PLAY, HIDE, TAGALONG, SHY -> null;
		};
	}

	/** (h2) The bubble for what {@code v} is about: its errand, or water being fetched; 0 for none. */
	static byte bubble(Villager v) {
		Routines.Kind kind = Routines.kindOf(v);
		if (kind == null && WaterChores.busy(v)) {
			kind = Routines.Kind.WATER;
		}
		return kind == null || icon(kind) == null ? 0 : (byte)(ICON_BASE + kind.ordinal());
	}

	/** (h2) The item an errand bubble shows, or null if {@code icon} isn't one. */
	static @Nullable Item iconItem(byte icon) {
		int i = icon - ICON_BASE;
		Routines.Kind[] kinds = Routines.Kind.values();
		return i < 0 || i >= kinds.length ? null : icon(kinds[i]);
	}

	/** (h1) {@code item} in {@code v}'s hand for an errand (null: only what the last one put there taken back). Never over their own. */
	static void hold(Villager v, @Nullable Item item) {
		letGo(v);
		if (item == null || !v.getMainHandItem().isEmpty()) {
			return;
		}
		v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
		v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		HELD.put(v.getUUID(), new Held(v, item));
	}

	/** (h1) What an errand put in {@code v}'s hand is put away. */
	static void letGo(Villager v) {
		Held h = HELD.remove(v.getUUID());
		ItemStack held = v.getMainHandItem();
		if (h != null && Crude.is(held, h.item()) && WorkScenes.isMarked(held)) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	// ---- the garden (e2) -------------------------------------------------------------------------------------------------

	/** (e2) One thing done in the garden round {@code at}: a weed pulled from a bed, else a crop brought on or cut. */
	static void garden(ServerLevel level, Faction f, Villager v, BlockPos at, RandomSource random) {
		List<BlockPos> weeds = new ArrayList<>(), crops = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-GARDEN_REACH, -1, -GARDEN_REACH), at.offset(GARDEN_REACH, 1, GARDEN_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof CropBlock) {
				crops.add(p.immutable());
			} else if (weed(s) && inBed(level, p)) {
				weeds.add(p.immutable());
			}
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (!weeds.isEmpty() && (crops.isEmpty() || random.nextFloat() < 0.4F)) {
			BlockPos w = weeds.get(random.nextInt(weeds.size()));
			level.destroyBlock(w, false, v);
			v.getLookControl().setLookAt(w.getX() + 0.5, w.getY() + 0.3, w.getZ() + 0.5);
			McaCompat.cheer(v, 1);
			return;
		}
		if (crops.isEmpty()) {
			return;
		}
		BlockPos c = crops.get(random.nextInt(crops.size()));
		BlockState s = level.getBlockState(c);
		CropBlock crop = (CropBlock)s.getBlock();
		v.getLookControl().setLookAt(c.getX() + 0.5, c.getY() + 0.3, c.getZ() + 0.5);
		if (crop.isMaxAge(s)) {
			// (ripe: cut, into the storehouse, the stalk left in the ground to come again)
			for (ItemStack drop : Block.getDrops(s, level, c, null)) {
				ItemStack left = Storage.put(level, f, drop);
				if (!left.isEmpty()) {
					Block.popResource(level, c, left);
				}
			}
			level.setBlock(c, crop.getStateForAge(0), Block.UPDATE_ALL);
			level.playSound(null, c, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.6F, 1.0F);
			McaCompat.cheer(v, 1);
		} else {
			level.setBlock(c, crop.getStateForAge(crop.getAge(s) + 1), Block.UPDATE_CLIENTS);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, 4, 0.3, 0.2, 0.3, 0.0);
		}
	}

	private static boolean weed(BlockState s) {
		return s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.SHORT_DRY_GRASS)
			|| s.is(Blocks.BUSH);
	}

	/** {@code p} is in a bed: next to a crop, a flower or tilled earth, not out in the meadow. */
	private static boolean inBed(ServerLevel level, BlockPos p) {
		for (BlockPos n : new BlockPos[] {p.north(), p.south(), p.east(), p.west(), p.below().north(), p.below().south(), p.below().east(), p.below().west()}) {
			BlockState s = level.getBlockState(n);
			if (s.getBlock() instanceof CropBlock || s.is(BlockTags.FLOWERS) || s.is(Blocks.FARMLAND)) {
				return true;
			}
		}
		return false;
	}

	// ---- the market (e3) -------------------------------------------------------------------------------------------------

	/**
	 * (e3) At the market: one thing for the house (bread, a tool, cloth) from the realm's stores, paid for out of
	 * {@code v}'s own purse to a stallholder near (else into the treasury); one with an empty purse is given their share all
	 * the same. What they now carry, or empty with nothing to be had.
	 */
	static ItemStack buy(ServerLevel level, Faction f, Villager v, RandomSource random) {
		// (Andy's pick: "one thing ... bread, a tool, cloth"; a loaf or two of bread, else whatever the stores have of these)
		java.util.function.Predicate<ItemStack> wanted = switch (random.nextInt(3)) {
			case 0 -> s -> s.is(ItemTags.HOES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.AXES) || s.is(Items.SHEARS) || s.is(Items.BUCKET);
			case 1 -> s -> s.is(ItemTags.WOOL) || s.is(ItemTags.WOOL_CARPETS) || s.is(Items.LEATHER) || s.is(Items.STRING);
			default -> s -> s.is(Items.BREAD);
		};
		ItemStack got = Storage.take(level, f, wanted, 1);
		if (got.isEmpty()) {
			got = Storage.take(level, f, s -> Storage.isFood(s) || s.is(Items.CANDLE) || s.is(Items.TORCH), 1);
		}
		if (got.isEmpty()) {
			return got;
		}
		long price = PRICE * got.getCount();
		Villager seller = seller(level, v);
		if (seller != null) {
			NpcPockets.pay(level, v, seller, price);
			seller.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		} else {
			long paid = NpcPockets.take(level, v, price).value();
			if (paid >= com.jaymoskingdoms.money.Money.UNIT) {
				Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() + paid / com.jaymoskingdoms.money.Money.UNIT));
			}
		}
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.6F, 1.0F);
		hold(v, got.getItem());
		return got;
	}

	/** A grown villager at a trade standing near {@code v} at the market, or null. */
	private static @Nullable Villager seller(ServerLevel level, Villager v) {
		Villager best = null;
		double bestD = 64.0;
		for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(8.0), o -> o != v && o.isAlive() && !o.isBaby()
			&& !o.getVillagerData().profession().is(VillagerProfession.NONE) && !o.getVillagerData().profession().is(VillagerProfession.NITWIT))) {
			double d = o.distanceToSqr(v);
			if (d < bestD) {
				best = o;
				bestD = d;
			}
		}
		return best;
	}

	/** (e3) A chest or barrel by {@code v}'s bed to put things in, or null. */
	static @Nullable BlockPos homeChest(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return null;
		}
		return chestNear(level, home.pos());
	}

	private static @Nullable BlockPos chestNear(ServerLevel level, BlockPos bed) {
		if (!Loaded.made(level, bed.offset(-HOUSE_REACH, 0, -HOUSE_REACH), bed.offset(HOUSE_REACH, 0, HOUSE_REACH))) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-HOUSE_REACH, -2, -HOUSE_REACH), bed.offset(HOUSE_REACH, 2, HOUSE_REACH))) {
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) {
				double d = p.distSqr(bed);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	/** (e3, e6) {@code stack} put away in the chest at {@code chest}; what won't go in goes into their pockets. */
	static void stow(ServerLevel level, Villager v, @Nullable BlockPos chest, ItemStack stack) {
		ItemStack left = stack;
		if (chest != null && level.getBlockEntity(chest) instanceof AbstractFurnaceBlockEntity stove) {
			// ((n1) firewood stacked by the stove: into its fuel)
			ItemStack fuel = stove.getItem(1);
			if (fuel.isEmpty() || ItemStack.isSameItemSameComponents(fuel, stack)) {
				int room = Math.min(stack.getCount(), stack.getMaxStackSize() - fuel.getCount());
				if (room > 0) {
					stove.setItem(1, stack.copyWithCount(fuel.getCount() + room));
					stove.setChanged();
					left = stack.copyWithCount(stack.getCount() - room);
				}
			}
			level.playSound(null, chest, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6F, 1.0F);
			v.getLookControl().setLookAt(chest.getX() + 0.5, chest.getY() + 0.5, chest.getZ() + 0.5);
			if (!left.isEmpty()) {
				chest = homeChest(level, v);
			}
		}
		if (!left.isEmpty() && chest != null && level.getBlockEntity(chest) instanceof Container box && !(box instanceof AbstractFurnaceBlockEntity)) {
			left = HopperBlockEntity.addItem(null, box, left.copy(), null);
			level.playSound(null, chest, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.4F, 1.1F);
			v.getLookControl().setLookAt(chest.getX() + 0.5, chest.getY() + 0.5, chest.getZ() + 0.5);
		}
		if (!left.isEmpty() && !NpcPockets.give(level, v, left)) {
			Block.popResource(level, v.blockPosition(), left);
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		letGo(v);
	}

	// ---- the doorstep (e4) -----------------------------------------------------------------------------------------------

	/** (e4) One sweep of the step: snow or leaf litter off it, a bit of junk lying about, a stain scrubbed. */
	static void sweep(ServerLevel level, Villager v) {
		BlockPos at = v.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-SWEEP_REACH, -1, -SWEEP_REACH), at.offset(SWEEP_REACH, 1, SWEEP_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.is(Blocks.SNOW) || s.is(Blocks.LEAF_LITTER)) {
				level.destroyBlock(p, false, v);
				return;
			}
		}
		List<ItemEntity> junk = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(SWEEP_REACH + 1), ErrandWork::junk);
		if (!junk.isEmpty()) {
			ItemEntity j = junk.getFirst();
			level.sendParticles(ParticleTypes.POOF, j.getX(), j.getY() + 0.1, j.getZ(), 3, 0.1, 0.05, 0.1, 0.0);
			j.discard();
			return;
		}
		PowersCompat.scrubStains(level, v.position(), SWEEP_REACH + 1, 0.5F);
	}

	/** Rubbish nobody will miss, lying a while: a stick, seeds, rotten flesh, a feather, a dead bush. */
	private static boolean junk(ItemEntity e) {
		ItemStack s = e.getItem();
		return e.isAlive() && e.getOwner() == null && e.getAge() > JUNK_AGE && (s.is(Items.STICK) || s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS)
			|| s.is(Items.ROTTEN_FLESH) || s.is(Items.FEATHER) || s.is(Items.DEAD_BUSH) || s.is(Items.POISONOUS_POTATO) || s.is(Items.SNOWBALL)
			|| s.is(Items.LEAF_LITTER) || s.is(Items.SHORT_GRASS));
	}

	// ---- the animals (e5) ------------------------------------------------------------------------------------------------

	/** (e5) {@code v} sees to {@code other}: fed, its wool, eggs or milk taken in, and a small pen brought on. */
	static void animals(ServerLevel level, Faction f, Villager v, Entity other) {
		if (!(other instanceof Animal a) || !a.isAlive()) {
			return;
		}
		long day = level.getGameTime() / 24000L;
		// (wheat held out: it comes to eat)
		a.getNavigation().moveTo(v, 1.0);
		a.getLookControl().setLookAt(v);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.sendParticles(ParticleTypes.HEART, a.getX(), a.getEyeY() + 0.3, a.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
		level.playSound(null, a.getX(), a.getY(), a.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.4F, 1.2F);
		if (a instanceof Sheep sheep && sheep.readyForShearing()) {
			sheep.shear(level, SoundSource.NEUTRAL, new ItemStack(Items.SHEARS));
			gather(level, f, a, 3.0, s -> s.is(ItemTags.WOOL), 0);
		} else if (a instanceof Chicken) {
			gather(level, f, a, 6.0, s -> s.is(Items.EGG) || s.is(Items.FEATHER), 40);
		} else if (a instanceof AbstractCow && !a.isBaby() && MILKED.getOrDefault(a.getUUID(), -1L) != day) {
			ItemStack pail = Storage.take(level, f, Items.BUCKET, 1);
			if (!pail.isEmpty()) {
				MILKED.put(a.getUUID(), day);
				level.playSound(null, a.getX(), a.getY(), a.getZ(), SoundEvents.COW_MILK, SoundSource.NEUTRAL, 0.7F, 1.0F);
				if (Storage.put(level, f, Items.MILK_BUCKET, 1) < 1) {
					Storage.put(level, f, Items.BUCKET, 1);
				}
			}
		}
		breed(level, f, a, day);
	}

	/** Things lying near {@code a} that {@code which} picks out (dropped at least {@code age} ticks ago, by nobody) into the stores. */
	private static void gather(ServerLevel level, Faction f, Animal a, double reach, java.util.function.Predicate<ItemStack> which, int age) {
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, a.getBoundingBox().inflate(reach),
			e -> e.isAlive() && e.getOwner() == null && e.getAge() >= age && which.test(e.getItem()))) {
			ItemStack left = Storage.put(level, f, e.getItem().copy());
			if (left.isEmpty()) {
				e.discard();
			} else {
				e.setItem(left);
			}
		}
	}

	/** A pen of {@code a}'s kind under {@link #PEN_SMALL}: two grown ones fed into the mood for young, once a day, on feed from the stores. */
	private static void breed(ServerLevel level, Faction f, Animal a, long day) {
		String key = f.id() + ":" + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(a.getType());
		if (BRED.getOrDefault(key, -1L) == day) {
			return;
		}
		List<Animal> pen = level.getEntitiesOfClass(Animal.class, a.getBoundingBox().inflate(PEN_REACH), o -> o.isAlive() && o.getType() == a.getType());
		if (pen.size() >= PEN_SMALL) {
			return;
		}
		List<Animal> ready = new ArrayList<>();
		for (Animal o : pen) {
			if (!o.isBaby() && o.getAge() == 0 && o.canFallInLove()) {
				ready.add(o);
			}
		}
		if (ready.size() < 2) {
			return;
		}
		ItemStack feed = Storage.take(level, f, a::isFood, 2);
		if (feed.getCount() < 2) {
			if (!feed.isEmpty()) {
				Storage.put(level, f, feed);
			}
			return;
		}
		BRED.put(key, day);
		ready.get(0).setInLove(null);
		ready.get(1).setInLove(null);
	}

	// ---- the house (e6) --------------------------------------------------------------------------------------------------

	/**
	 * (e6) The housework at {@code at}: a stove's fuel topped up from the stores, and at dusk the stove lit (a piece of its fuel
	 * burnt, the fire in it into the night); a full composter emptied; a campfire lit.
	 */
	static void housework(ServerLevel level, Faction f, Villager v, BlockPos at, boolean dusk) {
		BlockState s = level.getBlockState(at);
		if (level.getBlockEntity(at) instanceof AbstractFurnaceBlockEntity stove) {
			if (stove.getItem(1).isEmpty()) {
				ItemStack fuel = Storage.take(level, f, i -> i.is(Items.CHARCOAL) || i.is(Items.COAL), FUEL);
				if (fuel.isEmpty()) {
					fuel = Storage.take(level, f, i -> i.is(ItemTags.LOGS_THAT_BURN), FUEL);
				}
				if (!fuel.isEmpty()) {
					stove.setItem(1, fuel);
					stove.setChanged();
					level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.5F, 1.0F);
				}
			}
			if (dusk && s.hasProperty(AbstractFurnaceBlock.LIT) && !s.getValue(AbstractFurnaceBlock.LIT) && stove.getItem(0).isEmpty()
				&& !stove.getItem(1).isEmpty()) {
				stove.removeItem(1, 1);
				level.setBlock(at, s.setValue(AbstractFurnaceBlock.LIT, true), Block.UPDATE_ALL);
				level.playSound(null, at, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.7F, 1.0F);
				LIT.put(at.immutable(), level.getGameTime() + BURNS);
			}
		} else if (s.is(Blocks.COMPOSTER) && s.getValue(ComposterBlock.LEVEL) >= ComposterBlock.MAX_LEVEL) {
			level.setBlock(at, s.setValue(ComposterBlock.LEVEL, 0), Block.UPDATE_ALL);
			level.playSound(null, at, SoundEvents.COMPOSTER_EMPTY, SoundSource.BLOCKS, 0.7F, 1.0F);
			if (Storage.put(level, f, Items.BONE_MEAL, 1) < 1) {
				Block.popResource(level, at.above(), new ItemStack(Items.BONE_MEAL));
			}
		} else if (s.getBlock() instanceof CampfireBlock && CampfireBlock.canLight(s)) {
			level.setBlock(at, s.setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL);
			level.playSound(null, at, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.7F, 1.0F);
		}
	}

	/** (e6) A housework block {@link Routines} can send them to: a full composter; at dusk, an unlit stove or campfire. */
	static boolean wantsDoing(BlockState s, boolean dusk) {
		return s.is(Blocks.COMPOSTER) && s.getValue(ComposterBlock.LEVEL) >= ComposterBlock.MAX_LEVEL
			|| dusk && s.getBlock() instanceof CampfireBlock && CampfireBlock.canLight(s)
			|| dusk && s.getBlock() instanceof AbstractFurnaceBlock && !s.getValue(AbstractFurnaceBlock.LIT);
	}

	/** (e6) One thing left lying on {@code v}'s floor a good while put in the chest. True if there was one. */
	static boolean tidy(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return false;
		}
		BlockPos bed = home.pos();
		List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(bed).inflate(HOUSE_REACH, 2, HOUSE_REACH),
			e -> e.isAlive() && e.getOwner() == null && e.getAge() > TIDY_AGE && !level.canSeeSky(e.blockPosition()));
		if (lying.isEmpty()) {
			return false;
		}
		ItemEntity e = lying.getFirst();
		BlockPos chest = chestNear(level, bed);
		if (chest == null || !(level.getBlockEntity(chest) instanceof Container box)) {
			return false;
		}
		ItemStack left = HopperBlockEntity.addItem(null, box, e.getItem().copy(), null);
		if (left.isEmpty()) {
			e.discard();
		} else {
			e.setItem(left);
		}
		level.playSound(null, chest, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.4F, 1.1F);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		return true;
	}

	/** (e6) An empty cauldron by {@code v}'s bed: it wants filling. */
	static boolean dry(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return false;
		}
		BlockPos bed = home.pos();
		if (!Loaded.made(level, bed.offset(-HOUSE_REACH, 0, -HOUSE_REACH), bed.offset(HOUSE_REACH, 0, HOUSE_REACH))) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-HOUSE_REACH, -2, -HOUSE_REACH), bed.offset(HOUSE_REACH, 2, HOUSE_REACH))) {
			if (level.getBlockState(p).is(Blocks.CAULDRON)) {
				return true;
			}
		}
		return false;
	}

	// ---- reading (e7) ----------------------------------------------------------------------------------------------------

	/** (e7) {@code v} has read at {@code at}: a written book on the lectern by its title, else one of the house's books. */
	static void read(ServerLevel level, Villager v, @Nullable BlockPos at, RandomSource random) {
		String title = null;
		if (at != null && level.getBlockEntity(at) instanceof LecternBlockEntity lectern) {
			WrittenBookContent book = lectern.getBook().get(DataComponents.WRITTEN_BOOK_CONTENT);
			if (book != null && !book.title().raw().isBlank()) {
				title = book.title().raw();
			}
		}
		READ.put(v.getUUID(), new Read(title, TOPICS[random.nextInt(TOPICS.length)], level.getGameTime() / 24000L, 0));
	}

	/** (e7) What {@code v} read lately, as they'd bring it up; null if nothing (or it's been told enough). */
	static @Nullable Component readLine(Villager v) {
		Read r = READ.get(v.getUUID());
		if (r == null || v.level().getGameTime() / 24000L - r.day() > READ_DAYS) {
			return null;
		}
		if (r.told() + 1 >= READ_TELLS) {
			READ.remove(v.getUUID());
		} else {
			READ.put(v.getUUID(), new Read(r.title(), r.topic(), r.day(), r.told() + 1));
		}
		int n = v.getRandom().nextInt(LINES);
		return r.title() != null ? Component.translatable("errand.jaymoskingdoms.read.titled." + n, r.title())
			: Component.translatable("errand.jaymoskingdoms.read." + r.topic() + "." + n);
	}
}
