package com.jaymostinkering.neo.common.loot;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

import java.util.List;
import java.util.function.BiFunction;

/** Loot function helpers that 26.3 dropped */
public final class LootFunctions {
  private LootFunctions() {}

  /** Runs the functions one after another, as the old {@code LootItemFunctions.compose} */
  public static BiFunction<ItemStack, LootContext, ItemStack> compose(List<LootItemFunction> functions) {
    if (functions.isEmpty()) {
      return (stack, context) -> stack;
    }
    List<LootItemFunction> copy = List.copyOf(functions);
    return (stack, context) -> {
      for (LootItemFunction function : copy) {
        stack = function.apply(stack, context);
      }
      return stack;
    };
  }
}
