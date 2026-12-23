package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.MapCodec;

/** Never passes */
public final class FalseCondition implements ICondition {
  public static final FalseCondition INSTANCE = new FalseCondition();
  public static final MapCodec<FalseCondition> CODEC = MapCodec.unit(INSTANCE);

  private FalseCondition() {}

  @Override
  public boolean test(IContext context) {
    return false;
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }

  @Override
  public String toString() {
    return "false";
  }
}
