package com.jaymostinkering.neo.common;

import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

/**
 * Stands in for NeoForge's {@code getBurnTime} override: in 26.3 burn time is the {@link DataComponents#COOKING_FUEL}
 * component. Mantle shares one properties object between items, so the component is added only for the item being
 * built: call {@link #burn} before {@code super(...)} and run what it returns after.
 */
public final class Fuel {
  private Fuel() {}

  /** Adds a fixed burn time to the properties and returns the step that takes it off again */
  public static Runnable burn(Item.Properties properties, int burnTime) {
    DataComponentInitializers.Initializer<Item> before = properties.componentInitializer;
    if (burnTime > 0) {
      properties.component(DataComponents.COOKING_FUEL, of(burnTime));
    }
    return () -> properties.componentInitializer = before;
  }

  /** Fuel component burning for the given number of ticks at the normal speed */
  public static CookingFuel of(int burnTime) {
    return new CookingFuel(new ResolvableInt.Constant(burnTime), ResolvableFloat.fromKey(ContextFloatProviders.COOKING_DEFAULT_SPEED_MULTIPLIER));
  }
}
