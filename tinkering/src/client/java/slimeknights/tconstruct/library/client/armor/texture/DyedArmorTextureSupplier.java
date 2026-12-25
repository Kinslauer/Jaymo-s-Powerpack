package slimeknights.tconstruct.library.client.armor.texture;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.common.ColorLoadable;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.tools.TinkerModifiers;

import javax.annotation.Nullable;
import java.util.Objects;

import static slimeknights.tconstruct.library.client.armor.texture.FixedArmorTextureSupplier.getTexture;

/**
 * Armor texture supplier that supplies a fixed texture that is colored using the given persistent data key
 */
public class DyedArmorTextureSupplier implements ArmorTextureSupplier {
  public static final RecordLoadable<DyedArmorTextureSupplier> LOADER = RecordLoadable.create(
    Loadables.RESOURCE_LOCATION.requiredField("prefix", s -> s.prefix),
    StringLoadable.DEFAULT.defaultField("suffix", "", s -> s.suffix),
    ModifierHolder.LOADABLE.defaultField("modifier", TinkerModifiers.dyed, s -> s.modifier),
    ColorLoadable.NO_ALPHA.nullableField("default_color", s -> s.alwaysRender ? s.defaultColor : null),
    IntLoadable.range(0, 15).defaultField("luminosity", 0, false, s -> s.luminosity),
    DyedArmorTextureSupplier::new);

  private final Identifier prefix;
  private final String suffix;
  private final ModifierHolder modifier;
  private final boolean alwaysRender;
  private final int defaultColor;
  private final int luminosity;
  private final TintedArmorTexture[] textures;

  public DyedArmorTextureSupplier(Identifier prefix, String suffix, ModifierHolder modifier, @Nullable Integer defaultColor, int luminosity) {
    this.prefix = prefix;
    this.suffix = suffix;
    this.modifier = modifier;
    this.alwaysRender = defaultColor != null;
    this.defaultColor = Objects.requireNonNullElse(defaultColor, -1);
    this.luminosity = luminosity;
    this.textures = new TintedArmorTexture[] {
      getTexture(prefix, "armor" + suffix, -1, luminosity),
      getTexture(prefix, "leggings" + suffix, -1, luminosity),
      getTexture(prefix, "wings" + suffix, -1, luminosity),
    };
  }

  // TODO 1.21: cleanup constructor variants
  public DyedArmorTextureSupplier(Identifier prefix, ModifierHolder modifier, @Nullable Integer defaultColor, int luminosity) {
    this(prefix, "", modifier, defaultColor, luminosity);
  }

  public DyedArmorTextureSupplier(Identifier prefix, ModifierHolder modifier, @Nullable Integer defaultColor) {
    this(prefix, modifier, defaultColor, 0);
  }

  public DyedArmorTextureSupplier(Identifier base, String variant, ModifierHolder modifier, @Nullable Integer defaultColor) {
    this(base.withSuffix(variant), modifier, defaultColor);
  }

  @Override
  public ArmorTexture getArmorTexture(ItemStack stack, TextureType textureType, RegistryAccess access) {
    TintedArmorTexture texture = textures[textureType.ordinal()];
    if (texture != null && (alwaysRender || ModifierEntries.getLevel(stack, modifier.id()) > 0)) {
      TextColor color = modifier.getHook(ModifierHooks.DYE_COMPONENT).getDye(stack);
      return color == null ? texture : texture.tint(0xFF000000 | color.getValue());
    }
    return ArmorTexture.EMPTY;
  }

  @Override
  public RecordLoadable<DyedArmorTextureSupplier> getLoader() {
    return LOADER;
  }
}
