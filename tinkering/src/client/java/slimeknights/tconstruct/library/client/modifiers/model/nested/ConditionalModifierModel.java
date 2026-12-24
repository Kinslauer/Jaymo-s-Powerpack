package slimeknights.tconstruct.library.client.modifiers.model.nested;

import com.mojang.math.Transformation;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.client.modifiers.ModifierModelLoadable;
import slimeknights.tconstruct.library.client.modifiers.model.ModifierModel;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;

/** Modifier model that only shows if the given condition passes */
public record ConditionalModifierModel(ModifierCondition<ToolStackView> condition, ModifierModel nested) implements ModifierModel, ConditionalModule<ToolStackView> {
  public static final RecordLoadable<ConditionalModifierModel> LOADER = RecordLoadable.create(
    ModifierCondition.TOOL_FIELD,
    ModifierModelLoadable.COMPACT.requiredField("model", ConditionalModifierModel::nested),
    ConditionalModifierModel::new);

  @Override
  public RecordLoadable<ConditionalModifierModel> getLoader() {
    return LOADER;
  }

  @Override
  public void validate(Function<Material, TextureAtlasSprite> spriteGetter) {
    nested.validate(spriteGetter);
  }

  @Nullable
  @Override
  public Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
    if (condition.matches(tool, modifier)) {
      return nested.getCacheKey(tool, modifier);
    }
    return null;
  }

  @Override
  public void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material, TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, ItemLayerBuilder quads) {
    if (condition.matches(tool, modifier)) {
      nested.addQuads(tool, modifier, spriteGetter, transforms, isLarge, quads);
    }
  }
}
