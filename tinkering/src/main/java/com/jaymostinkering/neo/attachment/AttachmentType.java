package com.jaymostinkering.neo.attachment;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Data kept on an entity, block entity, chunk or level, as NeoForge's AttachmentType, stored with Fabric's data
 * attachments. Unlike Fabric's initializer, the default value can look at what it is attached to.
 */
public final class AttachmentType<T> {
  private final Function<AttachmentTarget, T> defaultValue;
  @Nullable
  private final Codec<T> codec;
  private final boolean copyOnDeath;
  @Nullable
  private final StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec;
  @Nullable
  private net.fabricmc.fabric.api.attachment.v1.AttachmentType<T> fabric;
  @Nullable
  private Identifier id;
  /** Every registered type by id, standing in for NeoForge's attachment type registry */
  private static final java.util.Map<Identifier, AttachmentType<?>> BY_ID = new java.util.concurrent.ConcurrentHashMap<>();

  /** The registered type with the id, or null if there is none */
  @Nullable
  public static AttachmentType<?> byId(Identifier id) {
    return BY_ID.get(id);
  }

  /** The id this was registered under, or null before it is registered */
  @Nullable
  public Identifier getId() {
    return id;
  }

  private AttachmentType(Builder<T> builder) {
    this.defaultValue = builder.defaultValue;
    this.codec = builder.codec;
    this.copyOnDeath = builder.copyOnDeath;
    this.streamCodec = builder.streamCodec;
  }

  public static <T> Builder<T> builder(Function<AttachmentTarget, T> defaultValue) {
    return new Builder<>(defaultValue);
  }

  public static <T> Builder<T> builder(Supplier<T> defaultValue) {
    return new Builder<>(target -> defaultValue.get());
  }

  /** Creates the Fabric attachment under the given id; called once by the register */
  public AttachmentType<T> bind(Identifier id) {
    if (fabric == null) {
      this.id = id;
      BY_ID.put(id, this);
      fabric = AttachmentRegistry.create(id, builder -> {
        if (codec != null) {
          builder.persistent(codec);
        }
        if (copyOnDeath) {
          builder.copyOnDeath();
        }
        if (streamCodec != null) {
          builder.syncWith(streamCodec, AttachmentSyncPredicate.all());
        }
      });
    }
    return this;
  }

  /** The Fabric attachment */
  public net.fabricmc.fabric.api.attachment.v1.AttachmentType<T> fabric() {
    if (fabric == null) {
      throw new IllegalStateException("Attachment type used before it was registered");
    }
    return fabric;
  }

  /** The value on the target, made from the default if it has none yet */
  public T getData(AttachmentTarget target) {
    T value = target.getAttached(fabric());
    if (value == null) {
      value = defaultValue.apply(target);
      target.setAttached(fabric(), value);
    }
    return value;
  }

  /** The value on the target, or null if it has none; never makes the default */
  @Nullable
  public T getExistingData(AttachmentTarget target) {
    return target.getAttached(fabric());
  }

  /** Whether the target has a value */
  public boolean hasData(AttachmentTarget target) {
    return target.hasAttached(fabric());
  }

  /** Sets the value on the target, returning the old one */
  @Nullable
  public T setData(AttachmentTarget target, T value) {
    return target.setAttached(fabric(), value);
  }

  /** Removes the value from the target, returning it */
  @Nullable
  public T removeData(AttachmentTarget target) {
    return target.removeAttached(fabric());
  }

  public static final class Builder<T> {
    private final Function<AttachmentTarget, T> defaultValue;
    @Nullable
    private Codec<T> codec;
    private boolean copyOnDeath;
    @Nullable
    private StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec;

    private Builder(Function<AttachmentTarget, T> defaultValue) {
      this.defaultValue = defaultValue;
    }

    /** Saves the value with the target */
    public Builder<T> serialize(Codec<T> codec) {
      this.codec = codec;
      return this;
    }

    /** Keeps the value when a player respawns */
    public Builder<T> copyOnDeath() {
      this.copyOnDeath = true;
      return this;
    }

    /** Sends the value to every client that sees the target */
    public Builder<T> sync(StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec) {
      this.streamCodec = streamCodec;
      return this;
    }

    public AttachmentType<T> build() {
      return new AttachmentType<>(this);
    }
  }
}
