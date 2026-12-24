package com.jaymostinkering.neo.client.model.data;

import java.util.function.Predicate;

/** A key for a value in {@link ModelData}, as NeoForge's ModelProperty; the predicate says which values are allowed */
public class ModelProperty<T> implements Predicate<T> {
  private final Predicate<T> predicate;

  public ModelProperty() {
    this(value -> true);
  }

  public ModelProperty(Predicate<T> predicate) {
    this.predicate = predicate;
  }

  @Override
  public boolean test(T value) {
    return predicate.test(value);
  }
}
