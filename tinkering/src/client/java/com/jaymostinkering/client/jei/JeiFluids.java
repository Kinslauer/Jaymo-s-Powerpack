package com.jaymostinkering.client.jei;

import com.jaymostinkering.neo.fluids.FluidStack;
import mezz.jei.api.fabric.constants.FabricTypes;
import mezz.jei.api.fabric.ingredients.fluids.IJeiFluidIngredient;
import mezz.jei.api.fabric.ingredients.fluids.JeiFluidIngredient;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.IIngredientTypeWithSubtypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.world.level.material.Fluid;

import java.util.List;

/**
 * Crosses between the port's {@link FluidStack}, counted in millibuckets, and JEI's own fluid ingredient on Fabric,
 * counted in droplets.
 */
public final class JeiFluids {
	/** JEI's ingredient type for fluids */
	public static final IIngredientTypeWithSubtypes<Fluid, IJeiFluidIngredient> TYPE = FabricTypes.FLUID_STACK;

	private JeiFluids() {
	}

	/** Makes JEI's ingredient from the stack */
	public static IJeiFluidIngredient of(FluidStack stack) {
		return new JeiFluidIngredient(stack.toVariant(), stack.droplets());
	}

	/** Makes JEI's ingredients from the stacks. JEI takes no blank fluids, so empty stacks are left out. */
	public static List<IJeiFluidIngredient> of(List<FluidStack> stacks) {
		return stacks.stream().filter(stack -> !stack.isEmpty()).map(JeiFluids::of).toList();
	}

	/** Makes the port's stack from JEI's ingredient */
	public static FluidStack stack(IJeiFluidIngredient ingredient) {
		return FluidStack.fromDroplets(ingredient.getFluidVariant(), ingredient.getAmount());
	}

	/** Gets the fluid in any JEI ingredient, empty if it is not a fluid */
	public static FluidStack stack(ITypedIngredient<?> ingredient) {
		return ingredient.getIngredient(TYPE).map(JeiFluids::stack).orElse(FluidStack.EMPTY);
	}

	/** Gets the fluid the slot shows right now, empty if it shows none */
	public static FluidStack displayed(IRecipeSlotView slot) {
		return slot.getDisplayedIngredient(TYPE).map(JeiFluids::stack).orElse(FluidStack.EMPTY);
	}

	/** Turns a tank size in millibuckets into the droplets JEI's fluid renderer measures against */
	public static long capacity(int millibuckets) {
		return FluidStack.toDroplets(millibuckets);
	}
}
