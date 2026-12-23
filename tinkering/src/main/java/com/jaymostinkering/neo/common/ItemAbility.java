package com.jaymostinkering.neo.common;

import com.mojang.serialization.Codec;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Something a tool can do, such as strip logs or sweep, as NeoForge's ItemAbility. Items say what they can do by
 * implementing {@link Holder}; other items fall back to {@link ItemAbilities#defaultCan}.
 */
public final class ItemAbility {
  private static final Map<String, ItemAbility> BY_NAME = new ConcurrentHashMap<>();
  public static final Codec<ItemAbility> CODEC = Codec.STRING.xmap(ItemAbility::get, ItemAbility::name);

  private final String name;

  private ItemAbility(String name) {
    this.name = name;
  }

  /** Gets or makes the ability with this name */
  public static ItemAbility get(String name) {
    return BY_NAME.computeIfAbsent(name, ItemAbility::new);
  }

  public String name() {
    return name;
  }

  /** Whether the stack can do this */
  public static boolean canPerform(ItemStack stack, ItemAbility ability) {
    if (stack.isEmpty()) {
      return false;
    }
    if (stack.getItem() instanceof Holder holder) {
      return ItemAbility.canPerform(holder, stack, ability);
    }
    return ItemAbilities.defaultCan(stack, ability);
  }

  @Override
  public String toString() {
    return "ItemAbility[" + name + "]";
  }

  /** An item that says which abilities it has */
  public interface Holder {
    boolean canPerformAction(ItemStack stack, ItemAbility ability);
  }
}
