package slimeknights.tconstruct.library.json;

import com.google.gson.JsonSyntaxException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import com.jaymostinkering.neo.attachment.AttachmentType;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.util.typed.TypedMap;

import java.util.Optional;

/** Loadable that fetches an attachment type, handling the fact they may not exist client side. */
public enum AttachmentTypeLoadable implements StringLoadable<Optional<AttachmentType<?>>> {
  /** Instance for optional attachments, which resolves to an empty option if not present client side. */
  OPTIONAL;

  /** Loadable requiring the type to exist on both sides. Note this will fail in the encoder, so only use if you can verify the attachment exists both sides. */
  public static final StringLoadable<AttachmentType<?>> REQUIRED = OPTIONAL.mapChecked((optional, error) -> {
    if (optional.isEmpty()) {
      throw error.create("Attachment type is required to exist on both client and server");
    }
    return optional.get();
  }, (type, error) -> Optional.of(type));
  /** Loadable for integer attachment types. Expected to remove on 0 and support any positive value. */
  public static final ValidatedSetRegistry<AttachmentType<?>,AttachmentType<Integer>> INTEGERS = ValidatedSetRegistry.create("Attachment type", "must be registered as an integer type.", REQUIRED);

  @Override
  public Optional<AttachmentType<?>> parseString(String value, String key, TypedMap context) {
    Identifier id = Identifier.tryParse(value);
    AttachmentType<?> type = id == null ? null : AttachmentType.byId(id);
    if (type == null) {
      throw new JsonSyntaxException("Unknown attachment type '" + value + "' at '" + key + "'");
    }
    return Optional.of(type);
  }

  @Override
  public String getString(Optional<AttachmentType<?>> optional, TypedMap context) {
    return java.util.Objects.requireNonNull(optional.orElseThrow().getId(), "Unregistered attachment type").toString();
  }

  @Override
  public Optional<AttachmentType<?>> decode(RegistryFriendlyByteBuf buffer, TypedMap context) {
    return Optional.ofNullable(AttachmentType.byId(buffer.readIdentifier()));
  }

  @Override
  public void encode(RegistryFriendlyByteBuf buffer, Optional<AttachmentType<?>> value, TypedMap context) {
    if (value.isEmpty()) {
      throw new EncoderException("Cannot encode empty attachment type");
    }
    Identifier key = value.get().getId();
    if (key == null) {
      throw new EncoderException("Cannot encode unregistered attachment type: " + value.get());
    }
    buffer.writeIdentifier(key);
  }
}
