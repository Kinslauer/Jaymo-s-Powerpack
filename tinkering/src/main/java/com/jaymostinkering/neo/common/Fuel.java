package com.jaymostinkering.neo.common;

import org.jspecify.annotations.Nullable;
import java.util.Optional;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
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

  /**
   * Burn time of the stack in ticks, 0 if it is no fuel. The game keeps most burn times as data only a server world can
   * read, so on the client a fuel whose time is not a plain number reads as {@link #UNKNOWN_ON_CLIENT}.
   */
  public static int burnTime(ItemStack stack, @Nullable Level level) {
    CookingFuel fuel = stack.get(DataComponents.COOKING_FUEL);
    if (fuel == null) {
      return 0;
    }
    if (fuel.burnTime() instanceof ResolvableInt.Constant constant) {
      return constant.value();
    }
    if (level instanceof ServerLevel server) {
      LootContext context = new LootContext.Builder(new LootParams.Builder(server).create(LootContextParamSets.EMPTY)).create(Optional.empty());
      return fuel.burnTime().get(context, 0);
    }
    return UNKNOWN_ON_CLIENT;
  }

  /** Stands for "a fuel, the server knows how long it burns": the burn time of one smelted item */
  public static final int UNKNOWN_ON_CLIENT = 200;

  /** Fuel component burning for the given number of ticks at the normal speed */
  public static CookingFuel of(int burnTime) {
    return new CookingFuel(new ResolvableInt.Constant(burnTime), ResolvableFloat.fromKey(ContextFloatProviders.COOKING_DEFAULT_SPEED_MULTIPLIER));
  }
}
