package slimeknights.tconstruct.library.recipe.tinkerstation.building;

import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.advancements.AdvancementHolder;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.recipe.data.AbstractRecipeBuilder;
import slimeknights.mantle.registration.object.IdAwareObject;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.part.IToolPart;
import slimeknights.tconstruct.tools.recipe.TippedToolTransformRecipe;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Builder for a recipe that builds a tool
 */
@RequiredArgsConstructor(staticName = "toolBuildingRecipe")
@Accessors(fluent = true)
public class ToolBuildingRecipeBuilder extends AbstractRecipeBuilder<ToolBuildingRecipeBuilder> {
  private final IModifiable result;
  @Setter
  private int resultCount = 1;
  @Nullable
  private Identifier layoutSlot = null;
  private final List<Ingredient> extraRequirements = new ArrayList<>();
  private List<IToolPart> partsOverride = null;
  private final List<MaterialVariantId> extraMaterials = new ArrayList<>();
  /** Modifier ID for the tipped arrow transformation recipe. Not typically needed by addons, just didn't feel like making another builder. */
  @Nullable @Setter
  private ModifierId tippedModifier = null;

  /** Adds an extra ingredient requirement */
  public ToolBuildingRecipeBuilder addExtraRequirement(Ingredient ingredient) {
    extraRequirements.add(ingredient);
    return this;
  }

  /** Overrides the parts list to empty */
  public ToolBuildingRecipeBuilder noParts() {
    this.partsOverride = new ArrayList<>();
    return this;
  }

  /** Overrides the parts list from the tool definition, using the passed list instead */
  public ToolBuildingRecipeBuilder partOverride(IToolPart part) {
    if (partsOverride == null) {
      partsOverride = new ArrayList<>();
    }
    partsOverride.add(part);
    return this;
  }

  /** Adds a material to set after the end of the parts list */
  public ToolBuildingRecipeBuilder addExtraMaterial(MaterialVariantId material) {
    extraMaterials.add(material);
    return this;
  }

  /** Adds a material to set after the end of the parts list */
  public ToolBuildingRecipeBuilder addExtraMaterial(MaterialVariantId... materials) {
    Collections.addAll(extraMaterials, materials);
    return this;
  }

  /** Sets the layout slot. Used for some tools to share the same layout. If unset, uses the tool's registry ID. */
  public ToolBuildingRecipeBuilder layoutSlot(Identifier layoutSlot) {
    this.layoutSlot = layoutSlot;
    return this;
  }

  /** Sets the layout slot. Used for some tools to share the same layout. If unset, uses the tool's registry ID. */
  public ToolBuildingRecipeBuilder layoutSlot(IdAwareObject layoutSlot) {
    return layoutSlot(layoutSlot.id());
  }

  @Override
  public void save(RecipeOutput output) {
    this.save(output, Loadables.ITEM.getKey(this.result.asItem()));
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    AdvancementHolder advancement = this.buildOptionalAdvancement(output, id, "parts");
    if (tippedModifier != null) {
      if (extraMaterials.isEmpty()) {
        throw new IllegalArgumentException("Must have at least 1 material for modifier transform");
      }
      if (extraRequirements.size() != 1) {
        throw new IllegalArgumentException("Must have exactly one ingredient for modifier transform");
      }
      output.accept(id, new TippedToolTransformRecipe(group, result, layoutSlot, extraRequirements.get(0), extraMaterials, tippedModifier), advancement);
    } else {
      output.accept(id, new ToolBuildingRecipe(group, result, resultCount, layoutSlot, extraRequirements, partsOverride, extraMaterials), advancement);
    }
  }
}
