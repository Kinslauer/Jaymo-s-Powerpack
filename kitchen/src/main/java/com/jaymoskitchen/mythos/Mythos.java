package com.jaymoskitchen.mythos;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Mythos Mercs C1-C5: olives, oil, amphora, marble and wine courage.
 *
 * <p>The olive grows where the Pillared folk lived. Their heirs press it, seal it in
 * painted jars (amphorae) and fire it to oil; the same jars carry their wine, which
 * is drunk before a fight for nerve.
 *
 * <p><b>Amphora</b>: fill one at a time (right-click with olives, up to 4 servings),
 * seal (4 olives = sealed), fire in a furnace to produce olive oil. Keeps its
 * contents when picked up.
 *
 * <p><b>Olive oil</b>: marinates up to 8 of one food (+2 hunger, +50% saturation)
 * and fuels lamps.
 *
 * <p><b>Marble</b>: a family of five blocks (marble, bricks, pillar, smooth,
 * gold-veined smooth) found in Pillared ruins.
 *
 * <p><b>Wine</b>: gives a short boldness against being overcome.
 */
public final class Mythos {
	// ---- olive ----
	/** The olive: a small green fruit, 2 hunger, 0.2 saturation. */
	public static Item OLIVE;
	// ---- amphora ----
	/** An amphora: holds up to {@link #AMPHORA_SERVINGS} olives; fired, it gives olive oil. */
	public static Item AMPHORA;
	/** How many olives an amphora holds before it is sealed. */
	public static final int AMPHORA_SERVINGS = 4;
	/** On an amphora: how many olives it holds (0 to {@link #AMPHORA_SERVINGS}). */
	public static DataComponentType<Integer> OLIVES;
	// ---- olive oil ----
	/** Olive oil: marinates food and fuels lamps. */
	public static Item OLIVE_OIL;
	/** How many food items one olive oil can marinate. */
	public static final int OIL_MARINADE_MAX = 8;
	/** How much extra hunger a marinated food gives. */
	public static final int OIL_MARINADE_HUNGER = 2;
	// ---- wine ----
	/** Wine: gives a short boldness against being overcome. */
	public static Item WINE;
	// ---- marble ----
	public static Block MARBLE, MARBLE_BRICKS, MARBLE_PILLAR, SMOOTH_MARBLE, GOLD_VEINED_MARBLE;
	public static Item MARBLE_ITEM, MARBLE_BRICKS_ITEM, MARBLE_PILLAR_ITEM, SMOOTH_MARBLE_ITEM, GOLD_VEINED_MARBLE_ITEM;
	// ---- olive tree ----
	public static Block OLIVE_LOG, OLIVE_PLANKS, OLIVE_LEAVES, OLIVE_SAPLING;
	public static Item OLIVE_LOG_ITEM, OLIVE_PLANKS_ITEM, OLIVE_LEAVES_ITEM, OLIVE_SAPLING_ITEM;

	private Mythos() {
	}

	public static void register() {
		// ---- data components ----
		OLIVES = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("olives"),
			DataComponentType.<Integer>builder()
				.persistent(Codec.INT)
				.networkSynchronized(ByteBufCodecs.INT)
				.build());

		// ---- olive ----
		OLIVE = item("olive", new Item.Properties()
			.stacksTo(64)
			.food(new FoodProperties.Builder().nutrition(2).saturationModifier(0.2F).build()));

		// ---- amphora ----
		AMPHORA = item("amphora", p -> new AmphoraItem(p.stacksTo(16)));

		// ---- olive oil ----
		OLIVE_OIL = item("olive_oil", p -> new OliveOilItem(p.stacksTo(16).craftRemainder(Items.GLASS_BOTTLE)));

		// ---- wine ----
		BoldnessEffect.register();
		WINE = item("wine", p -> new WineItem(p
			.stacksTo(16)
			.food(new FoodProperties.Builder().nutrition(2).saturationModifier(0.2F).build(),
				Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(
					List.of(new MobEffectInstance(BoldnessEffect.BOLDNESS, WineItem.BOLDNESS_DURATION)))).build())));

		// ---- marble ----
		BlockBehaviour.Properties marbleProps = BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
			.strength(2.5F).sound(SoundType.STONE);
		MARBLE = block("marble", marbleProps);
		MARBLE_BRICKS = block("marble_bricks", marbleProps);
		MARBLE_PILLAR = block("marble_pillar", marbleProps);
		SMOOTH_MARBLE = block("smooth_marble", marbleProps);
		GOLD_VEINED_MARBLE = block("gold_veined_marble", BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
			.strength(2.5F).sound(SoundType.STONE));
		MARBLE_ITEM = blockItem("marble", MARBLE);
		MARBLE_BRICKS_ITEM = blockItem("marble_bricks", MARBLE_BRICKS);
		MARBLE_PILLAR_ITEM = blockItem("marble_pillar", MARBLE_PILLAR);
		SMOOTH_MARBLE_ITEM = blockItem("smooth_marble", SMOOTH_MARBLE);
		GOLD_VEINED_MARBLE_ITEM = blockItem("gold_veined_marble", GOLD_VEINED_MARBLE);

		// ---- olive tree ----
		BlockBehaviour.Properties logProps = BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.strength(2.0F).sound(SoundType.WOOD).ignitedByLava();
		ResourceKey<Block> logKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("olive_log"));
		OLIVE_LOG = Registry.register(BuiltInRegistries.BLOCK, logKey,
			new RotatedPillarBlock(logProps.setId(logKey)));
		OLIVE_PLANKS = block("olive_planks", BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.strength(2.0F).sound(SoundType.WOOD).ignitedByLava());
		ResourceKey<Block> leavesKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("olive_leaves"));
		OLIVE_LEAVES = Registry.register(BuiltInRegistries.BLOCK, leavesKey,
			new LeavesBlock(net.minecraft.world.level.block.sounds.AmbientLeavesBlockSoundPlayer.noAmbientSound(),
				BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN)
					.strength(0.2F).sound(SoundType.GRASS).noOcclusion().ignitedByLava()
					.setId(leavesKey)));
		ResourceKey<Block> saplingKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("olive_sapling"));
		OLIVE_SAPLING = Registry.register(BuiltInRegistries.BLOCK, saplingKey,
			new OliveSaplingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.PLANT)
				.noCollision().randomTicks().instabreak().sound(SoundType.CROP)
				.pushReaction(PushReaction.POPPED).setId(saplingKey)));
		OLIVE_LOG_ITEM = blockItem("olive_log", OLIVE_LOG);
		OLIVE_PLANKS_ITEM = blockItem("olive_planks", OLIVE_PLANKS);
		OLIVE_LEAVES_ITEM = blockItem("olive_leaves", OLIVE_LEAVES);
		OLIVE_SAPLING_ITEM = blockItem("olive_sapling", OLIVE_SAPLING);

		// ---- creative tabs ----
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(new ItemStack(OLIVE));
			output.accept(new ItemStack(AMPHORA));
			output.accept(new ItemStack(OLIVE_OIL));
			output.accept(new ItemStack(WINE));
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> {
			output.accept(new ItemStack(MARBLE_ITEM));
			output.accept(new ItemStack(MARBLE_BRICKS_ITEM));
			output.accept(new ItemStack(MARBLE_PILLAR_ITEM));
			output.accept(new ItemStack(SMOOTH_MARBLE_ITEM));
			output.accept(new ItemStack(GOLD_VEINED_MARBLE_ITEM));
			output.accept(new ItemStack(OLIVE_LOG_ITEM));
			output.accept(new ItemStack(OLIVE_PLANKS_ITEM));
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(new ItemStack(OLIVE_LEAVES_ITEM));
			output.accept(new ItemStack(OLIVE_SAPLING_ITEM));
		});

		// ---- world generation: olive groves in plains and savanna ----
		BiomeModifications.addFeature(BiomeSelectors.includeByKey(
			net.minecraft.world.level.biome.Biomes.PLAINS,
			net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS,
			net.minecraft.world.level.biome.Biomes.SAVANNA,
			net.minecraft.world.level.biome.Biomes.SAVANNA_PLATEAU,
			net.minecraft.world.level.biome.Biomes.FLOWER_FOREST),
			GenerationStep.Decoration.VEGETAL_DECORATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("wild_olive_sapling")));
	}

	private static Item item(String id, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	private static Item item(String id, java.util.function.Function<Item.Properties, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
	}

	private static Block block(String name, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, new Block(properties.setId(key)));
	}

	private static Item blockItem(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key,
			new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(key)));
	}
}
