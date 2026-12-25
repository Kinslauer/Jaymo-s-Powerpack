package com.jaymostinkering.neo.common.conditions;

import java.util.List;

/** Short names for the built-in load conditions, as NeoForge's IConditionBuilder */
public interface IConditionBuilder {
  default ICondition and(ICondition... values) {
    return new AndCondition(List.of(values));
  }

  default ICondition FALSE() {
    return FalseCondition.INSTANCE;
  }

  default ICondition TRUE() {
    return TrueCondition.INSTANCE;
  }

  default ICondition not(ICondition value) {
    return new NotCondition(value);
  }

  default ICondition or(ICondition... values) {
    return new OrCondition(List.of(values));
  }

  default ICondition itemExists(String namespace, String path) {
    return new ItemExistsCondition(namespace, path);
  }

  default ICondition modLoaded(String modid) {
    return new ModLoadedCondition(modid);
  }
}
