package slimeknights.tconstruct.library.client.armor.texture;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.client.resources.palette.PalettedTextureManager;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.tools.TinkerModifiers;

import java.util.HashMap;
import java.util.Map;

/** Handles fetching textures for armor trims */
public record TrimArmorTextureSupplier(ModifierHolder modifier) implements ArmorTextureSupplier {
  public static TrimArmorTextureSupplier INSTANCE = new TrimArmorTextureSupplier(TinkerModifiers.trim);
  public static final RecordLoadable<TrimArmorTextureSupplier> LOADER = RecordLoadable.create(ModifierHolder.LOADABLE.defaultField("modifier", TinkerModifiers.trim, TrimArmorTextureSupplier::modifier), TrimArmorTextureSupplier::new);

  public TrimArmorTextureSupplier(ModifierId modifier) {
    this(ModifierHolder.create(modifier));
  }

  /* Caches */
  private static final Map<ArmorTrim,ArmorTexture> ARMOR_CACHE = new HashMap<>();
  private static final Map<ArmorTrim,ArmorTexture> LEGGING_CACHE = new HashMap<>();
  /** Listener to clear caches associated with trim textures */
  public static final ResourceManagerReloadListener CACHE_INVALIDATOR = manager -> {
    ARMOR_CACHE.clear();
    LEGGING_CACHE.clear();
  };

  @Override
  public ArmorTexture getArmorTexture(ItemStack stack, TextureType textureType, RegistryAccess access) {
    if (textureType != TextureType.WINGS) {
      ArmorTrim trim = stack.get(modifier.getHook(ModifierHooks.TRIM_COMPONENT).getTrimComponent());
      if (trim != null) {
        Map<ArmorTrim,ArmorTexture> cache = textureType == TextureType.LEGGINGS ? LEGGING_CACHE : ARMOR_CACHE;
        ArmorTexture texture = cache.get(trim);
        if (texture != null) {
          return texture;
        }
        texture = TrimArmorTexture.create(trim, textureType);
        cache.put(trim, texture);
        return texture;
      }
    }
    return ArmorTexture.EMPTY;
  }

  @Override
  public RecordLoadable<TrimArmorTextureSupplier> getLoader() {
    return LOADER;
  }

  /** Implementation of an armor texture for armor trims */
  public record TrimArmorTexture(PalettedTextureManager.Handle texture, boolean decal) implements ArmorTexture {
    /** Creates the trim texture for the given trim, coloring the pattern by the palette of the material */
    private static ArmorTexture create(ArmorTrim trim, TextureType type) {
      TrimPattern pattern = trim.pattern().value();
      String folder = (type == TextureType.LEGGINGS ? LayerType.HUMANOID_LEGGINGS : LayerType.HUMANOID).trimAssetPrefix();
      return new TrimArmorTexture(Minecraft.getInstance().getPalettedTextureManager().getOrPrepare(pattern.assetId().withPrefix(folder + '/'), trim.material().value().paletteId()), pattern.decal());
    }

    @Override
    public <S> void submit(Model<? super S> model, S state, PoseStack matrices, OrderedSubmitNodeCollector collector, int light, int outline, boolean hasGlint) {
      // ignoring glint as odds are very low trim texture is the first one
      collector.submitModel(model, state, matrices, RenderTypes.armorTrim(texture.textureLocation(), decal), light, OverlayTexture.NO_OVERLAY, -1, texture, outline);
    }
  }
}
