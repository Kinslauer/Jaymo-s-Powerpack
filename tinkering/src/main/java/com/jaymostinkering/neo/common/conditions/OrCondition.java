package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.MapCodec;

import java.util.List;

/** Passes when any of its conditions pass */
public record OrCondition(List<ICondition> values) implements ICondition {
  public static final MapCodec<OrCondition> CODEC = ICondition.LIST_CODEC.xmap(OrCondition::new, OrCondition::values).fieldOf("values");

  @Override
  public boolean test(IContext context) {
    for (ICondition child : values) {
      if (child.test(context)) {
        return true;
      }
    }
    return false;
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }
}
