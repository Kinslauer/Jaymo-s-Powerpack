package slimeknights.tconstruct.library.client.modifiers.model;

import com.mojang.math.Transformation;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.network.chat.TextColor;
import slimeknights.mantle.client.model.util.MantleItemLayerModel;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.util.ItemLayerPixels;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.TinkerModifiers;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Modifier model that copies dye from a key.
 *
 * @param small Textures to show
 */
public record DyedModifierModel(@Nullable Material small, @Nullable Material large) implements SimpleModifierModel {
  public static final RecordLoadable<DyedModifierModel> LOADER = SimpleModifierModel.loader(DyedModifierModel::new);

  @Override
  public RecordLoadable<? extends DyedModifierModel> getLoader() {
    return LOADER;
  }

  @Nullable
  @Override
  public Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
    return TinkerModifiers.dyed.getHook(ModifierHooks.DYE_COMPONENT).getDyeCacheKey(tool);
  }

  @Override
  public void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material, TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, int startTintIndex, Consumer<Collection<BakedQuad>> quadConsumer, @Nullable ItemLayerPixels pixels) {
    Material texture = isLarge ? large : small;
    if (texture != null) {
      TextColor color = modifier.getHook(ModifierHooks.DYE_COMPONENT).getDye(tool);
      if (color != null) {
        quadConsumer.accept(MantleItemLayerModel.getQuadsForSprite(0xFF000000 | color.getValue(), -1, spriteGetter.apply(texture), transforms, 0, pixels));
      }
    }
  }
}
