package slimeknights.tconstruct.library.client.modifiers.model.specialized;

import com.mojang.math.Transformation;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.client.modifiers.model.SimpleModifierModel;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;

/** Modifier model that renders the textured tinted based on the active potion color. */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public class PotionModifierModel implements SimpleModifierModel {
  public static final RecordLoadable<PotionModifierModel> LOADER = SimpleModifierModel.loader(PotionModifierModel::new);

  /** Textures to show */
  @Nullable
  private final Material small;
  @Nullable
  private final Material large;

  @Override
  public RecordLoadable<? extends PotionModifierModel> getLoader() {
    return LOADER;
  }

  @Nullable
  @Override
  public Object getCacheKey(ToolStackView tool, ModifierEntry entry) {
    PotionContents contents = tool.get(DataComponents.POTION_CONTENTS);
    return contents != null ? new CacheKey(entry.id(), contents.getColor()) : null;
  }

  @Override
  public void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material,TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, ItemLayerBuilder quads) {
    Material texture = isLarge ? large : small;
    if (texture != null) {
      PotionContents contents = tool.get(DataComponents.POTION_CONTENTS);
      if (contents != null) {
        quads.addSprite(spriteGetter.apply(texture), 0xFF000000 | contents.getColor(), 0, transforms);
      }
    }
  }

  /** Data class to cache a colored texture */
  private record CacheKey(ModifierId modifier, int potionColor) {}
}
