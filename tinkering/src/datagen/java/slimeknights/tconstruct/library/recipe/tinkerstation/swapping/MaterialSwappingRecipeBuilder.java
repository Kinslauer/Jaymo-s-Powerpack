package slimeknights.tconstruct.library.recipe.tinkerstation.swapping;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.common.crafting.SizedIngredient;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.recipe.data.AbstractRecipeBuilder;
import slimeknights.tconstruct.library.json.predicate.material.MaterialPredicate;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.tools.part.IToolPart;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Builder for {@link FixedMaterialSwappingRecipe}, {@link PartSwappingOverrideRecipe}, and {@link MaterialValueSwappingRecipe} */
@Accessors(fluent = true)
@RequiredArgsConstructor(staticName = "tools")
public class MaterialSwappingRecipeBuilder extends AbstractRecipeBuilder<MaterialSwappingRecipeBuilder> {
  /** Tools that support this recipe */
  private final Ingredient tools;
  @Setter
  private int maxStackSize = 16;
  /** List of indices swapped by this recipe */
  private final BitSet indices = new BitSet();
  /** Additional requirements beyond the "part" */
  private final List<SizedIngredient> extraRequirements = new ArrayList<>();

  /** Part to swap, used by part override */
  @Setter
  private IToolPart part = null;

  /** Ingredient for the input part, used by fixed */
  private SizedIngredient ingredient = null;
  /** Material to swap to, used by fixed */
  private MaterialVariant material = MaterialHolder.UNKNOWN;
  /** Repair value on swapping, used by fixed and material value */
  @Setter
  private int repairValue = 0;

  /** Material predicate, used by material value */
  private IJsonPredicate<MaterialVariant> materials = MaterialPredicate.ANY;

  /** Creates a builder for the given tool */
  public static MaterialSwappingRecipeBuilder tool(ItemLike tool) {
    return tools(Ingredient.of(tool));
  }

  /** Creates a builder for the given tool */
  public static MaterialSwappingRecipeBuilder tools(TagKey<Item> tag) {
    return tools(Ingredients.of(tag));
  }

  /** Adds the given index to the recipe */
  public MaterialSwappingRecipeBuilder index(int index) {
    indices.set(index);
    return this;
  }

  /** Sets the material for this builder */
  public MaterialSwappingRecipeBuilder material(MaterialVariantId material, SizedIngredient ingredient) {
    this.material = MaterialVariant.create(material);
    this.ingredient = ingredient;
    return this;
  }

  /** Sets the material for this builder */
  public MaterialSwappingRecipeBuilder material(MaterialVariantId material, ItemLike item) {
    return material(material, SizedIngredient.of(item, 1));
  }

  /** Sets the materials for this builder */
  public MaterialSwappingRecipeBuilder materials(IJsonPredicate<MaterialVariant> materials, int cost) {
    this.materials = materials;
    this.repairValue = cost;
    return this;
  }

  /** Adds an extra ingredient requirement */
  public MaterialSwappingRecipeBuilder addExtraRequirement(SizedIngredient ingredient) {
    extraRequirements.add(ingredient);
    return this;
  }

  /** Adds an extra ingredient requirement */
  public MaterialSwappingRecipeBuilder addExtraRequirement(Ingredient ingredient) {
    return addExtraRequirement(new SizedIngredient(ingredient, 1));
  }

  /** Adds an extra ingredient requirement */
  public MaterialSwappingRecipeBuilder addExtraRequirement(ItemLike... items) {
    return addExtraRequirement(Ingredient.of(items));
  }

  @Override
  public void save(RecipeOutput output) {
    save(output, Loadables.ITEM.getKey(Ingredients.getItems(tools)[0].getItem()));
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    int[] indices = this.indices.stream().toArray();
    if (indices.length == 0) {
      throw new IllegalStateException("Must set index");
    }
    if (part != null) {
      if (ingredient != null) {
        throw new IllegalStateException("Cannot set both part and ingredient");
      }
      output.accept(id, new PartSwappingOverrideRecipe(tools, maxStackSize, part, indices, extraRequirements), null);
    } else if (material != MaterialHolder.UNKNOWN) {
      output.accept(id, new FixedMaterialSwappingRecipe(tools, maxStackSize, ingredient, material, indices, repairValue, extraRequirements), null);
    } else if (repairValue > 0) {
      output.accept(id, new MaterialValueSwappingRecipe(tools, maxStackSize, materials, repairValue, indices, extraRequirements), null);
    }
  }
}
