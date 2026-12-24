package slimeknights.tconstruct.library.resource;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import slimeknights.mantle.registration.object.IdAwareObject;

import javax.annotation.Nullable;
import java.util.function.Function;

/**
 * Represents a type specific ID of an object. Unlike {@link net.minecraft.resources.Identifier}, provides additional validation.
 * Intentionally distinct from {@link net.minecraft.resources.ResourceKey} for two reasons: makes it easier to add helpers and makes it clear vanilla registry methods do not work.
 * Note for compatability with previous ID expectations, you should override {@code #toString()} to return {@link Identifier#toString()}.
 */
public interface ResourceId<T> extends IdAwareObject, Comparable<ResourceId<T>> {
  /* Helpers */

  /** Gets the namespace for this ID */
  default String getNamespace() {
    return id().getNamespace();
  }

  /** Gets the path for this ID */
  default String getPath() {
    return id().getPath();
  }

  @Override
  default int compareTo(ResourceId<T> other) {
    return id().compareTo(other.id());
  }

  /* Constructors */

  /** Creates a resource ID of the given type */
  static <T> ResourceId<T> create(Identifier id) {
    return new GenericResourceId<>(id);
  }

  /** Creates a resource ID from the given domain and name */
  static <T> ResourceId<T> build(String domain, String name) {
    return create(Identifier.fromNamespaceAndPath(domain, name));
  }

  /**
   * Creates a resource ID from the given string
   * @throws net.minecraft.IdentifierException if invalid.
   */
  static <T> ResourceId<T> parse(String string) {
    return create(Identifier.parse(string));
  }

  /** Creates a resource ID from the given string, returning null if invalid */
  @Nullable
  static <T> ResourceId<T> tryParse(String string) {
    Identifier location = Identifier.tryParse(string);
    return location == null ? null : create(location);
  }


  /* Codecs */

  /** Creates a codec for a resource ID */
  static <T extends ResourceId<?>> Codec<T> codec(Function<Identifier,T> constructor) {
    return Identifier.CODEC.xmap(constructor, ResourceId::id);
  }

  /** Gets a codec for a generic resource ID using {@link #create(Identifier)} */
  @SuppressWarnings("unchecked")
  static <T> Codec<ResourceId<T>> codec() {
    return (Codec<ResourceId<T>>) GenericResourceId.CODEC;
  }

  /** Creates a stream codec for a resource ID */
  static <T extends ResourceId<?>> StreamCodec<ByteBuf,T> streamCodec(Function<Identifier,T> constructor) {
    return Identifier.STREAM_CODEC.map(constructor, ResourceId::id);
  }

  /** Gets a stream codec for a generic resource ID using {@link #create(Identifier)} */
  @SuppressWarnings("unchecked")
  static <T> StreamCodec<ByteBuf,ResourceId<T>> streamCodec() {
    return (StreamCodec<ByteBuf,ResourceId<T>>) GenericResourceId.STREAM_CODEC; 
  }
}
