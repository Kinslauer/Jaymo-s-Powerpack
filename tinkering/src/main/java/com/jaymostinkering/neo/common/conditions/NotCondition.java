package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.MapCodec;

/** Passes when its condition fails */
public record NotCondition(ICondition value) implements ICondition {
  public static final MapCodec<NotCondition> CODEC = ICondition.CODEC.xmap(NotCondition::new, NotCondition::value).fieldOf("value");

  @Override
  public boolean test(IContext context) {
    return !value.test(context);
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }
}
