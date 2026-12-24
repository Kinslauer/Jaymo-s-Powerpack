package slimeknights.tconstruct.library.client.modifiers.model.nested;

import com.mojang.math.Transformation;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import slimeknights.mantle.data.loadable.ErrorFactory;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.client.modifiers.ModifierModelLoadable;
import slimeknights.tconstruct.library.client.modifiers.model.ModifierModel;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** Modifier model that composes multiple modifier models together. */
public record CompoundModifierModel(List<ModifierModel> models) implements ModifierModel {
  public static final RecordLoadable<CompoundModifierModel> LOADER = RecordLoadable.create(ModifierModelLoadable.LIST.requiredField("models", CompoundModifierModel::models), CompoundModifierModel::new)
    .validate((model, error) -> {
      // if parsing from JSON, discard any empty models from the list
      if (error == ErrorFactory.JSON_SYNTAX_ERROR) {
        return new CompoundModifierModel(filter(model.models));
      }
      return model;
    });

  /** Filters the modifier list */
  private static List<ModifierModel> filter(List<ModifierModel> models) {
    return models.stream().filter(model -> model != ModifierModel.EMPTY).toList();
  }

  /** Creates a model for the given list of models */
  public static ModifierModel create(List<ModifierModel> models) {
    models = filter(models);
    if (models.isEmpty()) {
      return ModifierModel.EMPTY;
    }
    if (models.size() == 1) {
      return models.get(0);
    }
    return new CompoundModifierModel(models);
  }

  @Override
  public RecordLoadable<CompoundModifierModel> getLoader() {
    return LOADER;
  }

  @Override
  public void validate(Function<Material, TextureAtlasSprite> spriteGetter) {
    for (ModifierModel model : this.models) {
      model.validate(spriteGetter);
    }
  }

  @Nullable
  @Override
  public Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
    Object[] cacheKey = new Object[this.models.size()];
    boolean nonNull = false;
    for (int i = 0; i < this.models.size(); i++) {
      Object key = this.models.get(i).getCacheKey(tool, modifier);
      if (key != null) {
        nonNull = true;
        cacheKey[i] = key;
      }
    }
    // a list, as arrays are only equal to themselves
    return nonNull ? Arrays.asList(cacheKey) : null;
  }

  @Override
  public void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material, TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, ItemLayerBuilder quads) {
    for (ModifierModel model : this.models) {
      model.addQuads(tool, modifier, spriteGetter, transforms, isLarge, quads);
    }
  }
}
