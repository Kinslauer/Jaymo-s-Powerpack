package slimeknights.tconstruct.fluids.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.common.conditions.ItemExistsCondition;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.fluid.transfer.AbstractFluidContainerTransferProvider;
import slimeknights.mantle.fluid.transfer.EmptyFluidContainerTransfer;
import slimeknights.mantle.fluid.transfer.FillFluidContainerTransfer;
import slimeknights.mantle.recipe.helper.FluidOutput;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.data.FakeRegistryEntry;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.plugin.ModIds;
import slimeknights.tconstruct.shared.block.SlimeType;

import java.util.concurrent.CompletableFuture;

/** Handles fluid transfer added by tinkers */
@Internal
public class FluidContainerTransferProvider extends AbstractFluidContainerTransferProvider {
  public FluidContainerTransferProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> registries) {
    super(packOutput, TConstruct.MOD_ID, registries);
  }

  @Override
  protected void addTransfers(HolderLookup.Provider registries) {
    addFillEmpty("meat_soup_", TinkerFluids.meatSoupBowl, Items.BOWL, TinkerFluids.meatSoup, FluidValues.BOWL, false);
    // these bottles are fluid handlers, but glass bottles are not
    addBottleFill("venom_bottle_fill", TinkerFluids.venomBottle, TinkerFluids.venom);
    addBottleFill("earth_slime_bottle_fill", TinkerFluids.slimeBottle.get(SlimeType.EARTH), TinkerFluids.earthSlime);
    addBottleFill("sky_slime_bottle_fill",   TinkerFluids.slimeBottle.get(SlimeType.SKY),   TinkerFluids.skySlime);
    addBottleFill("ichor_slime_bottle_fill", TinkerFluids.slimeBottle.get(SlimeType.ICHOR), TinkerFluids.ichor);
    addBottleFill("ender_slime_bottle_fill", TinkerFluids.slimeBottle.get(SlimeType.ENDER), TinkerFluids.enderSlime);
    addBottleFill("magma_bottle_fill",       TinkerFluids.magmaBottle,                      TinkerFluids.magma);

    // fiery bottles
    FluidOutput fieryBottle = TinkerFluids.fieryLiquid.result(FluidValues.BOTTLE);
    addContainerlessEmpty("fiery_blood", ModIds.TWILIGHT_FOREST, fieryBottle);
    addContainerlessEmpty("fiery_tears", ModIds.TWILIGHT_FOREST, fieryBottle);
  }

  /** Adds a recipe for a bottle that fills with 250mb of fluid, emptying is assumed handled */
  protected void addBottleFill(String name, ItemLike output, FluidObject<?> fluid) {
    addTransfer(name, new FillFluidContainerTransfer(Ingredient.of(Items.GLASS_BOTTLE), ItemOutput.fromItem(output), fluid.ingredient(FluidValues.BOTTLE)));
  }

  /** Adds a recipe to empty an item, returning no container */
  @SuppressWarnings("SameParameterValue")
  protected void addContainerlessEmpty(String name, String domain, FluidOutput fluid) {
    Identifier id = Identifier.fromNamespaceAndPath(domain, name);
    addTransfer(domain + '_' + name, new EmptyFluidContainerTransfer(Ingredient.of(FakeRegistryEntry.item(id)), ItemOutput.EMPTY, fluid), new ItemExistsCondition(id));
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Fluid Container Transfer";
  }
}
