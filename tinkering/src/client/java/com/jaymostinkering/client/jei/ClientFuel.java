package com.jaymostinkering.client.jei;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.predicates.LootPredicates;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * Burn times for JEI's fuel page. The game keeps most burn times as data that only the server reads, so this reads them
 * from the data the game ships with, the same way JEI does for its furnace pages.
 */
public final class ClientFuel {
	/** Stands for a fuel whose burn time the game's own data does not name, as for one a data pack adds */
	public static final int UNKNOWN = -1;

	/** The world {@link #burnTimes} was built for */
	private static HolderLookup.@Nullable Provider world;
	/** The game's own number data, which holds the burn times */
	private static HolderLookup.@Nullable Provider burnTimes;

	private ClientFuel() {
	}

	/**
	 * The game's own burn times, on top of the enchantments of the world joined, which the conditions among them ask for.
	 * Built once for each world joined, and no more than that: the game's whole world data can't be built from its code
	 * once another mod has put biomes of its own in the overworld
	 */
	private static HolderLookup.Provider burnTimes() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			throw new IllegalStateException("Burn times are asked for outside a world");
		}
		HolderLookup.Provider joined = connection.registryAccess();
		if (burnTimes == null || world != joined) {
			burnTimes = new RegistrySetBuilder().add(Registries.PREDICATE, LootPredicates::bootstrap)
				.add(Registries.CONTEXT_INT_PROVIDER, ContextIntProviders::bootstrap)
				.build(joined);
			world = joined;
		}
		return burnTimes;
	}

	/** Burn time in ticks: 0 for an item that is no fuel, {@link #UNKNOWN} for a fuel with an unknown time */
	public static int burnTime(ItemStack stack) {
		if (!stack.has(DataComponents.COOKING_FUEL)) {
			return 0;
		}
		// no furnace block in the context, as the smeltery's heater asks without one too
		LootContext context = new LootContext(new LootParams(null, ContextMap.EMPTY, Map.of(), 0), RandomSource.create(), burnTimes());
		return ResolvableInt.getFromItem(stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, UNKNOWN);
	}
}
