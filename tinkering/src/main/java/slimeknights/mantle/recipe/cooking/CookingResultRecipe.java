package slimeknights.mantle.recipe.cooking;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.AbstractCookingRecipe.CookingBookInfo;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Recipe;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.BooleanLoadable;
import slimeknights.mantle.data.loadable.primitive.EnumLoadable;
import slimeknights.mantle.data.loadable.primitive.FloatLoadable;
import slimeknights.mantle.recipe.helper.ItemOutput;

/** Simplifies the serializers for result recipes */
public interface CookingResultRecipe {
  /** Stand in result handed to vanilla's constructor; the real result comes from {@link #getResult()} once tags are loaded */
  ItemStackTemplate PLACEHOLDER = new ItemStackTemplate(Items.BARRIER);

  LoadableField<Boolean, AbstractCookingRecipe> NOTIFICATION_FIELD = BooleanLoadable.DEFAULT.defaultField("show_notification", true, false, AbstractCookingRecipe::showNotification);
  LoadableField<CookingBookCategory, AbstractCookingRecipe> CATEGORY_FIELD = new EnumLoadable<>(CookingBookCategory.class).defaultField("category", CookingBookCategory.MISC, true, AbstractCookingRecipe::category);
  LoadableField<Float, AbstractCookingRecipe> EXPERIENCE_FIELD = FloatLoadable.FROM_ZERO.defaultField("experience",0f, AbstractCookingRecipe::experience);
  LoadableField<ItemOutput,CookingResultRecipe> RESULT_FIELD = ItemOutput.REQUIRED_STACK_LOADABLE.requiredField("result", CookingResultRecipe::getResult);

  /** Gets the recipe result */
  ItemOutput getResult();

  /** Result as vanilla's template, for the recipe book and other displays */
  default ItemStackTemplate resultTemplate() {
    ItemStack stack = getResult().get();
    return stack.isEmpty() ? PLACEHOLDER : ItemStackTemplate.fromStack(stack);
  }

  /** Builds vanilla's common info from the notification field */
  static Recipe.CommonInfo commonInfo(boolean showNotification) {
    return new Recipe.CommonInfo(showNotification);
  }

  /** Builds vanilla's book info from the group and category fields */
  static CookingBookInfo bookInfo(String group, CookingBookCategory category) {
    return new CookingBookInfo(category, group);
  }
}
