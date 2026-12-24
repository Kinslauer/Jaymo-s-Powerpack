package slimeknights.tconstruct.plugin.jei.material;

import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.client.materials.MaterialTooltipCache;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.definition.IMaterial;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipe;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.plugin.jei.TConstructJEIConstants;
import slimeknights.tconstruct.tools.TinkerToolParts;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.stream.Stream;

/** Logic for working with materials as ingredients */
public class MaterialIngredientHelper implements IIngredientHelper<MaterialVariant> {
  private static final Comparator<MaterialRecipe> COMPARATOR = Comparator.comparing(MaterialRecipe::getValue).thenComparing(MaterialRecipe::getNeeded);

  @Override
  public IIngredientType<MaterialVariant> getIngredientType() {
    return TConstructJEIConstants.MATERIAL_TYPE;
  }

  @Override
  public String getDisplayName(MaterialVariant material) {
    return MaterialTooltipCache.getDisplayName(material.id()).getString();
  }

  @Override
  public MaterialVariant copyIngredient(MaterialVariant material) {
    return material;
  }

  @Override
  public Iterable<Integer> getColors(MaterialVariant material) {
    return List.of(0xFF000000 | MaterialTooltipCache.getColor(material.id()).getValue());
  }

  @Override
  public ItemStack getCheatItemStack(MaterialVariant material) {
    MaterialRecipe recipe = MaterialRecipeCache.getRecipes(material.id()).stream().min(COMPARATOR).orElse(null);
    if (recipe != null) {
      ItemStack[] items = recipe.getIngredient().getItems();
      if (items.length > 0) {
        return items[0].copy();
      }
    }
    // nothing? try repair kit
    IMaterialItem repairKit = TinkerToolParts.repairKit.get();
    if (repairKit.canUseMaterial(material.holder())) {
      return repairKit.withMaterialForDisplay(material);
    }
    // no repair kit? give up
    return ItemStack.EMPTY;
  }


  /* IDs */

  @SuppressWarnings("removal")
  @Override
  public String getUniqueId(MaterialVariant material, UidContext context) {
    if (context == UidContext.Recipe) {
      return material.material().toString();
    }
    return material.id().toString();
  }

  @Override
  public Object getUid(MaterialVariant material, UidContext context) {
    if (context == UidContext.Recipe) {
      return material.material();
    }
    return material.id();
  }

  @SuppressWarnings("removal")
  @Override
  public String getWildcardId(MaterialVariant material) {
    return material.material().toString();
  }

  @Override
  public Identifier getResourceLocation(MaterialVariant material) {
    return material.material().id();
  }

  @Override
  public String getErrorInfo(@Nullable MaterialVariant material) {
    return material == null ? "null" : material.id().toString();
  }


  /* Tags */

  @Override
  public Stream<Identifier> getTagStream(MaterialVariant material) {
    return MaterialRegistry.getInstance().getTags(material.material()).map(TagKey::location);
  }

  @Override
  public boolean isHiddenFromRecipeViewersByTags(MaterialVariant material) {
    return MaterialRegistry.getInstance().isInTag(material.material(), TinkerTags.Materials.HIDDEN_FROM_RECIPE_VIEWERS);
  }

  @Override
  public Optional<TagKey<?>> getTagKeyEquivalent(Collection<MaterialVariant> entries) {
    List<IMaterial> values = entries.stream().map(MaterialVariant::get).toList();
    return MaterialRegistry.getInstance().getAllTags()
      .filter(entry -> entry.getValue().equals(values))
      .<TagKey<?>>map(Entry::getKey).findFirst();
  }
}
