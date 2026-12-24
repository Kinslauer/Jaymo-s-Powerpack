package slimeknights.tconstruct.tools.recipe.severing;

import slimeknights.mantle.recipe.input.NoItemInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.entity.EntityTypes;
import com.google.common.collect.Maps;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.recipe.ingredient.EntityIngredient;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.modifiers.severing.SeveringRecipe;

import java.util.Map;

/** Recipe causing severing on unshorn sheep to drop the correct colored wool */
public class SheepShearingRecipe extends SeveringRecipe {
  public static final Map<DyeColor,ItemLike> WOOL_BY_COLOR = Util.make(Maps.newEnumMap(DyeColor.class), map -> {
    for (DyeColor color : DyeColor.values()) {
      map.put(color, Blocks.WOOL.pick(color));
    }
  });
  public static final RecordLoadable<SheepShearingRecipe> LOADER = RecordLoadable.create(BASE_CHANCE_FIELD, LOOTING_BONUS_FIELD, SheepShearingRecipe::new);

  public SheepShearingRecipe(float baseChance, float lootingBonus) {
    super(EntityIngredient.of(EntityTypes.SHEEP), ItemOutput.fromItem(Blocks.WOOL.pick(DyeColor.WHITE), 2), baseChance, lootingBonus);
  }

  @Override
  public RecipeSerializer<? extends Recipe<NoItemInput>> getSerializer() {
    return TinkerRecipes.sheepShearing.get();
  }

  @Override
  public ItemStack getOutput(Entity entity) {
    if (entity instanceof Sheep sheep) {
      if (!sheep.isSheared() && !sheep.isBaby()) {
        return new ItemStack(WOOL_BY_COLOR.get(sheep.getColor()), 2);
      }
    }
    return ItemStack.EMPTY;
  }
}
