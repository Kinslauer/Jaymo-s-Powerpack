package slimeknights.mantle.plugin.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.helpers.IPlatformFluidHelper;
import mezz.jei.api.ingredients.subtypes.UidContext;
import com.jaymostinkering.client.jei.JeiFluids;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IModIngredientRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import org.jetbrains.annotations.ApiStatus.Internal;
import org.jetbrains.annotations.Nullable;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.client.screen.MultiModuleScreen;
import slimeknights.mantle.config.Config;
import slimeknights.mantle.fluid.MantleFluids;
import slimeknights.mantle.fluid.PotionFluidType;
import slimeknights.mantle.inventory.MultiModuleContainerMenu;
import slimeknights.mantle.plugin.jei.entity.EntityIngredientHelper;
import slimeknights.mantle.plugin.jei.entity.EntityIngredientRenderer;
import slimeknights.mantle.recipe.MultiRecipeHolder;
import slimeknights.mantle.recipe.crafting.retextured.ShapedRetexturedRecipe;
import slimeknights.mantle.recipe.ingredient.EntityIngredient.EntityInput;

import java.util.Collections;
import java.util.List;

/** JEI plugin for Mantle. Anything needed to interact with Mantle JEI content can be found in {@link MantleJEIConstants} or other classes in this package. */
@Internal
public class JEIPlugin implements IModPlugin {
  @Override
  public Identifier getPluginUid() {
    return Mantle.getResource("jei");
  }

  @Override
  public void registerIngredients(IModIngredientRegistration registration) {
    registration.register(MantleJEIConstants.ENTITY_TYPE, Collections.emptyList(), new EntityIngredientHelper(), new EntityIngredientRenderer(16), EntityInput.CODEC);
  }

  @Override
  public void registerItemSubtypes(ISubtypeRegistration registration) {
    if (MantleFluids.potion.isBound()) {
      registration.registerSubtypeInterpreter(MantleFluids.potion.asItem(), (stack, context) -> potion(stack.get(DataComponents.POTION_CONTENTS)));
    }
  }

  @Override
  public <T> void registerFluidSubtypes(ISubtypeRegistration registration, IPlatformFluidHelper<T> platformFluidHelper) {
    if (MantleFluids.potion.isBound()) {
      registration.registerSubtypeInterpreter(JeiFluids.TYPE, MantleFluids.potion.get(), (fluid, context) -> potion(JeiFluids.stack(fluid).get(DataComponents.POTION_CONTENTS)));
    }
  }

  /** Potion fluids and buckets are told apart by their potion */
  @Nullable
  private static Holder<Potion> potion(@Nullable PotionContents contents) {
    return contents == null ? null : contents.potion().orElse(null);
  }

  /** Expands multirecipes for the given vanilla type into the given JEI category. */
  private static <C extends RecipeInput, V extends Recipe<C>> void addMultiRecipes(IRecipeRegistration registration, HolderLookup.Provider provider, RecipeAccess manager, RecipeType<V> vanillaType, IRecipeType<RecipeHolder<V>> jeiType) {
    List<RecipeHolder<V>> recipes = MultiRecipeHolder.getVanillaRecipes(provider, manager, vanillaType).toList();
    if (!recipes.isEmpty()) {
      registration.addRecipes(jeiType, recipes);
    }
  }

  @Override
  public void registerRecipes(IRecipeRegistration registration) {
    Level level = Minecraft.getInstance().level;
    assert level != null;
    RegistryAccess access = level.registryAccess();
    RecipeAccess manager = level.recipeAccess();
    addMultiRecipes(registration, access, manager, RecipeType.CRAFTING, RecipeTypes.CRAFTING);
    addMultiRecipes(registration, access, manager, RecipeType.SMELTING, RecipeTypes.SMELTING);
    addMultiRecipes(registration, access, manager, RecipeType.SMOKING, RecipeTypes.SMOKING);
    addMultiRecipes(registration, access, manager, RecipeType.BLASTING, RecipeTypes.BLASTING);
    addMultiRecipes(registration, access, manager, RecipeType.CAMPFIRE_COOKING, RecipeTypes.CAMPFIRE_COOKING);
    addMultiRecipes(registration, access, manager, RecipeType.STONECUTTING, RecipeTypes.STONECUTTING);
    addMultiRecipes(registration, access, manager, RecipeType.SMITHING, RecipeTypes.SMITHING);
  }

  @Override
  public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registry) {
    registry.getCraftingCategory().addExtension(ShapedRetexturedRecipe.class, new RetexturableRecipeExtension());
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  @Override
  public void registerGuiHandlers(IGuiHandlerRegistration registration) {
    registration.addGuiContainerHandler(MultiModuleScreen.class, new MultiModuleContainerHandler());
  }

  @Override
  public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
    if (MantleFluids.potion.isBound()) {
      // hide the blank potion with no data
      jeiRuntime.getJeiHelpers().getIngredientVisibility().hideIngredients(
        JeiFluids.TYPE, List.of(JeiFluids.of(new FluidStack(MantleFluids.potion.get(), FluidType.BUCKET_VOLUME))), List.of(UidContext.Ingredient));
      // if requested, show potions with each variant data
      if (Config.SHOW_POTION_FLUID_IN_JEI.getAsBoolean()) {
        jeiRuntime.getIngredientManager().addIngredientsAtRuntime(JeiFluids.TYPE,
          BuiltInRegistries.POTION.listElements()
            .filter(holder -> !holder.equals(Potions.WATER))
            .map(holder -> JeiFluids.of(PotionFluidType.potionFluid(holder, FluidType.BUCKET_VOLUME)))
            .toList());
      }
    }
  }

  private static class MultiModuleContainerHandler<C extends MultiModuleContainerMenu<?>> implements IGuiContainerHandler<MultiModuleScreen<C>> {
    @Override
    public List<Rect2i> getGuiExtraAreas(MultiModuleScreen<C> guiContainer) {
      return guiContainer.getModuleAreas();
    }
  }
}
