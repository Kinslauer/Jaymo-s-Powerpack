package com.jaymostinkering.neo.attachment;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Attachment access as NeoForge's IAttachmentHolder. Loom injects this into entities and block entities (see
 * fabric.mod.json), and {@code AttachmentHolderMixin} adds it when the game runs.
 */
public interface IAttachmentHolder {
  /** The value, made from the type's default if it has none yet */
  default <T> T getData(Supplier<AttachmentType<T>> type) {
    return type.get().getData((AttachmentTarget) this);
  }

  /** The value, or null if it has none */
  @Nullable
  default <T> T getExistingDataOrNull(Supplier<AttachmentType<T>> type) {
    return type.get().getExistingData((AttachmentTarget) this);
  }

  /** Whether it has a value */
  default <T> boolean hasData(Supplier<AttachmentType<T>> type) {
    return type.get().hasData((AttachmentTarget) this);
  }

  /** Sets the value, returning the old one */
  @Nullable
  default <T> T setData(Supplier<AttachmentType<T>> type, T value) {
    return type.get().setData((AttachmentTarget) this, value);
  }

  /** Removes the value, returning it */
  @Nullable
  default <T> T removeData(Supplier<AttachmentType<T>> type) {
    return type.get().removeData((AttachmentTarget) this);
  }

  /* The same by the type itself, for types read from data */

  default <T> T getData(AttachmentType<T> type) {
    return type.getData((AttachmentTarget) this);
  }

  @Nullable
  default <T> T getExistingDataOrNull(AttachmentType<T> type) {
    return type.getExistingData((AttachmentTarget) this);
  }

  default <T> boolean hasData(AttachmentType<T> type) {
    return type.hasData((AttachmentTarget) this);
  }

  @Nullable
  default <T> T setData(AttachmentType<T> type, T value) {
    return type.setData((AttachmentTarget) this, value);
  }

  @Nullable
  default <T> T removeData(AttachmentType<T> type) {
    return type.removeData((AttachmentTarget) this);
  }
}
