package slimeknights.tconstruct.library.codec;

import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.core.HolderSet;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Function;
import java.util.stream.Stream;

/** This class contains codecs for various vanilla things that we need to use in codecs. */
public class TinkerCodecs {
  /** Codec for a vanilla ingredient inside a modded ingredient, under "match". Ingredients no longer have an object form to merge into the parent. */
  public static final MapCodec<Ingredient> NESTED = Ingredient.CODEC.fieldOf("match");

  /** Codec for a holder set of instruments. Used in {@link slimeknights.tconstruct.library.recipe.ingredient.InstrumentIngredient} */
  /** Instruments are a data registry, so this needs registry access when parsing */
  public static final Codec<HolderSet<Instrument>> INSTRUMENT_SET = RegistryCodecs.holderSet(Registries.INSTRUMENT);

  /** Creates a codec of an object to int map */
  public static <T> Codec<Object2IntMap<T>> object2IntMap(Codec<T> codec) {
    return Codec.unboundedMap(codec, Codec.INT).xmap(Object2IntOpenHashMap::new, Object2ObjectOpenHashMap::new);
  }
}
