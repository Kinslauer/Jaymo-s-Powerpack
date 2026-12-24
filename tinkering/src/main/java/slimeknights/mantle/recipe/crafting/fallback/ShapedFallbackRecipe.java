package slimeknights.mantle.recipe.crafting.fallback;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;
import slimeknights.mantle.network.codec.MantleStreamCodecs;
import slimeknights.mantle.recipe.MantleRecipes;

import java.util.List;

/** Standard shaped crafting recipe that fails if any of the fallback recipes matches. Used to allow adding specific recipes that are ignored by the general recipe. */
public class ShapedFallbackRecipe extends ShapedRecipe implements FallbackCraftingRecipe {
  /** Codec for JSON */
  public static final MapCodec<ShapedFallbackRecipe> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
    Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.commonInfo),
    CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> r.bookInfo),
    ShapedRecipePattern.MAP_CODEC.forGetter(r -> r.pattern),
    ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> r.result),
    Identifier.CODEC.listOf(1, Integer.MAX_VALUE).fieldOf("alternatives").forGetter(r -> r.alternatives)
  ).apply(builder, ShapedFallbackRecipe::new));
  /** Codec for network */
  public static final StreamCodec<RegistryFriendlyByteBuf,ShapedFallbackRecipe> STREAM_CODEC = StreamCodec.composite(
    Recipe.CommonInfo.STREAM_CODEC, r -> r.commonInfo,
    CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> r.bookInfo,
    ShapedRecipePattern.STREAM_CODEC, r -> r.pattern,
    ItemStackTemplate.STREAM_CODEC, r -> r.result,
    MantleStreamCodecs.RESOURCE_LOCATION_LIST, r -> r.alternatives,
    ShapedFallbackRecipe::new);

  /** Recipes to skip if they match */
  private final List<Identifier> alternatives;
  private List<CraftingRecipe> alternativeCache;

  /** Creates a recipe from the passed parameters */
  public ShapedFallbackRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo, ShapedRecipePattern pattern, ItemStackTemplate result, List<Identifier> alternatives) {
    super(commonInfo, bookInfo, pattern, result);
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
  public RecipeSerializer<ShapedRecipe> getSerializer() {
    return (RecipeSerializer<ShapedRecipe>) (RecipeSerializer<?>) MantleRecipes.CRAFTING_SHAPED_FALLBACK.get();
  }
}
