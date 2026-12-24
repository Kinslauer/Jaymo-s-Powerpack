package slimeknights.tconstruct.library.materials;

import com.mojang.brigadier.StringReader;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.netty.buffer.ByteBuf;
import net.minecraft.IdentifierException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.data.loadable.ErrorFactory;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.mantle.data.loadable.field.ContextKey;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.tconstruct.library.resource.ResourceLocationUtils;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

import javax.annotation.Nullable;

/** Represents a material that possibly has a variant. Variants are simply a different texture with the same material properties */
public sealed interface MaterialVariantId permits MaterialId, MaterialVariantIdImpl {
  /** Loader instance for shared */
  Loadable<MaterialVariantId> LOADABLE = StringLoadable.DEFAULT.mapChecked(MaterialVariantId::parse, (id, error) -> id.toString());
  /** Context key to include material context in loadables. */
  ContextKey<MaterialVariantId> CONTEXT_KEY = new ContextKey<>("material_variant");
  /** Codec instance for JSON */
  Codec<MaterialVariantId> CODEC = Codec.STRING.comapFlatMap(text -> {
    MaterialVariantId location = tryParse(text);
    if (location == null) {
      return DataResult.error(() -> "Expected a material variant ID, was '" + text + "'");
    }
    return DataResult.success(location);
  }, MaterialVariantId::toString);
  /** Stream codec instance for network buffer */
  StreamCodec<ByteBuf,MaterialVariantId> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(text -> MaterialVariantId.parse(text, ErrorFactory.DECODER_EXCEPTION), MaterialVariantId::toString);
  /** Data accessor for an entity to store a material */
  EntityDataSerializer<MaterialVariantId> DATA_ACCESSOR = EntityDataSerializer.forValueType(STREAM_CODEC);

  /** Variant ID that will match normal {@link MaterialId} with no variant, to allow checking for non-variant materials specifically. */
  String DEFAULT_VARIANT = "default";

  /** Gets the material ID */
  MaterialId material();

  /** Gets the variant */
  String variant();

  /** Returns true if this ID has a variant */
  boolean hasVariant();

  /** Checks if this is the default variant */
  default boolean isDefaultVariant() {
    return DEFAULT_VARIANT.equals(variant());
  }

  /** Replaces the default variant with the ID by itself */
  default MaterialVariantId normalizeVariant() {
    if (isDefaultVariant()) {
      return material();
    }
    return this;
  }

  /**
   * Gets the path for this material
   * @param separator  Variant separator
   * @return  Resource location path
   */
  Identifier getLocation(char separator);

  /** Gets the texture suffix for this material */
  String getSuffix();


  /* Match methods */

  /** Checks if two material variants match. If this has no variant, matches any variant of the same material */
  boolean matchesVariant(MaterialVariantId other);

  /** Checks if two material variants match. If this has no variant, matches any variant of the same material */
  default boolean matchesVariant(MaterialVariant other) {
    return matchesVariant(other.id());
  }

  /** Checks if two material variants match. If this has no variant, matches any variant of the same material */
  default boolean matchesVariant(ItemStack stack) {
    return matchesVariant(IMaterialItem.getMaterialFromStack(stack));
  }

  /** Checks if two material variants match */
  default boolean sameId(MaterialVariantId other) {
    return this.material().equals(other.material());
  }

  /** Checks if two material variants match */
  default boolean sameId(MaterialVariant other) {
    return this.material().equals(other.material());
  }

  /** Checks if two material variants match */
  default boolean sameVariant(MaterialVariantId other) {
    return this.sameId(other) && this.variant().equals(other.variant());
  }

  /** Checks if two material variants match */
  default boolean sameVariant(MaterialVariant other) {
    return sameVariant(other.id());
  }


  /* Constructors */

  /** Creates a material variant instance */
  static MaterialVariantId create(String domain, String path, String variant) {
    return create(MaterialId.create(domain, path), variant);
  }

  /** Creates a material variant instance */
  static MaterialVariantId create(MaterialId id, String variant) {
    if (variant.isEmpty()) {
      return id;
    }
    if (!Identifier.isValidPath(variant)) {
      throw new IdentifierException("Non [a-z0-9/._-] character in variant of material variant ID: " + id + "#" + variant);
    }
    return new MaterialVariantIdImpl(id, variant);
  }


  /* Parsing */

  /**
   * Attempts to parse the variant ID from the given string.
   * @param defaultDomain  Domain to use if unspecified in the string
   * @param string         String to parse
   * @return Variant ID, or null if invalid
   */
  @Nullable
  static MaterialVariantId tryParse(String defaultDomain, String string) {
    int index = string.indexOf('#');
    String variant = "";
    if (index >= 0) {
      variant = string.substring(index + 1);
      if (!Identifier.isValidPath(variant)) {
        return null;
      }
      string = string.substring(0, index);
    }
    String[] parts = ResourceLocationUtils.decompose(defaultDomain, string);
    Identifier location = Identifier.tryBuild(parts[0], parts[1]);
    if (location == null) {
      return null;
    }
    return create(MaterialId.create(location), variant);
  }

  /**
   * Attempts to parse the variant ID from the given string.
   * @param string  String to parse
   * @return Variant ID, or null if invalid
   */
  @Nullable
  static MaterialVariantId tryParse(String string) {
    return tryParse("minecraft", string);
  }

  /** Checks if the given character is valid */
  private static boolean isAllowed(char ch) {
    return ch == '#' || Identifier.isAllowedInResourceLocation(ch);
  }

  /**
   * Attempts to parse the variant ID from the given string reader.
   * @param reader  Reader to parse. Will set the position to after the material variant, or leave it unchanged if invalid.
   * @return Variant ID, or null if invalid
   */
  @Nullable
  static MaterialVariantId read(String defaultDomain, StringReader reader) {
    int start = reader.getCursor();
    while (reader.canRead() && isAllowed(reader.peek())) {
      reader.skip();
    }
    String substring = reader.getString().substring(start, reader.getCursor());
    MaterialVariantId variant = MaterialVariantId.tryParse(defaultDomain, substring);
    if (variant == null) {
      reader.setCursor(start);
      return null;
    }
    return variant;
  }

  /** Parses this from a string, throwing using the error factory if invalid. */
  private static MaterialVariantId parse(String text, ErrorFactory error) {
    MaterialVariantId id = tryParse(text);
    if (id == null) {
      throw error.create("Expected a material variant ID, was '" + text + "'");
    }
    return id;
  }

  /**
   * Parses a material variant ID, throwing if invalid
   * @param text  Text to parse
   * @return  Variant ID
   */
  static MaterialVariantId parse(String text) {
    return parse(text, ErrorFactory.JSON_SYNTAX_ERROR);
  }
}
