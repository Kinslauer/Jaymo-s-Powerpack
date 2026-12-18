package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/**
 * The future's own few items. The crew armband ({@link FutureCrews#armband}): a strip of cloth in a crew's colour, given
 * by its leader when you join. No recipe and no creative tab: it is only ever handed over. Its icon is a placeholder
 * (vanilla's rabbit hide, dyed) until an art agent draws one.
 */
public final class FutureItems {
	public static final Item ARMBAND = register("crew_armband");

	private FutureItems() {
	}

	static void init() {
		// (loads the class, registering the items)
	}

	private static Item register(String id) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
	}
}
