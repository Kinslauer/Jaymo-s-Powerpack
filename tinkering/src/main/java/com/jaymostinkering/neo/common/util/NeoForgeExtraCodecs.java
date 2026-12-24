package com.jaymostinkering.neo.common.util;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;

import java.util.stream.Stream;

/** Codec helpers, as NeoForge's NeoForgeExtraCodecs */
public final class NeoForgeExtraCodecs {
  private NeoForgeExtraCodecs() {}

  /** Writes with the first codec; reads with the first, then the second if that fails */
  public static <T> Codec<T> withAlternative(Codec<T> codec, Codec<? extends T> alternative) {
    return Codec.either(codec, alternative).xmap(either -> either.map(v -> v, v -> v), Either::left);
  }

  /** Writes with the first codec; reads with the first, then the second if that fails */
  public static <T> MapCodec<T> withAlternative(MapCodec<T> codec, MapCodec<? extends T> alternative) {
    return new MapCodec<>() {
      @Override
      public <O> Stream<O> keys(DynamicOps<O> ops) {
        return Stream.concat(codec.keys(ops), alternative.keys(ops));
      }

      @Override
      public <O> DataResult<T> decode(DynamicOps<O> ops, MapLike<O> input) {
        DataResult<T> first = codec.decode(ops, input);
        if (first.isSuccess()) {
          return first;
        }
        DataResult<T> second = alternative.decode(ops, input).map(v -> v);
        return second.isSuccess() ? second : first;
      }

      @Override
      public <O> RecordBuilder<O> encode(T input, DynamicOps<O> ops, RecordBuilder<O> prefix) {
        return codec.encode(input, ops, prefix);
      }
    };
  }

  /** Exactly one of the two map codecs must match */
  public static <F, S> MapCodec<Either<F, S>> xor(MapCodec<F> first, MapCodec<S> second) {
    return new MapCodec<>() {
      @Override
      public <O> Stream<O> keys(DynamicOps<O> ops) {
        return Stream.concat(first.keys(ops), second.keys(ops));
      }

      @Override
      public <O> DataResult<Either<F, S>> decode(DynamicOps<O> ops, MapLike<O> input) {
        DataResult<F> a = first.decode(ops, input);
        DataResult<S> b = second.decode(ops, input);
        if (a.isSuccess() && b.isSuccess()) {
          return DataResult.error(() -> "Only one of the two fields may be set");
        }
        if (a.isSuccess()) {
          return a.map(Either::left);
        }
        if (b.isSuccess()) {
          return b.map(Either::right);
        }
        return DataResult.error(() -> "Neither of the two fields matched");
      }

      @Override
      public <O> RecordBuilder<O> encode(Either<F, S> input, DynamicOps<O> ops, RecordBuilder<O> prefix) {
        return input.map(f -> first.encode(f, ops, prefix), s -> second.encode(s, ops, prefix));
      }
    };
  }

  /** Exactly one of the two codecs must match */
  public static <F, S> Codec<Either<F, S>> xor(Codec<F> first, Codec<S> second) {
    return Codec.xor(first, second);
  }
}
