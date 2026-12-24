package slimeknights.tconstruct.library.client.modifiers.model.specialized;

import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import slimeknights.mantle.client.model.util.MantleItemLayerModel;
import slimeknights.mantle.data.listener.ResourceValidator;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.util.ItemLayerPixels;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo;
import slimeknights.tconstruct.library.client.modifiers.model.ModifierModel;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.client.ShieldBannerModifierSpriteSource;
import slimeknights.tconstruct.tools.modules.cosmetic.BannerModule;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** Modifier model that renders all banner patterns on a tool */
public record BannerModifierModel(@Nullable Identifier smallPrefix, @Nullable Identifier largePrefix) implements ModifierModel {
  public static final ResourceValidator BANNER_TEXTURES = new ResourceValidator(ShieldBannerModifierSpriteSource.BANNER_TEXTURES);
  public static final RecordLoadable<BannerModifierModel> LOADER = RecordLoadable.create(
    Loadables.RESOURCE_LOCATION.nullableField("prefix", BannerModifierModel::smallPrefix),
    Loadables.RESOURCE_LOCATION.nullableField("prefix_large", BannerModifierModel::largePrefix),
    BannerModifierModel::new);

  @Override
  public RecordLoadable<? extends ModifierModel> getLoader() {
    return LOADER;
  }

  @Override
  public void validate(Function<Material, TextureAtlasSprite> spriteGetter) {
    // since these are dynamically loaded, condition based on the config option
    if (Config.CLIENT.logMissingModifierTextures.get()) {
      for (Identifier name : BANNER_TEXTURES.getResources(Minecraft.getInstance().getResourceManager())) {
        String suffix = MaterialRenderInfo.getSuffix(name);
        if (smallPrefix != null) {
          spriteGetter.apply(ModifierModel.blockAtlas(smallPrefix.withSuffix(suffix)));
        }
        if (largePrefix != null) {
          spriteGetter.apply(ModifierModel.blockAtlas(largePrefix.withSuffix(suffix)));
        }
      }
    }
  }

  @Nullable
  @Override
  public Object getCacheKey(ToolStackView tool, ModifierEntry modifier) {
    return tool.get(DataComponents.BANNER_PATTERNS);
  }

  @Override
  public void addQuads(ToolStackView tool, ModifierEntry modifier, Function<Material, TextureAtlasSprite> spriteGetter, Transformation transforms, boolean isLarge, int startTintIndex, Consumer<Collection<BakedQuad>> quadConsumer, @Nullable ItemLayerPixels pixels) {
    Identifier prefix = isLarge ? largePrefix : smallPrefix;
    if (prefix != null) {
      List<BannerPatternLayers.Layer> patterns = BannerModule.getPatterns(tool).layers();
      if (!patterns.isEmpty()) {
        List<BakedQuad> quads = new ArrayList<>(patterns.size());
        for (BannerPatternLayers.Layer layer : patterns) {
          TextureAtlasSprite sprite = spriteGetter.apply(ModifierModel.blockAtlas(prefix.withSuffix(MaterialRenderInfo.getSuffix(layer.pattern().value().assetId()))));
          // skip if sprite is missing - deals with modded patterns that we haven't made textures for
          if (!MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
            quads.add(MantleItemLayerModel.getQuadForGui(layer.color().getTextureDiffuseColor(), -1, sprite, transforms, 0));
          }
        }
        if (!quads.isEmpty()) {
          quadConsumer.accept(quads);
        }
      }
    }
  }
}
