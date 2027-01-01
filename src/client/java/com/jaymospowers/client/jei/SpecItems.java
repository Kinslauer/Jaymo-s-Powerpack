package com.jaymospowers.client.jei;

import com.jaymospowers.alchemy.infusion.Infusion;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The items an altar's or a crucible's recipe names, for their recipe pages. Asks nothing of the game's client, so the server's tests can check it. */
public final class SpecItems {
	private SpecItems() {
	}

	/**
	 * Every item {@code spec} (an item id or {@code #tag}) names, in registry order: the items
	 * {@link Infusion#itemMatches} says yes to, asked of the registry or the tag. (Trying every item there is for each of the
	 * hundred-odd recipes was part of the freeze on joining a world.)
	 */
	public static List<Item> of(String spec) {
		if (spec.startsWith("#")) {
			Identifier tag = Identifier.tryParse(spec.substring(1));
			if (tag == null) {
				return List.of();
			}
			List<Item> items = new ArrayList<>();
			for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, tag))) {
				if (holder.value() != Items.AIR) {
					items.add(holder.value());
				}
			}
			items.sort(Comparator.comparingInt(BuiltInRegistries.ITEM::getId));
			return items;
		}
		Identifier id = Identifier.tryParse(spec);
		return id == null ? List.of() : BuiltInRegistries.ITEM.getOptional(id).filter(item -> item != Items.AIR).map(List::of).orElse(List.of());
	}
}
