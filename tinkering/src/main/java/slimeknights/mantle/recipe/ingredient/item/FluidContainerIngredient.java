package slimeknights.mantle.recipe.ingredient.item;

import com.jaymostinkering.neo.common.CraftingRemainder;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.capabilities.Capabilities.FluidHandler;
import com.jaymostinkering.neo.common.crafting.ICustomIngredient;
import com.jaymostinkering.neo.common.crafting.IngredientType;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredient;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.data.codec.MantleCodecs;
import slimeknights.mantle.recipe.MantleRecipes;
import slimeknights.mantle.registration.object.FluidObject;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Ingredient that matches a container with exactly the given fluid.
 * Meant for matching items that behave like buckets, which are either filled or drained with no partial states.
 * @param fluid      Fluid to match. Amount must be an exact match.
 * @param amount     Amount to match, must be exact.
 * @param displayStacks  If not empty, will display the given list of stacks as possible inputs.
 * @param container  If present, will fill the container with the display fluids for possible inputs.
 *
 * The stacks are kept as templates: recipes load before item components are bound, when no stack can be made.
 */
@SuppressWarnings("unused")  // API
public record FluidContainerIngredient(FluidIngredient fluid, int amount, List<ItemStackTemplate> displayStacks, Optional<ItemStackTemplate> container) implements ICustomIngredient {
  public static final MapCodec<FluidContainerIngredient> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
    FluidIngredient.CODEC_NON_EMPTY.fieldOf("fluid").forGetter(FluidContainerIngredient::fluid),
    ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(FluidContainerIngredient::amount),
    MantleCodecs.compactList(ItemStackTemplate.CODEC).fieldOf("display").forGetter(FluidContainerIngredient::displayStacks),
    ItemStackTemplate.CODEC.optionalFieldOf("container").forGetter(FluidContainerIngredient::container)
  ).apply(instance, FluidContainerIngredient::new));
  public static final StreamCodec<RegistryFriendlyByteBuf, FluidContainerIngredient> STREAM_CODEC = StreamCodec.composite(
    FluidIngredient.STREAM_CODEC, FluidContainerIngredient::fluid,
    ByteBufCodecs.VAR_INT, FluidContainerIngredient::amount,
    ItemStackTemplate.STREAM_CODEC.apply(ByteBufCodecs.list()), FluidContainerIngredient::displayStacks,
    ByteBufCodecs.optional(ItemStackTemplate.STREAM_CODEC), FluidContainerIngredient::container,
    FluidContainerIngredient::new);

  public static final Identifier ID = Mantle.getResource("fluid_container");

  /** Creates an instance from a fluid ingredient with the given stacks for display */
  public static Ingredient withDisplay(FluidIngredient fluid, int amount, ItemStack... display) {
    return new FluidContainerIngredient(fluid, amount, Arrays.stream(display).map(ItemStackTemplate::fromNonEmptyStack).toList(), Optional.empty()).toVanilla();
  }
  /** Creates an instance from a fluid ingredient with the given items for display */
  public static Ingredient withDisplay(FluidIngredient fluid, int amount, ItemLike... display) {
    return new FluidContainerIngredient(fluid, amount, Arrays.stream(display).map(item -> new ItemStackTemplate(item.asItem())).toList(), Optional.empty()).toVanilla();
  }

  /** Creates an instance that fills the given fluid container for display stacks */
  public static Ingredient forContainer(FluidIngredient fluid, int amount, ItemStack container) {
    return new FluidContainerIngredient(fluid, amount, List.of(), Optional.of(ItemStackTemplate.fromNonEmptyStack(container))).toVanilla();
  }

  /** Creates an instance that fills the given fluid container for display stacks */
  public static Ingredient forContainer(FluidIngredient fluid, int amount, ItemLike container) {
    return new FluidContainerIngredient(fluid, amount, List.of(), Optional.of(new ItemStackTemplate(container.asItem()))).toVanilla();
  }

  /** Creates an instance for 1 bucket of the given fluid, using the bucket form as the display stack. */
  public static Ingredient fromFluid(FluidObject<?> fluid) {
    return withDisplay(fluid.ingredient(), FluidType.BUCKET_VOLUME, fluid);
  }

  @Override
  public IngredientType<FluidContainerIngredient> getType() {
    return MantleRecipes.FLUID_CONTAINER_INGREDIENT.get();
  }

  @Override
  public boolean isSimple() {
    return false;
  }

  @Override
  public boolean test(ItemStack stack) {
    if (stack.isEmpty()) {
      return false;
    }
    // check that we have a craft remainder item. if we don't, we don't know how to properly drain this item
    ItemStack container = CraftingRemainder.of(stack);
    if (container.isEmpty()) {
      return false;
    }
    // need a copy of the stack with count 1 as stacked fluid containers might otherwise give wrong values
    stack = stack.copyWithCount(1);
    // must have a fluid capability with exactly 1 tank
    IFluidHandlerItem handler = Capabilities.FluidHandler.ITEM.getCapability(stack);
    if (handler == null || handler.getTanks() != 1) {
      return false;
    }
    // second, must contain exactly the requested fluid
    FluidStack fluid = handler.getFluidInTank(0);
    if (fluid.isEmpty() || !this.fluid.test(fluid) || this.amount != fluid.getAmount()) {
      return false;
    }
    // alright, we know it has the fluid, the question is just whether draining the fluid will give the craft remainder
    // since we already copied we can just go ahead and drain it
    FluidStack drained = handler.drain(fluid, FluidAction.EXECUTE);
    return FluidStack.matches(drained, fluid) && ItemStack.matches(container, handler.getContainer());
  }

  @Override
  public Stream<ItemStack> getItems() {
    Stream<ItemStack> display = this.displayStacks.stream().map(ItemStackTemplate::create);
    if (this.container.isEmpty()) {
      return display;
    }
    ItemStackTemplate template = this.container.get();
    // combine display items (might be empty) with filled container item
    return Stream.concat(
      display,
      Arrays.stream(fluid.getStacks()).map(fluid -> {
        ItemStack container = template.create();
        IFluidHandlerItem handler = Capabilities.FluidHandler.ITEM.getCapability(container);
        if (handler != null && handler.fill(fluid.copy(), FluidAction.EXECUTE) == fluid.getAmount()) {
          return handler.getContainer();
        }
        return ItemStack.EMPTY;
      }).filter(stack -> !stack.isEmpty())
    );
  }
}
