package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Primal's three odd fruits, litchi, kiwano and starfruit: their seeds come only out of a cassowary that has swallowed a
 * petrified fruit. Each does its eater some small good.
 */
public final class OddFruits {
	/** The three of them: what a cassowary breeds on, and what in your hand keeps it from going for you. */
	public static final TagKey<Item> FRUITS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("exotic_fruits"));
	static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, JaymosKingdoms.id("fruit_tree_ground"));
	public static Item LITCHI, KIWANO, STARFRUIT;
	public static Block PETRIFIED;
	public static Block LITCHI_SAPLING, KIWANO_SAPLING, STARFRUIT_SAPLING, LITCHI_TREE, KIWANO_BUSH, STARFRUIT_TREE;
	public static Holder<MobEffect> THORNED;

	private OddFruits() {
	}

	static void register() {
		THORNED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKingdoms.id("thorned"), new Thorned());
		LITCHI = fruit("litchi", 3, 0.5F, new MobEffectInstance(MobEffects.RESISTANCE, 200, 0));
		KIWANO = fruit("kiwano", 4, 0.3F, new MobEffectInstance(THORNED, 600, 0));
		STARFRUIT = fruit("starfruit", 5, 0.8F, new MobEffectInstance(MobEffects.HASTE, 600, 0));
		LITCHI_TREE = plant("litchi_tree", p -> new FruitTree(p, () -> LITCHI, () -> LITCHI_SAPLING.asItem()), grown());
		STARFRUIT_TREE = plant("starfruit_tree", p -> new FruitTree(p, () -> STARFRUIT, () -> STARFRUIT_SAPLING.asItem()), grown());
		KIWANO_BUSH = plant("kiwano_bush", p -> new KiwanoBush(p, () -> KIWANO_SAPLING), grown());
		LITCHI_SAPLING = sapling("litchi", LITCHI_TREE);
		KIWANO_SAPLING = sapling("kiwano", KIWANO_BUSH);
		STARFRUIT_SAPLING = sapling("starfruit", STARFRUIT_TREE);
		PETRIFIED = PrimalDeer.block("petrified_fruit", PetrifiedFruit::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(0.8F)
			.sound(SoundType.STONE).noOcclusion().pushReaction(PushReaction.POPPED));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(LITCHI);
			output.accept(KIWANO);
			output.accept(STARFRUIT);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(PETRIFIED);
			output.accept(LITCHI_SAPLING);
			output.accept(KIWANO_SAPLING);
			output.accept(STARFRUIT_SAPLING);
		});
	}

	private static BlockBehaviour.Properties grown() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).strength(0.3F).sound(SoundType.AZALEA_LEAVES).noOcclusion().randomTicks().ignitedByLava()
			.pushReaction(PushReaction.POPPED);
	}

	private static Item fruit(String name, int food, float saturation, MobEffectInstance good) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).food(new FoodProperties.Builder().nutrition(food)
			.saturationModifier(saturation).alwaysEdible().build(), Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(List.of(good))).build())));
	}

	/** A block without an item of its own. */
	private static <B extends Block> B plant(String name, java.util.function.Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static Block sapling(String fruit, Block tree) {
		Block sapling = plant(fruit + "_sapling", p -> new FruitSapling(p, tree), BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).instabreak().noCollision()
			.randomTicks().sound(SoundType.GRASS).pushReaction(PushReaction.POPPED));
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(fruit + "_seeds"));
		Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(sapling, new Item.Properties().setId(key).useItemDescriptionPrefix()));
		return sapling;
	}
}
