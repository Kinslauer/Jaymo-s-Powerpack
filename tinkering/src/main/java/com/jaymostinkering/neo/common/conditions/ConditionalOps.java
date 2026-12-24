package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.stream.Stream;

/**
 * Carries a condition context alongside a set of dynamic ops, as NeoForge's ConditionalOps. The game's registry ops
 * can't be extended, so the context is remembered against the ops instance instead: {@link #create} notes it and
 * returns the same ops, and {@link #retrieveContext()} reads it back while decoding.
 */
public final class ConditionalOps {
  private static final Map<DynamicOps<?>, ICondition.IContext> CONTEXTS = Collections.synchronizedMap(new WeakHashMap<>());

  private ConditionalOps() {}

  /** Notes the context for these ops and returns them */
  public static <T, O extends DynamicOps<T>> O create(O ops, ICondition.IContext context) {
    CONTEXTS.put(ops, context);
    return ops;
  }

  /** The context noted for these ops, or {@link ICondition.IContext#EMPTY} */
  public static ICondition.IContext getContext(DynamicOps<?> ops) {
    return CONTEXTS.getOrDefault(ops, ICondition.IContext.EMPTY);
  }

  /** A map codec that reads nothing and gives the context of the ops it's decoded with */
  public static MapCodec<ICondition.IContext> retrieveContext() {
    return new MapCodec<>() {
      @Override
      public <T> Stream<T> keys(DynamicOps<T> ops) {
        return Stream.empty();
      }

      @Override
      public <T> DataResult<ICondition.IContext> decode(DynamicOps<T> ops, MapLike<T> input) {
        return DataResult.success(getContext(ops));
      }

      @Override
      public <T> RecordBuilder<T> encode(ICondition.IContext input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
        return prefix;
      }
    };
  }
}
