package slimeknights.tconstruct.library.json;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import slimeknights.mantle.data.loadable.ErrorFactory;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.field.ContextKey;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.mantle.util.typed.TypedMap;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

/**
 * Loadable for {@link TypedDataComponent}. Exists largely as there is no existing codec.
 * @see TypedDataComponent#STREAM_CODEC
 */
public enum TypedDataComponentLoadable implements RecordLoadable<TypedDataComponent<?>> {
  /** Supports any data component */
  ANY;

  /** Supports only data components not {@link ToolStack#isDisallowed(DataComponentType)}. */
  public static final RecordLoadable<TypedDataComponent<?>> ALLOWED = ANY.validate((component, error) -> {
    if (ToolStack.isDisallowed(component.type())) {
      throw error.create("Component " + Loadables.DATA_COMPONENT_TYPE.getString(component.type()) + " cannot be modified directly on tools.");
    }
    return component;
  });

  @Override
  public TypedDataComponent<?> deserialize(JsonObject json, TypedMap context) {
    DataComponentType<?> type = Loadables.DATA_COMPONENT_TYPE.getIfPresent(json, "component", context);
    if (type.codec() == null) {
      throw new JsonSyntaxException(type + " is not a persistent component");
    }
    return deserialize(json, type, context);
  }

  /** Parses a component with proper generics */
  private <T> TypedDataComponent<T> deserialize(JsonObject json, DataComponentType<T> type, TypedMap context) {
    T value = JsonHelper.parse(ContextKey.createRegistryOps(context, ErrorFactory.JSON_SYNTAX_ERROR), type.codecOrThrow(), json);
    return new TypedDataComponent<>(type, value);
  }

  @Override
  public void serializeInto(TypedDataComponent<?> object, JsonObject json, TypedMap context) {
    serializeGeneric(object, json, context);
  }

  /** Serializes a component with proper generics */
  private <T> void serializeGeneric(TypedDataComponent<T> object, JsonObject json, TypedMap context) {
    DataComponentType<T> type = object.type();
    json.add("component", Loadables.DATA_COMPONENT_TYPE.serialize(type));
    json.add("value", JsonHelper.serialize(ContextKey.createRegistryOps(context, ErrorFactory.RUNTIME), type.codecOrThrow(), object.value()));
  }

  @Override
  public TypedDataComponent<?> decode(RegistryFriendlyByteBuf buffer, TypedMap context) {
    return TypedDataComponent.STREAM_CODEC.decode(buffer);
  }

  @Override
  public void encode(RegistryFriendlyByteBuf buffer, TypedDataComponent<?> value, TypedMap context) {
    TypedDataComponent.STREAM_CODEC.encode(buffer, value);
  }
}
