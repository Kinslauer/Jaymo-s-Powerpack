package com.jaymospowers.tinkering.smeltery;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.library.recipe.melting.IDisplayableMeltingRecipe;
import slimeknights.tconstruct.library.recipe.melting.IMeltingRecipe;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeInput;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeInput.OreRateType;

/** The one melting recipe for everything {@link Melting} works out ({@code jaymospowers:pack_melting}). */
public final class PackMelting implements IMeltingRecipe, MultiNamedRecipe<IDisplayableMeltingRecipe> {
	private static final PackMelting INSTANCE = new PackMelting();
	public static final RecipeSerializer<PackMelting> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

	private PackMelting() {
	}

	@Override
	public boolean matches(MeltingRecipeInput input, Level level) {
		return !Melting.of(input.getItem()).isEmpty();
	}

	@Override
	public FluidStack getOutput(MeltingRecipeInput input) {
		ItemStack stack = input.getItem();
		List<FluidStack> liquids = Melting.of(stack);
		if (liquids.isEmpty()) {
			return FluidStack.EMPTY;
		}
		return Melting.ore(stack) ? input.getOreRate().applyOreBoost(OreRateType.METAL, liquids.getFirst(), true) : liquids.getFirst();
	}

	@Override
	public int getTemperature(MeltingRecipeInput input) {
		return temperature(Melting.of(input.getItem()));
	}

	private static int temperature(List<FluidStack> liquids) {
		return liquids.stream().mapToInt(IMeltingRecipe::getTemperature).max().orElse(0);
	}

	@Override
	public int getTime(MeltingRecipeInput input) {
		return time(input.getItem(), Melting.of(input.getItem()));
	}

	private static int time(ItemStack stack, List<FluidStack> liquids) {
		int time = IMeltingRecipe.calcTimeForAmount(temperature(liquids), liquids.stream().mapToInt(FluidStack::getAmount).sum());
		return Melting.dust(stack) ? Math.max(1, time / Melting.DUST_SPEEDUP) : time;
	}

	/** Several metals in one thing (a helmet of iron and gold) all come out. */
	@Override
	public void handleByproducts(MeltingRecipeInput input, IFluidHandler handler) {
		List<FluidStack> liquids = Melting.of(input.getItem());
		for (int i = 1; i < liquids.size(); i++) {
			handler.fill(liquids.get(i).copy(), IFluidHandler.FluidAction.EXECUTE);
		}
	}

	@Override
	public boolean byproductsEverywhere() {
		return true;
	}

	@Override
	public RecipeSerializer<? extends Recipe<MeltingRecipeInput>> getSerializer() {
		return SERIALIZER;
	}

	/** For JEI: a page for each thing that melts this way. */
	@Override
	public List<NamedRecipe<IDisplayableMeltingRecipe>> getRecipes(Identifier id, HolderLookup.Provider provider) {
		List<ItemStack> stacks = new ArrayList<>();
		Melting.items().stream().sorted(java.util.Comparator.comparing(Item::toString)).forEach(item -> stacks.add(new ItemStack(item)));
		for (WeaponParts.Kind kind : WeaponParts.loaded()) {
			stacks.addAll(WeaponParts.heads(kind));
		}
		List<NamedRecipe<IDisplayableMeltingRecipe>> out = new ArrayList<>();
		for (ItemStack stack : stacks) {
			List<FluidStack> liquids = Melting.of(stack);
			if (!liquids.isEmpty()) {
				out.add(NamedRecipe.of(JaymosPowers.id("melting/" + out.size()), new Page(stack, liquids, temperature(liquids), time(stack, liquids),
					Melting.ore(stack))));
			}
		}
		return out;
	}

	/** What JEI shows of one thing melting. */
	private record Page(ItemStack stack, List<FluidStack> liquids, int temperature, int time, boolean ore) implements IDisplayableMeltingRecipe {
		@Override
		public List<ItemStack> getInputs() {
			return List.of(stack);
		}

		@Override
		public List<FluidStack> getOutputs() {
			return List.of(liquids.getFirst());
		}

		@Override
		public List<List<FluidStack>> getOutputWithByproducts() {
			return liquids.stream().map(List::of).toList();
		}

		@Override
		public OreRateType getOreType() {
			return ore ? OreRateType.METAL : null;
		}

		@Override
		public int getTemperature() {
			return temperature;
		}

		@Override
		public int getTime() {
			return time;
		}
	}
}
