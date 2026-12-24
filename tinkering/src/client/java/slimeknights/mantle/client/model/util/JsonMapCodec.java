package slimeknights.mantle.client.model.util;

import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;

import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Map codec that hands the whole object to a JSON reader. Lets item model types, which the game finds by codec, be read
 * with the same JSON code Mantle and Tinkers' use for the rest of their models. Reading only: the game never writes
 * item model definitions.
 */
public final class JsonMapCodec<T> extends MapCodec<T> {
  private final Function<JsonObject, T> reader;

  private JsonMapCodec(Function<JsonObject, T> reader) {
    this.reader = reader;
  }

  /** Makes a map codec reading with the given function */
  public static <T> JsonMapCodec<T> of(Function<JsonObject, T> reader) {
    return new JsonMapCodec<>(reader);
  }

  @Override
  public <O> Stream<O> keys(DynamicOps<O> ops) {
    return Stream.empty();
  }

  @Override
  public <O> DataResult<T> decode(DynamicOps<O> ops, MapLike<O> input) {
    JsonObject json = new JsonObject();
    input.entries().forEach(pair -> ops.getStringValue(pair.getFirst()).result()
      .ifPresent(key -> json.add(key, ops.convertTo(JsonOps.INSTANCE, pair.getSecond()))));
    try {
      return DataResult.success(reader.apply(json));
    } catch (RuntimeException e) {
      String message = String.valueOf(e.getMessage());
      return DataResult.error(() -> message);
    }
  }

  @Override
  public <O> RecordBuilder<O> encode(T input, DynamicOps<O> ops, RecordBuilder<O> prefix) {
    return prefix.withErrorsFrom(DataResult.error(() -> "Item model types read through JSON cannot be written"));
  }
}
