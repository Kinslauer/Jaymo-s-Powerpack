package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.MapCodec;

/** Always passes */
public final class TrueCondition implements ICondition {
  public static final TrueCondition INSTANCE = new TrueCondition();
  public static final MapCodec<TrueCondition> CODEC = MapCodec.unit(INSTANCE);

  private TrueCondition() {}

  @Override
  public boolean test(IContext context) {
    return true;
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }

  @Override
  public String toString() {
    return "true";
  }
}
