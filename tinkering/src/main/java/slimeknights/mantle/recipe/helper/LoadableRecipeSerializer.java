package slimeknights.mantle.recipe.helper;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import slimeknights.mantle.data.codec.LoadableMapCodec;
import slimeknights.mantle.data.loadable.field.ContextKey;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.network.codec.StreamableCodec;
import slimeknights.mantle.util.typed.TypedMapBuilder;

import javax.annotation.Nullable;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Makes recipe serializers from loadables. Use {@link ContextKey#ID} to get the recipe ID.
 * 26.3's {@link RecipeSerializer} is a record of two codecs, so this is a factory: the codecs are given a context that
 * learns its serializer once the record exists.
 */
public final class LoadableRecipeSerializer {
  /** Context key to use if you want the recipe serializer passed into your recipe */
  public static final ContextKey<RecipeSerializer<?>> SERIALIZER = new ContextKey<>("serializer");
  /** Context key to use if you want the recipe type passed into your recipe, requires {@link #of(RecordLoadable, Supplier)} for your serializer. */
  public static final ContextKey<RecipeType<?>> TYPE = new ContextKey<>("type");
  /** Field for a group key in a recipe (common requirement) */
  public static final LoadableField<String,Recipe<?>> RECIPE_GROUP = StringLoadable.DEFAULT.defaultField("group", "", Recipe::group);

  private LoadableRecipeSerializer() {}

  /** Creates a standard serializer from a loadable */
  public static <T extends Recipe<?>> RecipeSerializer<T> of(RecordLoadable<T> loadable) {
    return create(loadable, null);
  }

  /** Creates a type aware serializer from a loadable */
  public static <T extends R, R extends Recipe<?>> RecipeSerializer<T> of(RecordLoadable<T> loadable, Supplier<? extends RecipeType<R>> type) {
    return create(loadable, type);
  }

  private static <T extends Recipe<?>> RecipeSerializer<T> create(RecordLoadable<T> loadable, @Nullable Supplier<? extends RecipeType<?>> type) {
    Context context = new Context(type);
    RecipeSerializer<T> serializer = new RecipeSerializer<>(new LoadableMapCodec<>(loadable, context), new StreamableCodec<>(loadable, context));
    context.serializer = serializer;
    return serializer;
  }

  /** Adds the serializer, and the recipe type if known, to the loading context */
  private static class Context implements Consumer<TypedMapBuilder> {
    @Nullable
    private final Supplier<? extends RecipeType<?>> type;
    private RecipeSerializer<?> serializer;

    private Context(@Nullable Supplier<? extends RecipeType<?>> type) {
      this.type = type;
    }

    @Override
    public void accept(TypedMapBuilder builder) {
      builder.put(SERIALIZER, serializer);
      // unfortuantely do not know what recipe we are parsing, but can at least notify which recipe serializer
      Identifier id = BuiltInRegistries.RECIPE_SERIALIZER.getKey(serializer);
      if (id != null) {
        builder.put(ContextKey.DEBUG, "Recipe of type " + id);
      } else {
        builder.put(ContextKey.DEBUG, "Recipe of unregistered serializer " + serializer);
      }
      if (type != null) {
        builder.put(TYPE, type.get());
      }
    }
  }
}
