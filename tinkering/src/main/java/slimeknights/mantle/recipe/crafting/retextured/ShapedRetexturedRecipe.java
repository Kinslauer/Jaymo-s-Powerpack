package slimeknights.mantle.recipe.crafting.retextured;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import slimeknights.mantle.recipe.MantleRecipes;
import slimeknights.mantle.util.RetexturedHelper;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Recipe which sets the texture for a {@link slimeknights.mantle.block.RetexturedBlock} based on an ingredient input. */
@SuppressWarnings("WeakerAccess")
public class ShapedRetexturedRecipe extends ShapedRecipe {
  /** Codec for JSON */
  public static final MapCodec<ShapedRetexturedRecipe> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
    Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.commonInfo),
    CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> r.bookInfo),
    Pattern.MAP_CODEC.forGetter(r -> r.retexturedPattern),
    ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> r.result),
    Codec.BOOL.optionalFieldOf("match_all", false).forGetter(r -> r.matchAll)
  ).apply(builder, ShapedRetexturedRecipe::new));
  /** Codec for network */
  public static final StreamCodec<RegistryFriendlyByteBuf,ShapedRetexturedRecipe> STREAM_CODEC = StreamCodec.composite(
    Recipe.CommonInfo.STREAM_CODEC, r -> r.commonInfo,
    CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> r.bookInfo,
    Pattern.STREAM_CODEC, r -> r.retexturedPattern,
    ItemStackTemplate.STREAM_CODEC, r -> r.result,
    ByteBufCodecs.BOOL, r -> r.matchAll,
    ShapedRetexturedRecipe::new);

  private final Pattern retexturedPattern;
  private final boolean matchAll;

  /** Creates a new recipe using the passed parameters */
  protected ShapedRetexturedRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo, Pattern pattern, ItemStackTemplate result, boolean matchAll) {
    super(commonInfo, bookInfo, pattern.pattern, result);
    this.retexturedPattern = pattern;
    this.matchAll = matchAll;
  }

  /** Gets the texture ingredient for the recipe */
  public Ingredient getTexture() {
    return retexturedPattern.texture;
  }

  @Override
  public ItemStack assemble(CraftingInput input) {
    ItemStack result = super.assemble(input);
    Block currentTexture = null;
    Ingredient texture = getTexture();
    for (int i = 0; i < input.size(); i++) {
      ItemStack stack = input.getItem(i);
      if (!stack.isEmpty() && texture.test(stack)) {
        // fetch texture from the block if it has one
        Block block = RetexturedHelper.getTexture(stack);
        // assuming it does not, use the block itself as the texture (provided it is not the result that is)
        if (block == Blocks.AIR && stack.getItem() != result.getItem()) {
          block = Block.byItem(stack.getItem());
        }
        // if no texture, skip
        if (block == Blocks.AIR) {
          continue;
        }

        // if we have not found a texture yet, store the found block
        if (currentTexture == null) {
          currentTexture = block;
          // match all means we must check the rest. If not match all, we can be done
          if (!matchAll) {
            break;
          }

          // if we found a texture before, must match or we do no texture
        } else if (currentTexture != block) {
          currentTexture = null;
          break;
        }
      }
    }

    // set the texture if found. No texture will use the fallback
    if (currentTexture != null) {
      return RetexturedHelper.setTexture(result, currentTexture);
    }
    return result;
  }

  @SuppressWarnings("unchecked")
  @Override
  public RecipeSerializer<ShapedRecipe> getSerializer() {
    return (RecipeSerializer<ShapedRecipe>) (RecipeSerializer<?>) MantleRecipes.CRAFTING_SHAPED_RETEXTURED.get();
  }


  /* JEI */

  private List<ItemStack> displayOutputs;
  private int[] textureSlots;

  /** Gets the result item without any texture. */
  public ItemStack getPlainOutput() {
    return result.create();
  }

  /** Gets all variants of the output stack to display in JEI */
  public List<ItemStack> getDisplayOutputs() {
    if (displayOutputs == null) {
      displayOutputs = getTexture().items()
        .map(item -> RetexturedHelper.setTexture(result.create(), Block.byItem(item.value())))
        .toList();
      if (displayOutputs.isEmpty()) {
        displayOutputs = List.of(result.create());
      }
    }

    return displayOutputs;
  }

  /** Gets a list of indices that contain the texture ingredient */
  public int[] getTextureSlots() {
    if (textureSlots == null) {
      List<Optional<Ingredient>> inputs = getIngredients();
      Ingredient texture = getTexture();
      textureSlots = IntStream.range(0, inputs.size()).filter(i -> inputs.get(i).orElse(null) == texture).toArray();
    }
    return textureSlots;
  }


  /* Helpers */

  /** Data object holding information on the shaped pattern plus the texture ingredient */
  public record Pattern(ShapedRecipePattern pattern, Ingredient texture, char textureSymbol) {
    /** Codec for JSON parsing */
    public static final MapCodec<Pattern> MAP_CODEC = Data.MAP_CODEC.flatXmap(Pattern::unpack, pattern -> {
      if (pattern.textureSymbol == '\0') {
        return DataResult.error(() -> "Cannot encode unpacked recipe");
      }
      return pattern.pattern.data.map(data -> DataResult.success(new Pattern.Data(data, pattern.textureSymbol)))
        .orElseGet(() -> DataResult.error(() -> "Cannot encode unpacked recipe"));
    });
    /** Codec for byte buffer */
    public static final StreamCodec<RegistryFriendlyByteBuf, Pattern> STREAM_CODEC = StreamCodec.composite(
      ShapedRecipePattern.STREAM_CODEC, Pattern::pattern,
      ByteBufCodecs.VAR_INT, Pattern::textureIndex,
      (pattern, texture) -> {
        // select the ingredient from the list by index, using modulo if invalid
        List<Optional<Ingredient>> ingredients = pattern.ingredients();
        Optional<Ingredient> selected = ingredients.isEmpty() ? Optional.empty() : ingredients.get(texture % ingredients.size());
        return new Pattern(pattern, selected.or(() -> ingredients.stream().flatMap(Optional::stream).findFirst()).orElseGet(() -> Ingredient.of(Stream.empty())), '\0');
      }
    );

    /** Gets the index of the pattern ingredient */
    private int textureIndex() {
      List<Optional<Ingredient>> ingredients = pattern.ingredients();
      // find the pattern in the ingredients list
      for (int i = 0; i < ingredients.size(); i++) {
        if (ingredients.get(i).orElse(null) == texture) {
          return i;
        }
      }
      // if that fails, use the first non-empty ingredient
      for (int i = 0; i < ingredients.size(); i++) {
        if (ingredients.get(i).isPresent()) {
          return i;
        }
      }
      // shouldn't fail, but on the chance it does, use 0
      return 0;
    }

    /** Unpacks the texture from the given data */
    private static DataResult<Pattern> unpack(Data data) {
      Ingredient texture = data.data.key().get(data.textureSymbol);
      if (texture == null) {
        return DataResult.error(() -> "Texture references symbol '" + data.textureSymbol + "' but its not defined in the key");
      }
      return ShapedRecipePattern.unpack(data.data).map(pattern -> new Pattern(pattern, texture, data.textureSymbol));
    }

    /** Raw data from the recipe instance */
    private record Data(ShapedRecipePattern.Data data, char textureSymbol) {
      public static final MapCodec<Data> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        ShapedRecipePattern.Data.MAP_CODEC.forGetter(Data::data),
        ShapedRecipePattern.Data.SYMBOL_CODEC.fieldOf("texture").forGetter(Data::textureSymbol)
      ).apply(instance, Data::new));
    }
  }
}
