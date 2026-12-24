package slimeknights.tconstruct.library.recipe.partbuilder.recycle;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.core.registries.BuiltInRegistries;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.common.crafting.SizedIngredient;
import slimeknights.mantle.recipe.data.AbstractRecipeBuilder;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Builder for custom part builder tool recycling recipes.
 * Note we automatically add recycling for all tools in {@link TinkerTags.Items#MULTIPART_TOOL} unless they are also in {@link TinkerTags.Items#UNRECYCLABLE}; latter notably includes {@link TinkerTags.Items#ANCIENT_TOOLS}
 * @see PartBuilderToolRecycle
 * @see PartBuilderRecycleBuilder
 */
@RequiredArgsConstructor(staticName = "tools")
@Accessors(fluent = true)
public class PartBuilderToolRecycleBuilder extends AbstractRecipeBuilder<PartBuilderToolRecycleBuilder> {
  private final SizedIngredient tools;
  @Setter
  private Ingredient pattern = Ingredient.of(TinkerFluids.venomBottle);
  private final List<IMaterialItem> parts = new ArrayList<>();

  /** Creates a builder for the given tool */
  public static PartBuilderToolRecycleBuilder tools(Ingredient tool) {
    return tools(new SizedIngredient(tool, 1));
  }

  /** Creates a builder for the given tool */
  public static PartBuilderToolRecycleBuilder tool(ItemLike tool) {
    return tools(SizedIngredient.of(tool, 1));
  }

  /** Adds a part override to the builder. Order matches up to material indices */
  public PartBuilderToolRecycleBuilder part(IMaterialItem part) {
    parts.add(part);
    return this;
  }

  /** Adds a part override to the builder */
  public PartBuilderToolRecycleBuilder part(Supplier<? extends IMaterialItem> part) {
    return part(part.get());
  }

  @Override
  public void save(RecipeOutput output) {
    save(output, BuiltInRegistries.ITEM.getKey(tools.getItems()[0].getItem()));
  }

  @Override
  public void save(RecipeOutput output, Identifier id) {
    output.accept(id, new PartBuilderToolRecycle(tools, pattern, parts), buildOptionalAdvancement(output, id, "parts"));
  }
}
