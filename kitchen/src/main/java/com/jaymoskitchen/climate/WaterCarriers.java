package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.Consumables;

/**
 * Water carriers with no leather (Andy's water picks, 2026-12-04): the <b>bladder flask</b>, a bladder from gutting
 * anything sheep-sized or bigger ({@link #BLADDER}, one in three, {@code Gutting}) dried on a drying rack, holding
 * {@link WaterskinItem.Tier#BLADDER} sips; and the fired <b>clay jug</b>, clay shaped and fired, holding
 * {@link WaterskinItem.Tier#JUG} sips, which never breaks. Both fill, drink, boil and chill like a waterskin.
 */
public final class WaterCarriers {
	/** One gutting in this many of an animal sheep-sized or bigger gives a bladder. */
	public static final int BLADDER_ONE_IN = 3;
	/** The smallest body (width, blocks) a bladder comes from: a sheep's. */
	public static final float BLADDER_WIDTH = 0.85F;

	public static Item BLADDER, BLADDER_FLASK, UNFIRED_CLAY_JUG, CLAY_JUG;

	private WaterCarriers() {
	}

	static void register() {
		BLADDER = item("bladder", Item::new, new Item.Properties());
		BLADDER_FLASK = item("bladder_flask", p -> new WaterskinItem(WaterskinItem.Tier.BLADDER, p), new Item.Properties().stacksTo(1)
			.component(DataComponents.CONSUMABLE, Consumables.DEFAULT_DRINK));
		UNFIRED_CLAY_JUG = item("unfired_clay_jug", Item::new, new Item.Properties().stacksTo(16));
		CLAY_JUG = item("clay_jug", p -> new WaterskinItem(WaterskinItem.Tier.JUG, p), new Item.Properties().stacksTo(1)
			.component(DataComponents.CONSUMABLE, Consumables.DEFAULT_DRINK));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(BLADDER_FLASK);
			output.accept(CLAY_JUG);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(BLADDER);
			output.accept(UNFIRED_CLAY_JUG);
		});
	}

	private static Item item(String id, java.util.function.Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}
}
