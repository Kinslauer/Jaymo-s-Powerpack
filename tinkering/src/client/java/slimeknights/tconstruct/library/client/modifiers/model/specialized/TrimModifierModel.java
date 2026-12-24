package slimeknights.tconstruct.library.client.modifiers.model.specialized;

import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.level.Level;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.common.ColorLoadable;
import slimeknights.mantle.data.loadable.mapping.SimpleRecordLoadable;
import slimeknights.mantle.data.loadable.primitive.EnumLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.modifiers.model.ModifierModel;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Model for rendering the trim modifier on items. */
public interface TrimModifierModel extends ModifierModel {
  /** Cached texture for a material */
  record TrimTexture(@Nullable TextureAtlasSprite sprite, int color) {
    public static final TrimTexture EMPTY = new TrimTexture(null, -1);
  }

  @Nullable
  @Override
  default Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
    ArmorTrim trim = tool.get(modifier.getHook(ModifierHooks.TRIM_COMPONENT).getTrimComponent());
    return trim == null ? null : trim.material().value().paletteId();
  }

  /** Gets the cache for the given tool */
  @Nullable
  Map<String, TrimTexture> getCache(boolean isLarge);

  /** Gets the root texture for the given tool */
  Identifier getRoot(boolean isLarge);

  /** If true, missing textures warn. If false, missing textures log to debug. */
  boolean warnOnMissingTexture();

  @Override
  default void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material,TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, ItemLayerBuilder quads) {
    // material must be set
    ArmorTrim trim = tool.get(modifier.getHook(ModifierHooks.TRIM_COMPONENT).getTrimComponent());
    if (trim != null) {
      // cache must exist. May not in deprecated model for non-empty, or in regular for large tools
      Map<String, TrimTexture> cache = getCache(isLarge);
      if (cache != null) {
        TrimMaterial material = trim.material().value();
        // the palette is what names the material in trim textures
        Identifier palette = material.paletteId();
        String assetName = palette.getPath().substring(palette.getPath().lastIndexOf('/') + 1);
        // start with the cache, saves us having to look up the material and sprite again
        TrimTexture texture = cache.get(assetName);
        if (texture == null) {
          texture = TrimTexture.EMPTY;
          Level level = Minecraft.getInstance().level;
          if (level != null) {
            // base location is based on the armor type
            Identifier root = getRoot(isLarge);
            // specific location based on the material
            Identifier path = root.withSuffix("_" + assetName);

            // ensure the material sprite exists, if not we will tint the base sprite
            TextureAtlasSprite sprite = spriteGetter.apply(ModifierModel.blockAtlas(path));
            int color = -1;
            if (MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
              // if the sprite doesn't exist, will tint the base sprite, assuming we have a component color
              // helps for mods that don't properly provide all sprites
              sprite = spriteGetter.apply(new Material(root));
              TextColor textColor = material.description().getStyle().getColor();
              if (textColor != null) {
                color = textColor.getValue() | 0xFF000000;
              }
              TConstruct.LOG.log(warnOnMissingTexture() ? org.apache.logging.log4j.Level.WARN : org.apache.logging.log4j.Level.DEBUG,
                "Missing material specific texture {}, defaulting to tinting base texture #{}", path, ColorLoadable.NO_ALPHA.getString(color));
            }
            texture = new TrimTexture(sprite, color);
            // cache the texture under the asset name - if there is a duplicate we treat it as the same
            cache.put(assetName, texture);
          }
        }
        // no texture here mean the material is unknown, otherwise add it
        if (texture.sprite != null) {
          quads.addSprite(texture.sprite, texture.color, 0, transforms);
        }
      }
    }
  }

  /** Standard model based on the armor types. */
  enum Armor implements TrimModifierModel {
    HELMET(ArmorType.HELMET),
    CHESTPLATE(ArmorType.CHESTPLATE),
    LEGGINGS(ArmorType.LEGGINGS),
    BOOTS(ArmorType.BOOTS);

    public static final RecordLoadable<Armor> LOADER = new SimpleRecordLoadable<>(new EnumLoadable<>(Armor.class), "slot", null, false);

    private final Material material;
    private final Map<String, TrimTexture> cache;
    Armor(ArmorType type) {
      material = ModifierModel.blockAtlas(Identifier.withDefaultNamespace("trims/items/" + type.getName() + "_trim"));
      cache = new HashMap<>();
    }

    /** Fetches the instance for the given slot. */
    public static Armor fromSlot(ArmorType slot) {
      if (slot == ArmorType.BODY) {
        throw new IllegalArgumentException("Trim does not exist for the body slot");
      }
      return Armor.values()[slot.ordinal()];
    }

    @Override
    public RecordLoadable<Armor> getLoader() {
      return LOADER;
    }

    @Override
    public void validate(Function<Material, TextureAtlasSprite> spriteGetter) {
      spriteGetter.apply(material);
      // clear the cache as this is the best spot called post reload to reset it
      cache.clear();
    }

    @Nullable
    @Override
    public Map<String, TrimTexture> getCache(boolean isLarge) {
      return isLarge ? null : cache;
    }

    /** Gets the root texture */
    public Identifier getRoot() {
      return material.sprite();
    }

    @Override
    public Identifier getRoot(boolean isLarge) {
      return material.sprite();
    }

    @Override
    public boolean warnOnMissingTexture() {
      return true;
    }
  }

  /** Trim model using a unique texture */
  class Custom implements TrimModifierModel {
    public static final RecordLoadable<Custom> LOADER = RecordLoadable.create(
      Loadables.RESOURCE_LOCATION.requiredField("root", m -> m.smallRoot),
      Loadables.RESOURCE_LOCATION.nullableField("root_large", m -> m.largeCache != null ? m.largeRoot : null),
      Custom::new);

    /** Base texture for this model */
    @Nonnull
    private final Identifier smallRoot, largeRoot;
    /** Cache of textures for each material. */
    private final Map<String, TrimTexture> smallCache, largeCache;

    /** Creates a model using the given custom texture and a unique cache. */
    public Custom(Identifier smallRoot, @Nullable Identifier largeRoot) {
      this.smallRoot = smallRoot;
      this.smallCache = new HashMap<>();
      // if we have a large root, create a cache for it
      if (largeRoot != null) {
        this.largeRoot = largeRoot;
        this.largeCache  = new HashMap<>();
      } else {
        // if we lack a large root, null means unsupported
        this.largeRoot = smallRoot;
        this.largeCache = null;
      }
    }

    @Override
    public RecordLoadable<? extends Custom> getLoader() {
      return LOADER;
    }

    @Nullable
    @Override
    public Map<String, TrimTexture> getCache(boolean isLarge) {
      return isLarge ? largeCache : smallCache;
    }

    @Override
    public Identifier getRoot(boolean isLarge) {
      return isLarge ? largeRoot : smallRoot;
    }

    @Override
    public boolean warnOnMissingTexture() {
      return false;
    }

    @Override
    public void validate(Function<Material, TextureAtlasSprite> spriteGetter) {
      spriteGetter.apply(ModifierModel.blockAtlas(smallRoot));
      if (largeCache != null) {
        spriteGetter.apply(ModifierModel.blockAtlas(largeRoot));
      }
    }
  }
}
