package com.jaymostinkering.neo.common.conditions;

import java.util.List;

/** Something that only loads when its conditions pass, as NeoForge's WithConditions */
public record WithConditions<A>(List<ICondition> conditions, A carrier) {
  public WithConditions(A carrier, ICondition... conditions) {
    this(List.of(conditions), carrier);
  }
}
