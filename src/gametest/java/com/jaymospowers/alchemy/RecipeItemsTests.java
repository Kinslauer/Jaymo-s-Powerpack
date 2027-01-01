package com.jaymospowers.alchemy;

import com.jaymospowers.alchemy.crucible.Crucibles;
import com.jaymospowers.alchemy.infusion.Infusion;
import com.jaymospowers.client.jei.SpecItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The recipe viewer's altar and crucible pages list the same items as the altar and the crucible take. */
public final class RecipeItemsTests {
	/** {@link SpecItems#of} names just the items {@link Infusion#itemMatches} says yes to, in the same order, for every recipe there is. */
	@GameTest
	public void everyRecipeNamesTheSameItems(final GameTestHelper helper) {
		final Set<String> specs = new TreeSet<>(List.of("#minecraft:logs", "#jaymospowers:no_such_tag", "jaymospowers:no_such_item", "minecraft:air", "Not An Id", "#Not A Tag"));
		for (final Infusion.Recipe recipe : Infusion.recipes()) {
			specs.add(recipe.centre());
			specs.addAll(recipe.components());
		}
		for (final Crucibles.Recipe recipe : Crucibles.recipes()) {
			specs.add(recipe.catalyst());
		}
		if (specs.size() < 20) {
			throw helper.assertionException("the recipes should be loaded, only %s specs", specs.size());
		}
		final List<ItemStack> every = new ArrayList<>();
		for (final Item item : BuiltInRegistries.ITEM) {
			if (item != Items.AIR) {
				every.add(new ItemStack(item));
			}
		}
		for (final String spec : specs) {
			final List<Item> want = every.stream().filter(stack -> Infusion.itemMatches(spec, stack)).map(ItemStack::getItem).toList();
			final List<Item> got = SpecItems.of(spec);
			if (!got.equals(want)) {
				throw helper.assertionException("%s should name %s, not %s", spec, want, got);
			}
		}
		helper.succeed();
	}
}
