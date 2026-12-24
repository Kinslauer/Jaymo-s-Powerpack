package slimeknights.tconstruct.library.recipe.ingredient;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.InstrumentComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.common.crafting.ICustomIngredient;
import com.jaymostinkering.neo.common.crafting.IngredientType;
import slimeknights.mantle.data.codec.MantleCodecs;
import slimeknights.mantle.network.codec.MantleStreamCodecs;
import slimeknights.tconstruct.library.codec.TinkerCodecs;
import slimeknights.tconstruct.library.codec.TinkerStreamCodecs;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;

import java.util.stream.Stream;

/** Ingredient matching an {@link net.minecraft.world.item.InstrumentItem} with a particular {@link DataComponents#INSTRUMENT}. */
public record InstrumentIngredient(Item item, HolderSet<Instrument> instrument) implements ICustomIngredient {
  public static final MapCodec<InstrumentIngredient> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
    MantleCodecs.NON_AIR_ITEM.fieldOf("item").forGetter(InstrumentIngredient::item),
    TinkerCodecs.INSTRUMENT_SET.fieldOf("instrument").forGetter(InstrumentIngredient::instrument)
  ).apply(instance, InstrumentIngredient::new));
  public static final StreamCodec<RegistryFriendlyByteBuf,InstrumentIngredient> STREAM_CODEC = StreamCodec.composite(
    MantleStreamCodecs.ITEM, InstrumentIngredient::item,
    TinkerStreamCodecs.INSTRUMENT_SET, InstrumentIngredient::instrument,
    InstrumentIngredient::new);

  /** Creates a new instance matching the given instrument */
  public static Ingredient of(ItemLike item, HolderSet<Instrument> instrument) {
    return new InstrumentIngredient(item.asItem(), instrument).toVanilla();
  }

  @Override
  public IngredientType<InstrumentIngredient> getType() {
    return TinkerRecipes.instrumentIngredient.get();
  }

  @Override
  public boolean isSimple() {
    return false;
  }

  @Override
  public boolean test(ItemStack stack) {
    if (!stack.is(item)) {
      return false;
    }
    InstrumentComponent instrument = stack.get(DataComponents.INSTRUMENT);
    return instrument != null && this.instrument.contains(instrument.instrument());
  }

  @Override
  public Stream<ItemStack> getItems() {
    return instrument.stream().map(instrument -> {
      ItemStack stack = new ItemStack(item);
      stack.set(DataComponents.INSTRUMENT, new InstrumentComponent(instrument));
      return stack;
    });
  }
}
