package slimeknights.tconstruct.library.recipe.tinkerstation.building;

import slimeknights.tconstruct.library.materials.MaterialVariant;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Recipe;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.Getter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.common.ItemStackLoadable;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.helper.LoadableRecipeSerializer;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;

import java.util.List;
import java.util.Optional;

/**
 * Shapeless recipe with a number of {@link slimeknights.tconstruct.library.recipe.ingredient.MaterialIngredient} and
 * {@link slimeknights.tconstruct.library.recipe.ingredient.MaterialValueIngredient} to set the materials of the result.
 * @see ShapedMaterialsRecipe
 * @see ShapelessMaterialsRecipeBuilder
 */
public class ShapelessMaterialsRecipe extends ShapelessRecipe implements MaterialsCraftingTableRecipe {
  /** Codec for JSON */
  public static final MapCodec<ShapelessMaterialsRecipe> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
    Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.commonInfo),
    CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> r.bookInfo),
    ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> r.result),
    Ingredient.CODEC.listOf(1, 9).fieldOf("ingredients").forGetter(r -> r.ingredients),
    ExtraCodecs.POSITIVE_INT.fieldOf("parts").forGetter(r -> r.partCount),
    MaterialVariantId.CODEC.listOf().optionalFieldOf("extra_materials", List.of()).forGetter(r -> r.extraMaterials)
  ).apply(builder, ShapelessMaterialsRecipe::new));
  /** Codec for network */
  public static final StreamCodec<RegistryFriendlyByteBuf,ShapelessMaterialsRecipe> STREAM_CODEC = StreamCodec.composite(
    Recipe.CommonInfo.STREAM_CODEC, r -> r.commonInfo,
    CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> r.bookInfo,
    ItemStackTemplate.STREAM_CODEC, r -> r.result,
    Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), r -> r.ingredients,
    ByteBufCodecs.VAR_INT, r -> r.partCount,
    MaterialVariantId.STREAM_CODEC.apply(ByteBufCodecs.list()), r -> r.extraMaterials,
    ShapelessMaterialsRecipe::new);

  /** Result before materials are set, the copy in the shapeless recipe is private */
  private final ItemStackTemplate result;
  /** Inputs, the first {@link #partCount} of them set the materials */
  private final List<Ingredient> ingredients;
  /** Number of parts to match */
  @Getter
  private final int partCount;
  /** List of additional materials to add beyond the parts */
  @Getter
  private final List<MaterialVariantId> extraMaterials;

  public ShapelessMaterialsRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo, ItemStackTemplate result, List<Ingredient> ingredients, int partCount, List<MaterialVariantId> extraMaterials) {
    super(commonInfo, bookInfo, result, ingredients);
    this.result = result;
    this.ingredients = ingredients;
    this.partCount = partCount;
    this.extraMaterials = extraMaterials;
  }

  @Override
  public List<Ingredient> getParts() {
    return ingredients;
  }

  @Override
  public List<Optional<Ingredient>> getGrid() {
    return ingredients.stream().map(Optional::of).toList();
  }

  @Override
  public ItemStack getPlainResult() {
    return result.create();
  }

  /** Sets the material for the given stack */
  @Override
  public void setMaterial(ItemStack stack, MaterialVariant material) {
    ShapedMaterialsRecipe.setMaterial(stack, material, extraMaterials);
  }

  @Override
  public ItemStack assemble(CraftingInput inventory) {
    return ShapedMaterialsRecipe.assemble(super.assemble(inventory), inventory, ingredients, partCount, false, extraMaterials);
  }

  @Override
  @SuppressWarnings("unchecked")
  public RecipeSerializer<ShapelessRecipe> getSerializer() {
    // the shapeless recipe fixes the return type to its own serializer, the registry only ever reads it as a serializer of this recipe
    return (RecipeSerializer<ShapelessRecipe>)(RecipeSerializer<?>)TinkerRecipes.shapelessMaterials.get();
  }
}
