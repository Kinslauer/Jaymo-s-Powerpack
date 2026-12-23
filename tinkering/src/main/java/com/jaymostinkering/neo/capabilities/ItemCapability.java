package com.jaymostinkering.neo.capabilities;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Something an item stack can offer, as NeoForge's ItemCapability. Providers are registered per item; {@link #addFallback}
 * lets it read another system. A handler from an item stack works on that stack, so pass a copy when only checking.
 */
public final class ItemCapability<T, C> {
  private final String name;
  private final Map<Item, ICapabilityProvider<ItemStack, C, T>> byItem = new IdentityHashMap<>();
  private final List<ICapabilityProvider<ItemStack, C, T>> fallbacks = new ArrayList<>();

  public ItemCapability(String name) {
    this.name = name;
  }

  @Nullable
  public T getCapability(ItemStack stack) {
    return getCapability(stack, null);
  }

  @Nullable
  public T getCapability(ItemStack stack, @Nullable C context) {
    return find(stack, context, true);
  }

  /** Looks only at providers registered here, not the fallbacks */
  @Nullable
  public T getRegisteredCapability(ItemStack stack) {
    return find(stack, null, false);
  }

  @Nullable
  private T find(ItemStack stack, @Nullable C context, boolean withFallbacks) {
    if (stack.isEmpty()) {
      return null;
    }
    ICapabilityProvider<ItemStack, C, T> provider = byItem.get(stack.getItem());
    if (provider != null) {
      T found = provider.getCapability(stack, context);
      if (found != null) {
        return found;
      }
    }
    if (!withFallbacks) {
      return null;
    }
    for (ICapabilityProvider<ItemStack, C, T> fallback : fallbacks) {
      T found = fallback.getCapability(stack, context);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  void register(ICapabilityProvider<ItemStack, C, T> provider, Item item) {
    byItem.put(item, provider);
  }

  /** Adds a lookup asked when no registered provider answers */
  public void addFallback(ICapabilityProvider<ItemStack, C, T> provider) {
    fallbacks.add(provider);
  }

  /** Whether a provider was registered for this item */
  public boolean isRegistered(Item item) {
    return byItem.containsKey(item);
  }

  @Override
  public String toString() {
    return "ItemCapability[" + name + "]";
  }
}
