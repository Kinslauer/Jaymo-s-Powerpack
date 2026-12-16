package com.jaymospowers.soulslike;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A Soulslike Weaponry thing with lore under its name (their {@code LoreItem}): the lines
 * {@code tooltip.jaymospowers.<id>.part_1}, {@code part_2} and on, as many as there are, in dark grey.
 */
public class SoulsLore extends Item {
	/** The most lore lines looked for. */
	static final int MOST_LINES = 16;

	public SoulsLore(Item.Properties properties) {
		super(properties);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		lore(this, builder);
	}

	/** {@code item}'s lore lines. */
	public static void lore(Item item, Consumer<Component> builder) {
		String id = BuiltInRegistries.ITEM.getKey(item).getPath();
		for (int n = 1; n <= MOST_LINES; n++) {
			String key = "tooltip.jaymospowers." + id + ".part_" + n;
			if (!Language.getInstance().has(key)) {
				return;
			}
			builder.accept(Component.translatable(key).withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
