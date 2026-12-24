package slimeknights.mantle.fluid;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import com.jaymostinkering.neo.common.Tags;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import slimeknights.mantle.recipe.helper.FluidOutput;

public class PotionFluidType extends FluidType {
  public PotionFluidType(Properties properties) {
    super(properties);
  }

  @Override
  public String getDescriptionId(FluidStack stack) {
    // same key as PotionContents.getName, which only gives the component
    PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    return "item.minecraft.potion.effect." + contents.customName().or(() -> contents.potion().map(potion -> potion.value().name())).orElse("empty");
  }

  @Override
  public ItemStack getBucket(FluidStack fluidStack) {
    ItemStack itemStack = new ItemStack(fluidStack.getFluid().getBucket());
    itemStack.applyComponents(fluidStack.getComponentsPatch());
    return itemStack;
  }

  /** Creates the potion tag */
  private static CompoundTag potionTag(Identifier location) {
    CompoundTag tag = new CompoundTag();
    tag.putString("Potion", location.toString());
    return tag;
  }

  /** Creates a fluid stack for the given potion */
  public static FluidStack potionFluid(net.minecraft.core.Holder<Potion> potion, int size) {
    FluidStack fluid = new FluidStack(MantleFluids.potion.get(), size);
    fluid.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
    return fluid;
  }

  /** Creates a fluid output for the given potion */
  public static FluidOutput potionResult(net.minecraft.core.Holder<Potion> potion, int size) {
    DataComponentPatch patch = DataComponentPatch.builder().set(DataComponents.POTION_CONTENTS, new PotionContents(potion)).build();
    return FluidOutput.fromTag(Tags.Fluids.POTION, size, patch);
  }

  /** Creates a potion bucket for the given potion */
  public static ItemStack potionBucket(net.minecraft.core.Holder<Potion> potion) {
    ItemStack stack = new ItemStack(MantleFluids.potion);
    stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
    return stack;
  }
}
