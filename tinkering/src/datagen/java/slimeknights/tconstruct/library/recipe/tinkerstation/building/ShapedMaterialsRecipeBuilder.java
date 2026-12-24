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
import slimeknights.mantle.recipe.crafting.ShapedExtensionBuilder;
import slimeknights.tconstruct.library.materials.MaterialVariantId;

import java.util.ArrayList;
import java.util.List;

/**
 * Builder for {@link ShapedMaterialsRecipe}.
 * @see ShapelessMaterialsRecipeBuilder
 */
public class ShapedMaterialsRecipeBuilder extends ShapedExtensionBuilder<ShapedMaterialsRecipeBuilder> {
  @Accessors(fluent = true)
  @Setter
  private String parts = "";
  private final List<MaterialVariantId> extraMaterials = new ArrayList<>();
  protected ShapedMaterialsRecipeBuilder(ItemStack result) {
    super(result);
  }

  /** Creates a builder for the given stack */
  public static ShapedMaterialsRecipeBuilder shaped(ItemStack result) {
    return new ShapedMaterialsRecipeBuilder(result);
  }

  /** Creates a builder for the given item and count */
  public static ShapedMaterialsRecipeBuilder shaped(ItemLike result, int count) {
    return shaped(new ItemStack(result, count));
  }

  /** Creates a builder for the given item */
  public static ShapedMaterialsRecipeBuilder shaped(ItemLike result) {
    return shaped(result, 1);
  }

  /** Adds a fixed material included after the part materials */
  public ShapedMaterialsRecipeBuilder extraMaterial(MaterialVariantId material) {
    extraMaterials.add(material);
    return this;
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    if (parts.isEmpty()) {
      throw new IllegalArgumentException("Parts may not be empty");
    }
    for (char part : parts.toCharArray()) {
      if (!this.key.containsKey(part)) {
        throw new IllegalStateException("Parts references symbol '" + parts + "' but it's not defined in the key");
      }
    }
    output.accept(id, new ShapedMaterialsRecipe(new Recipe.CommonInfo(showNotification), new CraftingRecipe.CraftingBookInfo(getBookCategory(), group), new ShapedMaterialsRecipe.Pattern(getPattern(), List.of(), parts), ItemStackTemplate.fromNonEmptyStack(result), extraMaterials), buildAdvancement(output, id, category.getFolderName()));
  }
}
