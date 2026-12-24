package slimeknights.mantle.plugin.jei;

import mezz.jei.api.ingredients.IIngredientType;
import slimeknights.mantle.recipe.ingredient.EntityIngredient.EntityInput;

/** Any JEI types or simple helpers registered by Mantle. */
public class MantleJEIConstants {
  /** Ingredient for an entity */
  public static final IIngredientType<EntityInput> ENTITY_TYPE = () -> EntityInput.class;
}
