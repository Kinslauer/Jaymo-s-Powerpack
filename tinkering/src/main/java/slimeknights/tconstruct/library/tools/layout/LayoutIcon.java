package slimeknights.tconstruct.library.tools.layout;

import slimeknights.mantle.data.loadable.field.ContextKey;
import slimeknights.mantle.util.typed.TypedMap;
import com.google.common.annotations.VisibleForTesting;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.JsonSyntaxException;
import lombok.RequiredArgsConstructor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import slimeknights.mantle.data.loadable.common.ItemStackLoadable;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;

import javax.annotation.Nullable;

/** Data holder for a button icon, currently supports item stack icons and pattern icons */
public abstract class LayoutIcon {
  /** JSON serializer for a layout button icon */
  public static final Serializer SERIALIZER = new Serializer();

  /** Empty icon, used primarily as a fallback */
  public static final LayoutIcon EMPTY = new LayoutIcon() {
    @Nullable
    @Override
    public <T> T getValue(Class<T> clazz) {
      return null;
    }

    @Override
    public void write(RegistryFriendlyByteBuf buffer) {
      buffer.writeEnum(Type.EMPTY);
    }

    @Override
    public JsonObject toJson() {
      return new JsonObject();
    }
  };

  /** Creates a stack icon */
  public static LayoutIcon ofItem(ItemStack stack) {
    return new ItemStackIcon(ItemStackTemplate.fromNonEmptyStack(stack));
  }

  /** Creates an icon from a pattern */
  public static LayoutIcon ofPattern(Pattern pattern) {
    return new PatternIcon(pattern);
  }

  /** Gets the value of this icon, done this way to separate the drawing logic out */
  @Nullable
  public abstract <T> T getValue(Class<T> clazz);

  /** Reads the button icon from the buffer */
  public static LayoutIcon read(RegistryFriendlyByteBuf buffer) {
    Type type = buffer.readEnum(Type.class);
    return switch (type) {
      case EMPTY -> EMPTY;
      case ITEM -> new ItemStackIcon(ItemStackTemplate.STREAM_CODEC.decode(buffer));
      case PATTERN -> {
        Pattern pattern = Pattern.create(buffer.readIdentifier());
        yield new PatternIcon(pattern);
      }
    };
  }

  /** Writes this to the packet buffer */
  public abstract void write(RegistryFriendlyByteBuf buffer);

  /** Writes this object to json */
  public abstract JsonObject toJson();

  /** Icon drawing an item stack. Layouts load before item components are bound, so the stack is made on first use */
  @RequiredArgsConstructor @VisibleForTesting
  protected static class ItemStackIcon extends LayoutIcon {
    private final ItemStackTemplate template;
    @Nullable
    private ItemStack stack;

    @SuppressWarnings("unchecked")
    @Nullable
    @Override
    public <T> T getValue(Class<T> clazz) {
      if (clazz == ItemStack.class) {
        if (stack == null) {
          stack = template.create();
        }
        return (T) stack;
      }
      return null;
    }

    @Override
    public void write(RegistryFriendlyByteBuf buffer) {
      buffer.writeEnum(Type.ITEM);
      ItemStackTemplate.STREAM_CODEC.encode(buffer, template);
    }

    @Override
    public JsonObject toJson() {
      JsonObject json = new JsonObject();
      ItemStackLoadable.REQUIRED_ITEM_TEMPLATE_DATA.serializeInto(template, json, registryContext());
      return json;
    }
  }

  /** Icon drawing a static patttern sprite */
  @RequiredArgsConstructor @VisibleForTesting
  protected static class PatternIcon extends LayoutIcon {
    private final Pattern pattern;

    @SuppressWarnings("unchecked")
    @Nullable
    @Override
    public <T> T getValue(Class<T> clazz) {
      if (clazz == Pattern.class) {
        return (T) pattern;
      }
      return null;
    }

    @Override
    public void write(RegistryFriendlyByteBuf buffer) {
      buffer.writeEnum(Type.PATTERN);
      buffer.writeIdentifier(pattern.id());
    }

    @Override
    public JsonObject toJson() {
      JsonObject json = new JsonObject();
      json.addProperty("pattern", pattern.toString());
      return json;
    }
  }

  /** enum of icon types for serialization */
  private enum Type {
    EMPTY,
    ITEM,
    PATTERN
  }

  /** Context for reading and writing an icon's stack, as its components are parsed with the registries */
  private static TypedMap registryContext() {
    return ContextKey.lookupContext(StationSlotLayoutLoader.getInstance().getRegistryLookup()).build();
  }

  /** Serializer class */
  protected static class Serializer implements JsonSerializer<LayoutIcon>, JsonDeserializer<LayoutIcon> {
    @Override
    public LayoutIcon deserialize(JsonElement json, java.lang.reflect.Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
      JsonObject object = GsonHelper.convertToJsonObject(json, "button_icon");
      if (object.has("pattern")) {
        Pattern pattern = Pattern.LOADABLE.getIfPresent(object, "pattern");
        return new PatternIcon(pattern);
      }
      if (object.has("item")) {
        return new ItemStackIcon(ItemStackLoadable.REQUIRED_ITEM_TEMPLATE_DATA.deserialize(object, registryContext()));
      }
      // not sure why this would be needed, but might as well
      if (object.entrySet().isEmpty()) {
        return EMPTY;
      }
      throw new JsonSyntaxException("LayoutButtonIcon must have either pattern or item");
    }

    @Override
    public JsonElement serialize(LayoutIcon icon, java.lang.reflect.Type typeOfSrc, JsonSerializationContext context) {
      return icon.toJson();
    }
  }
}
