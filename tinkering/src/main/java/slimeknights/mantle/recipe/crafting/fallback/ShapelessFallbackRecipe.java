package slimeknights.mantle.recipe.crafting.fallback;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import slimeknights.mantle.network.codec.MantleStreamCodecs;
import slimeknights.mantle.recipe.MantleRecipes;

import java.util.List;

/** Standard shapeless crafting recipe that fails if any of the fallback recipes matches. Used to allow adding specific recipes that are ignored by the general recipe. */
public class ShapelessFallbackRecipe extends ShapelessRecipe implements FallbackCraftingRecipe {
  /** Codec for JSON */
  public static final MapCodec<ShapelessFallbackRecipe> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
    Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.commonInfo),
    CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> r.bookInfo),
    ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> r.result),
    Ingredient.CODEC.listOf(1, 9).fieldOf("ingredients").forGetter(r -> r.ingredients),
    Identifier.CODEC.listOf(1, Integer.MAX_VALUE).fieldOf("alternatives").forGetter(r -> r.alternatives)
  ).apply(builder, ShapelessFallbackRecipe::new));
  /** Codec for network */
  public static final StreamCodec<RegistryFriendlyByteBuf,ShapelessFallbackRecipe> STREAM_CODEC = StreamCodec.composite(
    Recipe.CommonInfo.STREAM_CODEC, r -> r.commonInfo,
    CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> r.bookInfo,
    ItemStackTemplate.STREAM_CODEC, r -> r.result,
    Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), r -> r.ingredients,
    MantleStreamCodecs.RESOURCE_LOCATION_LIST, r -> r.alternatives,
    ShapelessFallbackRecipe::new);

  /** Recipes to skip if they match */
  private final List<Identifier> alternatives;
  private List<CraftingRecipe> alternativeCache;

  public ShapelessFallbackRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo, ItemStackTemplate result, List<Ingredient> ingredients, List<Identifier> alternatives) {
    super(commonInfo, bookInfo, result, ingredients);
    this.alternatives = alternatives;
  }

  @Override
  public List<CraftingRecipe> getAlternatives(Level level) {
    if (alternativeCache == null) {
      alternativeCache = FallbackCraftingRecipe.computeAlternatives(level, alternatives);
    }
    return alternativeCache;
  }

  @Override
  public boolean matches(CraftingInput inv, Level world) {
    return super.matches(inv, world) && matchesAlternatives(inv, world);
  }

  @SuppressWarnings("unchecked")
  @Override
  public RecipeSerializer<ShapelessRecipe> getSerializer() {
    return (RecipeSerializer<ShapelessRecipe>) (RecipeSerializer<?>) MantleRecipes.CRAFTING_SHAPELESS_FALLBACK.get();
  }
}
