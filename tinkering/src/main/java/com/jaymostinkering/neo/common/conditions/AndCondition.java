package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.MapCodec;

import java.util.List;

/** Passes when all its conditions pass */
public record AndCondition(List<ICondition> children) implements ICondition {
  public static final MapCodec<AndCondition> CODEC = ICondition.LIST_CODEC.xmap(AndCondition::new, AndCondition::children).fieldOf("values");

  @Override
  public boolean test(IContext context) {
    return ICondition.conditionsMatched(children, context);
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }
}
