package slimeknights.tconstruct.library.client.modifiers.model;

import com.mojang.math.Transformation;
import slimeknights.mantle.client.model.util.ItemLayerBuilder;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.loadable.record.SingletonLoader;
import slimeknights.mantle.data.registry.GenericLoaderRegistry;
import slimeknights.mantle.data.registry.GenericLoaderRegistry.IHaveLoader;
import slimeknights.tconstruct.library.client.modifiers.ModifierModelLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;

/** Represents a model defined for the given tool */
public interface ModifierModel extends IHaveLoader {
  ModifierModel EMPTY = SingletonLoader.singleton(loader -> new ModifierModel() {
    @Override
    public void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material, TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, ItemLayerBuilder quads) {}

    @Nullable
    @Override
    public Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
      return null;
    }

    @Override
    public RecordLoadable<? extends ModifierModel> getLoader() {
      return loader;
    }

    @Override
    public void validate(Function<Material, TextureAtlasSprite> spriteGetter) {}
  });

  /**
   * Loader for registering modifier models.
   * @see ModifierModelLoadable
   */
  GenericLoaderRegistry<ModifierModel> LOADER = new GenericLoaderRegistry<>("Modifier Model", EMPTY, false);
  /** Loadable for reading materials, a common feature of modifier models */
  StringLoadable<Material> MATERIAL_LOADABLE = Loadables.RESOURCE_LOCATION.map(ModifierModel::blockAtlas, Material::sprite);

  @Override
  RecordLoadable<? extends ModifierModel> getLoader();


  /**
   * Gets the key to use for caching results from this modifier. Should uniquely represent this tool state for the given modifier
   * For most models, this can be just the modifier itself
   * @param tool      Tool
   * @param modifier  Modifier instance
   * @return  Cache key for the given data, or null to not cache anything
   */
  @Nullable
  default Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
    return modifier == ModifierEntry.EMPTY ? null : modifier.id();
  }

  /**
   * Adds the sprites of this model to a tool.
   * @param tool          Tool instance for modifier sensitive models
   * @param modifier      Modifier being rendered
   * @param spriteGetter  Function to fetch sprites
   * @param transforms    Transforms
   * @param isLarge       If true, use the large sprites and quads
   * @param quads         Builder taking the sprites. Add them in top down order, that is whatever should be most visible is added first.
   */
  void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material,TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, ItemLayerBuilder quads);

  /** Validates that all textures in this model exist. */
  void validate(Function<Material, TextureAtlasSprite> spriteGetter);

  /** Makes the material for a texture path. Which atlas it comes from is decided when the sprite is fetched. */
  static Material blockAtlas(Identifier path) {
    return new Material(path);
  }
}
