package com.jaymostinkering.client.jei;

import com.google.common.base.Suppliers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Burn times for JEI's fuel page. The game keeps most burn times as data that only the server reads, so this reads them
 * from the data the game ships with, the same way JEI does for its furnace pages.
 */
public final class ClientFuel {
	/** Stands for a fuel whose burn time the game's own data does not name, as for one a data pack adds */
	public static final int UNKNOWN = -1;

	/** The game's own data, built on first use and kept: it is the same for every world */
	private static final Supplier<HolderLookup.Provider> VANILLA_DATA =
		Suppliers.memoize(() -> VanillaRegistries.createReloadableLookup(VanillaRegistries.createWorldLookup()));

	private ClientFuel() {
	}

	/** Burn time in ticks: 0 for an item that is no fuel, {@link #UNKNOWN} for a fuel with an unknown time */
	public static int burnTime(ItemStack stack) {
		if (!stack.has(DataComponents.COOKING_FUEL)) {
			return 0;
		}
		// no furnace block in the context, as the smeltery's heater asks without one too
		LootContext context = new LootContext(new LootParams(null, ContextMap.EMPTY, Map.of(), 0), RandomSource.create(), VANILLA_DATA.get());
		return ResolvableInt.getFromItem(stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, UNKNOWN);
	}
}
