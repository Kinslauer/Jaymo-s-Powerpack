package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Passes when an item with the name is registered */
public record ItemExistsCondition(Identifier item) implements ICondition {
  public static final MapCodec<ItemExistsCondition> CODEC = Identifier.CODEC.xmap(ItemExistsCondition::new, ItemExistsCondition::item).fieldOf("item");

  public ItemExistsCondition(String namespace, String path) {
    this(Identifier.fromNamespaceAndPath(namespace, path));
  }

  @Override
  public boolean test(IContext context) {
    return BuiltInRegistries.ITEM.containsKey(item);
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }
}
