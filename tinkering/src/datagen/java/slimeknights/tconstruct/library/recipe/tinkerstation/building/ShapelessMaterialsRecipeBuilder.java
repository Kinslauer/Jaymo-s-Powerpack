package slimeknights.tconstruct.library.recipe.tinkerstation.building;

import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import lombok.Setter;
import lombok.experimental.Accessors;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import slimeknights.mantle.recipe.crafting.ShapelessExtensionBuilder;
import slimeknights.tconstruct.library.materials.MaterialVariantId;

import java.util.ArrayList;
import java.util.List;

/**
 * Builder for {@link ShapelessMaterialsRecipe}
 * @see ShapedMaterialsRecipeBuilder
 */
public class ShapelessMaterialsRecipeBuilder extends ShapelessExtensionBuilder<ShapelessMaterialsRecipeBuilder> {
  @Accessors(fluent = true)
  @Setter
  private int parts;
  private final List<MaterialVariantId> extraMaterials = new ArrayList<>();
  protected ShapelessMaterialsRecipeBuilder(ItemStack result) {
    super(result);
  }

  /** Creates a builder for the given stack */
  public static ShapelessMaterialsRecipeBuilder shapeless(ItemStack result) {
    return new ShapelessMaterialsRecipeBuilder(result);
  }

  /** Creates a builder for the given item and count */
  public static ShapelessMaterialsRecipeBuilder shapeless(ItemLike result, int count) {
    return shapeless(new ItemStack(result, count));
  }

  /** Creates a builder for the given item */
  public static ShapelessMaterialsRecipeBuilder shapeless(ItemLike result) {
    return shapeless(result, 1);
  }

  /** Adds a fixed material included after the part materials */
  public ShapelessMaterialsRecipeBuilder extraMaterial(MaterialVariantId material) {
    extraMaterials.add(material);
    return this;
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    if (parts <= 0) {
      throw new IllegalArgumentException("Parts must be greater than 0");
    }
    output.accept(id, new ShapelessMaterialsRecipe(new Recipe.CommonInfo(showNotification), new CraftingRecipe.CraftingBookInfo(getBookCategory(), group), ItemStackTemplate.fromNonEmptyStack(result), ingredients, parts, extraMaterials), buildAdvancement(output, id, category.getFolderName()));
  }
}
