package com.jaymoskitchen.butchery;

import com.jaymoskitchen.JaymosKitchen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.51) Andy: "add a hanging carcass and a butchery inspired by theirs" (Alex's Butchery's carcass hooks and blood
 * grates, ideas only: it's GPLv3 Forge 1.20.1 and needs Alex's Mobs). A carried (or dragged) carcass is hung on a
 * {@link MeatHookBlock}; a cleaver bleeds it out, into a {@link BloodGrateBlock} under it if there is one (else onto the
 * ground, as stains Jaymo's Powers keeps), then takes the head, a skinning knife its skin, and three cleaver cuts the
 * rest ({@code corpse/Hanging}). The grate's blood is bottled ({@link BloodBottleItem}); blood magic draws from it
 * ({@link #drawGrates}).
 */
public final class Butchery {
	/** Cleavers: open the throat, take the head, make the cuts. Axes and every cleaver in the pack. */
	public static final TagKey<Item> CLEAVERS = TagKey.create(Registries.ITEM, JaymosKitchen.id("cleavers"));
	/** Skinning knives: the kitchen's knives (an iron, primitive or bone knife). */
	public static final TagKey<Item> SKINNING_KNIVES = TagKey.create(Registries.ITEM, JaymosKitchen.id("skinning_knives"));
	/** What comes off with the skin: hides, leather, wool, feathers, pelts. */
	public static final TagKey<Item> SKINS = TagKey.create(Registries.ITEM, JaymosKitchen.id("skins"));
	/** A grate holds this many millibuckets a level, up to {@link BloodGrateBlock#MAX} levels; a bottle takes one level. */
	public static final int MB_PER_LEVEL = 250;

	public static MeatHookBlock MEAT_HOOK;
	public static BloodGrateBlock BLOOD_GRATE;
	public static Item BLOOD_BOTTLE;
	/**
	 * (0.5.51, Andy: "Yes all of this") What else comes of it: blood meal (a fertiliser, from bottled blood), blood
	 * sausage (bottled blood, raw meat and grain, cooked), leather scraps (repair leather), the three leather finishes
	 * (supple, harness, hardened: each for its own crafts), and a hide rug.
	 */
	/** Andy: "Yes i do" (gutting). What comes out of a carcass gutted on the hook ({@code corpse/Hanging}), raw and cooked. */
	public static Item OFFAL, COOKED_OFFAL;
	public static Block OFFAL_PILE;
	/** (Andy, 2026-11-19) Gut ropes lying on the ground (from a body blown apart), and the brain matter of a crushed skull. */
	public static Item INTESTINES, BRAIN_MATTER;
	public static Block INTESTINES_PILE, BRAIN_MATTER_PILE;
	public static Item BLOOD_MEAL, RAW_BLOOD_SAUSAGE, BLOOD_SAUSAGE, LEATHER_SCRAPS, SUPPLE_LEATHER, HARNESS_LEATHER, HARDENED_LEATHER;
	public static Block HIDE_RUG;

	/**
	 * Someone drank a bottle of blood: each hook is asked in turn, and the first that says it's theirs (a vampire's
	 * thirst, a blood sorcerer's pool: Jaymo's Kingdoms) has it; nobody's, and it turns the stomach.
	 */
	private static final List<Predicate<ServerPlayer>> ON_DRINK = new ArrayList<>();
	/** The same, for hooks that want the bottle drunk too (whose blood it is: {@link BloodBottleItem#donor}). */
	private static final List<java.util.function.BiPredicate<ServerPlayer, ItemStack>> ON_DRINK_BOTTLE = new ArrayList<>();

	/**
	 * Andy (2026-12-23, of Vanilla+): "remove the butchering from vanilla+ using an axe on a corpse should now give its
	 * regular drops". Butchering is Reason's: it runs only beside Jaymo's Powers (the main pack). Kitchen on its own
	 * (Vanilla+) has none of it: no hooks, bleeding, skinning, gutting, cutting up, rough jobs or butcher villagers, and
	 * an axe chopped into a carcass gives just what the animal would have dropped ({@code CorpseEntity#chopForDrops}).
	 * Read on both sides, as Kitchen's freerun is ({@code KitchenFreerun}).
	 */
	private static final boolean ON = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers");

	private Butchery() {
	}

	/** Whether butchering is in this game: only beside Jaymo's Powers (see {@link #ON}). */
	public static boolean on() {
		return ON;
	}

	public static void register() {
		ResourceKey<Block> hookKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("meat_hook"));
		MEAT_HOOK = Registry.register(BuiltInRegistries.BLOCK, hookKey, new MeatHookBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(2.0F).sound(BlockSoundSets.CHAIN).noOcclusion().noCollision().setId(hookKey)));
		blockItem("meat_hook", MEAT_HOOK);
		ResourceKey<Block> grateKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("blood_grate"));
		BLOOD_GRATE = Registry.register(BuiltInRegistries.BLOCK, grateKey, new BloodGrateBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(3.0F).sound(BlockSoundSets.IRON).noOcclusion().setId(grateKey)));
		blockItem("blood_grate", BLOOD_GRATE);
		ResourceKey<Item> bottleKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("blood_bottle"));
		BLOOD_BOTTLE = Registry.register(BuiltInRegistries.ITEM, bottleKey, new BloodBottleItem(new Item.Properties()
			.stacksTo(16).craftRemainder(Items.GLASS_BOTTLE).usingConvertsTo(Items.GLASS_BOTTLE).setId(bottleKey)));
		BLOOD_MEAL = item("blood_meal", net.minecraft.world.item.BoneMealItem::new, new Item.Properties());
		RAW_BLOOD_SAUSAGE = item("raw_blood_sausage", Item::new, new Item.Properties().food(food(2, 0.2F)));
		BLOOD_SAUSAGE = item("blood_sausage", Item::new, new Item.Properties().food(food(7, 0.8F)));
		LEATHER_SCRAPS = item("leather_scraps", Item::new, new Item.Properties());
		// offal is set down on the ground as a gut pile (OffalPileBlock), like a loose stone; it keeps its item name
		ResourceKey<Block> pileKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("offal_pile"));
		OFFAL_PILE = Registry.register(BuiltInRegistries.BLOCK, pileKey, new OffalPileBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_RED).instabreak().sound(BlockSoundSets.SLIME_BLOCK).noCollision().noOcclusion().randomTicks()
			.setId(pileKey)));
		OFFAL = item("offal", properties -> new BlockItem(OFFAL_PILE, properties), new Item.Properties().food(food(2, 0.1F)));
		COOKED_OFFAL = item("cooked_offal", Item::new, new Item.Properties().food(food(5, 0.6F)));
		// (Andy, 2026-11-19: "intestines and offal should fall from gibs") a heap of gut rope, set down as a gut pile is
		ResourceKey<Block> gutKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("intestines_pile"));
		INTESTINES_PILE = Registry.register(BuiltInRegistries.BLOCK, gutKey, new OffalPileBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_PINK).instabreak().sound(BlockSoundSets.SLIME_BLOCK).noCollision().noOcclusion().randomTicks()
			.setId(gutKey)));
		INTESTINES = item("intestines", properties -> new BlockItem(INTESTINES_PILE, properties), new Item.Properties().food(food(2, 0.1F)));
		// ("crushing should leave white debris and smaller offal like pebbles called brain matter")
		ResourceKey<Block> brainKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("brain_matter_pile"));
		BRAIN_MATTER_PILE = Registry.register(BuiltInRegistries.BLOCK, brainKey, new BrainMatterBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.TERRACOTTA_WHITE).instabreak().sound(BlockSoundSets.SLIME_BLOCK).noCollision().noOcclusion().randomTicks()
			.setId(brainKey)));
		BRAIN_MATTER = item("brain_matter", properties -> new BlockItem(BRAIN_MATTER_PILE, properties), new Item.Properties());
		SUPPLE_LEATHER = item("supple_leather", Item::new, new Item.Properties());
		HARNESS_LEATHER = item("harness_leather", Item::new, new Item.Properties());
		HARDENED_LEATHER = item("hardened_leather", Item::new, new Item.Properties());
		ResourceKey<Block> rugKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("hide_rug"));
		HIDE_RUG = Registry.register(BuiltInRegistries.BLOCK, rugKey, new net.minecraft.world.level.block.CarpetBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_BROWN).strength(0.1F).sound(BlockSoundSets.WOOL).ignitedByLava().setId(rugKey)));
		blockItem("hide_rug", HIDE_RUG);
		// each animal's own rug, tinted and named for it (HideOrigin)
		com.jaymoskitchen.tanning.HideOrigin.registerRugs(id -> {
			ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id(id));
			Block rug = Registry.register(BuiltInRegistries.BLOCK, key, new net.minecraft.world.level.block.CarpetBlock(BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_BROWN).strength(0.1F).sound(BlockSoundSets.WOOL).ignitedByLava().setId(key)));
			blockItem(id, rug);
			return rug;
		});
		Spoilage.register();
		// the organs gutting takes out of a body (Chest Cavity's organ sets)
		Organs.register();
		// a scalpel and the parts it carves from poisoned beasts
		com.jaymoskitchen.corpse.PoisonedParts.register();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(new ItemStack(MEAT_HOOK));
			output.accept(new ItemStack(BLOOD_GRATE));
			output.accept(new ItemStack(HIDE_RUG));
			for (Block rug : com.jaymoskitchen.tanning.HideOrigin.RUGS.values()) {
				output.accept(new ItemStack(rug));
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(new ItemStack(BLOOD_BOTTLE));
			output.accept(new ItemStack(RAW_BLOOD_SAUSAGE));
			output.accept(new ItemStack(BLOOD_SAUSAGE));
			output.accept(new ItemStack(OFFAL));
			output.accept(new ItemStack(COOKED_OFFAL));
			output.accept(new ItemStack(INTESTINES));
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			for (Item item : List.of(BLOOD_MEAL, LEATHER_SCRAPS, SUPPLE_LEATHER, HARNESS_LEATHER, HARDENED_LEATHER, BRAIN_MATTER)) {
				output.accept(new ItemStack(item));
			}
		});
	}

	private static Item item(String id, java.util.function.Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	private static net.minecraft.world.food.FoodProperties food(int nutrition, float saturation) {
		return new net.minecraft.world.food.FoodProperties.Builder().nutrition(nutrition).saturationModifier(saturation).build();
	}

	private static void blockItem(String id, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	/** (For Jaymo's Kingdoms, by reflection.) A bottle of blood drunk by a player is theirs if {@code hook} says so. */
	public static void addOnDrink(Predicate<ServerPlayer> hook) {
		ON_DRINK.add(hook);
	}

	/**
	 * (For Jaymo's Kingdoms, by reflection.) As {@link #addOnDrink}, but the hook is given the bottle being drunk, so it can
	 * read whose blood it is and what it tastes of. Asked before the plain hooks.
	 */
	public static void addOnDrinkBottle(java.util.function.BiPredicate<ServerPlayer, ItemStack> hook) {
		ON_DRINK_BOTTLE.add(hook);
	}

	/**
	 * (For Jaymo's Kingdoms, by reflection; plain types only.) A bottle of blood filled from someone: named for them, and it
	 * remembers their name, who they were, {@code taste} and whether they were {@code great} ({@link BloodBottleItem#filled}).
	 */
	public static ItemStack filledBottle(String name, java.util.@Nullable UUID id, String taste, boolean great) {
		return BloodBottleItem.filled(name, id, taste, great);
	}

	static boolean drunkBySomeone(ServerPlayer player, ItemStack bottle) {
		for (java.util.function.BiPredicate<ServerPlayer, ItemStack> hook : ON_DRINK_BOTTLE) {
			try {
				if (hook.test(player, bottle)) {
					return true;
				}
			} catch (RuntimeException e) {
				JaymosKitchen.LOGGER.warn("A blood bottle hook failed", e);
			}
		}
		return drunkBySomeone(player);
	}

	static boolean drunkBySomeone(ServerPlayer player) {
		for (Predicate<ServerPlayer> hook : ON_DRINK) {
			try {
				if (hook.test(player)) {
					return true;
				}
			} catch (RuntimeException e) {
				JaymosKitchen.LOGGER.warn("A blood bottle hook failed", e);
			}
		}
		return false;
	}

	/** The meat hook a carcass can hang from at {@code pos}. */
	public static boolean isHook(BlockState state) {
		return MEAT_HOOK != null && state.is(MEAT_HOOK);
	}

	/**
	 * The blood grate that catches what drips from {@code from}: the first block under it (down to {@code depth} blocks),
	 * if that's a grate; null if it's anything else (the blood falls on the ground).
	 */
	public static @Nullable BlockPos grateUnder(ServerLevel level, Vec3 from, int depth) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(from).mutable();
		for (int i = 0; i <= depth; i++) {
			BlockState state = level.getBlockState(pos);
			if (state.is(BLOOD_GRATE)) {
				return pos.immutable();
			}
			if (!state.getCollisionShape(level, pos).isEmpty() || !level.getFluidState(pos).isEmpty()) {
				return null;
			}
			pos.move(0, -1, 0);
		}
		return null;
	}

	/** Pours {@code levels} into the grate at {@code pos}; returns how many didn't fit (spilt). */
	public static int pour(ServerLevel level, BlockPos pos, int levels) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(BLOOD_GRATE) || levels <= 0) {
			return levels;
		}
		int now = state.getValue(BloodGrateBlock.LEVEL);
		int fit = Math.min(levels, BloodGrateBlock.MAX - now);
		if (fit > 0) {
			level.setBlockAndUpdate(pos, state.setValue(BloodGrateBlock.LEVEL, now + fit));
		}
		return levels - fit;
	}

	/**
	 * (For Jaymo's Kingdoms' blood magic, by reflection; plain types only.) Draws up to {@code most} levels of blood out
	 * of the grates within {@code range} blocks of {@code at}, the nearest first; {@code drawn} hears where each grate
	 * is. Returns how many levels it took (each {@link #MB_PER_LEVEL} millibuckets).
	 */
	public static int drawGrates(ServerLevel level, Vec3 at, int range, int most, @Nullable Consumer<Vec3> drawn) {
		if (BLOOD_GRATE == null || most <= 0) {
			return 0;
		}
		List<BlockPos> found = new ArrayList<>();
		BlockPos centre = BlockPos.containing(at);
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-range, -range, -range), centre.offset(range, range, range))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(BLOOD_GRATE) && state.getValue(BloodGrateBlock.LEVEL) > 0) {
				found.add(pos.immutable());
			}
		}
		found.sort(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(at)));
		int taken = 0;
		for (BlockPos pos : found) {
			if (taken >= most) {
				break;
			}
			BlockState state = level.getBlockState(pos);
			int there = state.getValue(BloodGrateBlock.LEVEL);
			int take = Math.min(there, most - taken);
			level.setBlockAndUpdate(pos, state.setValue(BloodGrateBlock.LEVEL, there - take));
			taken += take;
			if (drawn != null) {
				drawn.accept(Vec3.atCenterOf(pos));
			}
		}
		if (taken > 0) {
			level.playSound(null, centre, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 0.5F, 0.6F);
		}
		return taken;
	}
}
