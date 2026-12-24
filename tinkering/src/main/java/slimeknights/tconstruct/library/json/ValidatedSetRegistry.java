package slimeknights.tconstruct.library.json;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import slimeknights.mantle.data.loadable.ErrorFactory;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.util.typed.TypedMap;

import java.util.HashSet;
import java.util.Set;

/** Wrapper around a {@link Loadable} that only allows a specific set of values. Useful for type registries such as {@link com.jaymostinkering.neo.attachment.AttachmentType} to ensure its a specific type. */
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class ValidatedSetRegistry<P,T extends P> implements Loadable<T> {
  private final Set<T> valid = new HashSet<>();
  private final String name;
  private final String errorMessage;
  private final Loadable<P> parent;

  /** Creates a new instance from a loadable. */
  public static <P, T extends P> ValidatedSetRegistry<P, T> create(String name, String errorMessage, Loadable<P> parent) {
    return new ValidatedSetRegistry<>(name, errorMessage, parent);
  }

  /** Creates a new instance from a string loadable. */
  public static <P, T extends P> ValidatedSetRegistry.AsString<P, T> create(String name, String errorMessage, StringLoadable<P> parent) {
    return new ValidatedSetRegistry.AsString<>(name, errorMessage, parent);
  }

  /** Creates a new instance from a record loadable. */
  public static <P, T extends P> ValidatedSetRegistry.AsRecord<P, T> create(String name, String errorMessage, RecordLoadable<P> parent) {
    return new ValidatedSetRegistry.AsRecord<>(name, errorMessage, parent);
  }

  /** Registers the given value as valid */
  public synchronized T register(T value) {
    valid.add(value);
    return value;
  }

  /** Checks if the given value is valid */
  @SuppressWarnings("SuspiciousMethodCalls")
  public boolean isValid(P value) {
    return valid.contains(value);
  }

  /**
   * Validates the given value is a member of the valid set, casting if so.
   * Can validate either direction since type extends the parent type.
   */
  @SuppressWarnings("unchecked")
  protected T validate(P value, ErrorFactory error) {
    if (isValid(value)) {
      return (T) value;
    }
    throw error.create("Invalid " + name + " " + value + ": " + errorMessage);
  }

  @Override
  public T convert(JsonElement element, String key, TypedMap context) {
    return validate(parent.convert(element, key, context), ErrorFactory.JSON_SYNTAX_ERROR);
  }

  @Override
  public JsonElement serialize(T object, TypedMap context) {
    return parent.serialize(validate(object, ErrorFactory.RUNTIME), context);
  }

  @Override
  public T decode(RegistryFriendlyByteBuf buffer, TypedMap context) {
    return validate(parent.decode(buffer, context), ErrorFactory.DECODER_EXCEPTION);
  }

  @Override
  public void encode(RegistryFriendlyByteBuf buffer, T value, TypedMap context) {
    parent.encode(buffer, validate(value, ErrorFactory.ENCODER_EXCEPTION), context);
  }

  /** Instance as a string loadable. */
  public static class AsString<P, T extends P> extends ValidatedSetRegistry<P,T> implements StringLoadable<T> {
    private final StringLoadable<P> parent;
    protected AsString(String name, String errorMessage, StringLoadable<P> parent) {
      super(name, errorMessage, parent);
      this.parent = parent;
    }

    @Override
    public T parseString(String value, String key, TypedMap context) {
      return validate(parent.parseString(value, key, context), ErrorFactory.JSON_SYNTAX_ERROR);
    }

    @Override
    public String getString(T object, TypedMap context) {
      return parent.getString(validate(object, ErrorFactory.RUNTIME), context);
    }
  }

  /** Instance as a record loadable. */
  public static class AsRecord<P, T extends P> extends ValidatedSetRegistry<P,T> implements RecordLoadable<T> {
    private final RecordLoadable<P> parent;
    protected AsRecord(String name, String errorMessage, RecordLoadable<P> parent) {
      super(name, errorMessage, parent);
      this.parent = parent;
    }

    @Override
    public T deserialize(JsonObject json, TypedMap context) {
      return validate(parent.deserialize(json, context), ErrorFactory.JSON_SYNTAX_ERROR);
    }

    @Override
    public void serializeInto(T object, JsonObject json, TypedMap context) {
      parent.serializeInto(validate(object, ErrorFactory.RUNTIME), json, context);
    }
  }
}
