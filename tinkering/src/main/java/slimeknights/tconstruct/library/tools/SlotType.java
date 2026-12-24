package slimeknights.tconstruct.library.tools;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.GsonHelper;
import slimeknights.mantle.client.ResourceColorManager;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.util.typed.TypedMap;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.tools.stat.IToolStat;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Class handling slot types for modifiers
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class SlotType {
  /** Loadable for JSON */
  public static final StringLoadable<SlotType> LOADABLE = StringLoadable.DEFAULT.mapChecked((name, error) -> {
    if (!isValidName(name)) {
      throw error.create("Invalid slot type name '" + name + '\'');
    }
    return SlotType.getOrCreate(name);
  }, (type, error) -> type.getName());
  /** Codec for data components */
  public static final Codec<SlotType> CODEC = Codec.STRING.comapFlatMap(name -> {
    if (!isValidName(name)) {
      return DataResult.error(() -> "Invalid slot type name '" + name + '\'');
    }
    return DataResult.success(SlotType.getOrCreate(name));
  }, SlotType::getName);
  /** Stream codec for networking */
  public static final StreamCodec<ByteBuf,SlotType> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(name -> {
    if (!isValidName(name)) {
      throw new IllegalStateException("Invalid slot type name '" + name + '\'');
    }
    return SlotType.getOrCreate(name);
  }, SlotType::getName);

  /** Key for uppercase slot name */
  private static final String KEY_SLOT = TConstruct.makeTranslationKey("stat", "slot.");
  /** Key for uppercase slot name */
  private static final String KEY_PREFIX = KEY_SLOT + "prefix.";
  /** Key for lowercase slot name */
  private static final String KEY_UPPERCASE = KEY_SLOT + "upper.";
  /** Key for lowercase slot name */
  private static final String KEY_LOWERCASE = KEY_SLOT + "lower.";
  /** Map of instances for each name */
  private static final Map<String,SlotType> SLOT_TYPES = new HashMap<>();
  /** List of all slots in the order they were added */
  private static final List<SlotType> ALL_SLOTS = new ArrayList<>();

  /** Regex to validate slot type strings */
  private static final Pattern VALIDATOR = Pattern.compile("^[a-z0-9_]*$");

  /** Common slot type for modifiers with many levels */
  public static final SlotType UPGRADE = getOrCreate("upgrades");
  /** Slot type for protection based modifiers on armor */
  public static final SlotType DEFENSE = getOrCreate("defense");
  /** Rare slot type for powerful and rather exclusive modifiers */
  public static final SlotType ABILITY = getOrCreate("abilities");
  /** Slot type used in the soul forge */
  public static final SlotType SOUL = getOrCreate("souls");

  /** Just makes sure static initialization is done early enough */
  public static void init() {}

  /** Checks if the given slot name is valid */
  @SuppressWarnings("BooleanMethodIsAlwaysInverted")
  public static boolean isValidName(String name) {
    return VALIDATOR.matcher(name).matches();
  }

  /**
   * Gets an existing slot type, or creates it if missing.
   * Note that you will also want to define a texture for the creative modifier and JEI using {@link slimeknights.mantle.client.model.TextureMapManager}.
   * @param name     Name of the slot type
   * @return  Slot type instance for the name, only once instance for each name
   * @throws IllegalArgumentException  Error if a name is invalid
   */
  public static SlotType getOrCreate(String name) {
    if (SLOT_TYPES.containsKey(name)) {
      return SLOT_TYPES.get(name);
    }
    if (!isValidName(name)) {
      throw new IllegalArgumentException("Non [a-z0-9_] character in slot name: " + name);
    }
    SlotType type = new SlotType(name);
    SLOT_TYPES.put(name, type);
    ALL_SLOTS.add(type);
    return type;
  }

  /**
   * Gets the slot type for the given name, if present
   * @param name  Name
   * @return  Type name
   */
  @Nullable
  public static SlotType getIfPresent(String name) {
    return SLOT_TYPES.get(name);
  }

  /** Reads the slot type from the packet buffer */
  public static SlotType read(FriendlyByteBuf buffer) {
    return getOrCreate(buffer.readUtf());
  }

  /**
   * Gets a collection of all registered slot types. Persists between worlds, so a slot type existing does not mean its used
   * @return  Collection of all slot types
   */
  public static Collection<SlotType> getAllSlotTypes() {
    return ALL_SLOTS;
  }

  /** Name of this slot type, used for serialization */
  @Getter
  private final String name;
  /** Cached color of this slot type */
  private TextColor color = null;

  /** Cached text component display names */
  private Component uppercaseName, lowercaseName = null;

  /** Gets the display name for display in a title */
  public String getPrefix() {
    return KEY_PREFIX + name;
  }

  /** Gets slot count formatted for showing in a tooltip. */
  public Component format(int count) {
    return IToolStat.formatNumber(getPrefix(), getColor(), count);
  }

  /** Gets the display name for display in a sentence */
  public Component getUppercaseName() {
    if (uppercaseName == null) {
      uppercaseName = Component.translatable(KEY_UPPERCASE + name);
    }
    return uppercaseName;
  }

  /** Gets the display name for display in a sentence */
  public Component getLowercaseName() {
    if (lowercaseName == null) {
      lowercaseName = Component.translatable(KEY_LOWERCASE + name);
    }
    return lowercaseName;
  }

  /** Gets the color of this slot type */
  public TextColor getColor() {
    if (color == null) {
      color = ResourceColorManager.getTextColor(KEY_SLOT + name);
    }
    return color;
  }

  /** Writes this slot type to the packet buffer */
  public void write(FriendlyByteBuf buffer) {
    buffer.writeUtf(name);
  }

  @Override
  public String toString() {
    return "SlotType{" + name + '}';
  }

  /** Data object representing a slot type and count */
  public record SlotCount(SlotType type, int count) {
    /** Codec instance used for JEI */
    public static final Codec<SlotCount> CODEC = Codec.unboundedMap(SlotType.CODEC, ExtraCodecs.POSITIVE_INT).comapFlatMap(map -> {
      // target is a single key value pair, slot type to count
      if (map.size() == 1) {
        Map.Entry<SlotType,Integer> entry = map.entrySet().iterator().next();
        return DataResult.success(new SlotCount(entry.getKey(), entry.getValue()));
      } else {
        return DataResult.error(() -> "Cannot set multiple slot types");
      }
    }, count -> Object2IntMaps.singleton(count.type, count.count));

    /** Loadable instance used in recipes */
    public static final Loadable<SlotCount> LOADABLE = new Loadable<>() {
      @Override
      public SlotCount convert(JsonElement element, String key, TypedMap context) {
        JsonObject json = GsonHelper.convertToJsonObject(element, key);
        if (json.entrySet().size() != 1) {
          throw new JsonSyntaxException("Cannot set multiple slot types");
        }
        Entry<String,JsonElement> entry = json.entrySet().iterator().next();
        String typeString = entry.getKey();
        if (!SlotType.isValidName(typeString)) {
          throw new JsonSyntaxException("Invalid slot type name '" + typeString + "'");
        }
        SlotType slotType = SlotType.getOrCreate(typeString);
        int slots = IntLoadable.FROM_ONE.convert(entry.getValue(), "count", context);
        return new SlotCount(slotType, slots);
      }

      @Override
      public JsonElement serialize(SlotCount slots, TypedMap context) {
        JsonObject json = new JsonObject();
        json.addProperty(slots.type.getName(), slots.count);
        return json;
      }

      @Override
      public SlotCount decode(RegistryFriendlyByteBuf buffer, TypedMap context) {
        return new SlotCount(SlotType.read(buffer), buffer.readVarInt());
      }

      @Override
      public void encode(RegistryFriendlyByteBuf buffer, SlotCount slots, TypedMap context) {
        slots.type().write(buffer);
        buffer.writeVarInt(slots.count());
      }

      @Override
      public <P> LoadableField<SlotCount,P> nullableField(String key, Function<P,SlotCount> getter) {
        return new NullableSlotCountField<>(key, getter);
      }
    };

    /** Nullable field which compacts slot counts in the buffer */
    private record NullableSlotCountField<P>(String key, Function<P,SlotCount> getter) implements LoadableField<SlotCount,P> {
      @Nullable
      @Override
      public SlotCount get(JsonObject json, String key, TypedMap context) {
        return LOADABLE.getOrDefault(json, key, null, context);
      }

      @Override
      public void serializeInto(P parent, JsonObject json, TypedMap context) {
        SlotCount count = getter.apply(parent);
        if (count != null) {
          json.add(key, LOADABLE.serialize(count));
        }
      }

      @Nullable
      @Override
      public SlotCount decode(RegistryFriendlyByteBuf buffer, TypedMap context) {
        int count = buffer.readVarInt();
        if (count == 0) {
          return null;
        }
        return new SlotCount(SlotType.read(buffer), count);
      }

      @Override
      public void encode(RegistryFriendlyByteBuf buffer, P parent, TypedMap context) {
        SlotCount slotCount = getter.apply(parent);
        if (slotCount == null) {
          buffer.writeVarInt(0);
        } else {
          buffer.writeVarInt(slotCount.count);
          slotCount.type.write(buffer);
        }
      }
    }

    /**
     * Gets the type for the given slot count
     */
    @Nullable
    public static SlotType type(@Nullable SlotCount count) {
      if (count == null || count.count <= 0) {
        return null;
      }
      return count.type();
    }

    /** Gets the given type of slots from the given slot count object */
    public static int get(@Nullable SlotCount slots, SlotType type) {
      if (slots != null && slots.type() == type) {
        return slots.count();
      }
      return 0;
    }

    @Override
    public String toString() {
      return "SlotCount{" + type.name + ": " + count + '}';
    }
  }
}
