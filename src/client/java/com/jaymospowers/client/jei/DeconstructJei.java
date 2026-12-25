package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.bits.Deconstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * JEI's Deconstruct page ({@link Deconstruct}): each thing that comes apart by recipe or data file, and what one of it gives
 * at full yield, from the server's list. Only loaded by JEI, on {@link SimpleCategory}.
 */
public final class DeconstructJei implements IModPlugin {
	static final int NOTES = 3;
	static final IRecipeType<SimpleCategory.Recipe> DECONSTRUCT = IRecipeType.create(JaymosPowers.MOD_ID, "deconstruct", SimpleCategory.Recipe.class);

	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("deconstruct");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		registration.addRecipeCategories(new SimpleCategory(registration.getJeiHelpers().getGuiHelper(), DECONSTRUCT,
			Component.translatable("jei.jaymospowers.deconstruct"), Items.SMITHING_TABLE, NOTES));
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		Component how = Component.translatable("jei.jaymospowers.deconstruct.how");
		List<SimpleCategory.Recipe> recipes = new ArrayList<>();
		for (Map.Entry<Item, Map<Item, Float>> entry : Deconstruct.clientParts.entrySet()) {
			List<ItemStack> parts = new ArrayList<>();
			MutableComponent each = Component.empty();
			boolean exact = true;
			for (Map.Entry<Item, Float> part : entry.getValue().entrySet()) {
				float amount = part.getValue();
				int shown = Math.max(1, Math.round(amount));
				exact &= shown == amount;
				parts.add(new ItemStack(part.getKey(), shown));
				if (!each.getSiblings().isEmpty()) {
					each.append(", ");
				}
				each.append(amount == (int)amount ? Integer.toString((int)amount) : String.format("%.2f", amount).replaceAll("0+$", ""))
					.append(" ").append(new ItemStack(part.getKey()).getHoverName());
			}
			if (parts.isEmpty()) {
				continue;
			}
			List<Component> notes = new ArrayList<>();
			notes.add(how);
			if (!exact || parts.size() > 1 + SimpleCategory.MAX_BYPRODUCTS) {
				notes.add(Component.translatable("jei.jaymospowers.deconstruct.each", each));
			}
			ItemStack whole = new ItemStack(entry.getKey());
			if (whole.isEnchantable()) {
				notes.add(Component.translatable("jei.jaymospowers.deconstruct.book"));
			}
			List<ItemStack> byproducts = parts.subList(1, Math.min(parts.size(), 1 + SimpleCategory.MAX_BYPRODUCTS));
			recipes.add(new SimpleCategory.Recipe(List.of(List.of(whole)), List.of(parts.getFirst()), notes, List.copyOf(byproducts)));
		}
		SimpleCategory.addRecipes(registration, DECONSTRUCT, recipes);
	}
}
