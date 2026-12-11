package com.jaymoskitchen.pw.fishing;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A wet fisher's scrap: a torn note from a crate or a shipwreck's chest that hints at where one rare fish bites
 * ({@link FishTackle#HINT}). In Powers it's read into the Fisher's Journal; Kitchen has no journal (Andy's Vanilla+ pick
 * c8), so the hint is read on the scrap itself, in its tooltip.
 */
public final class TornNote extends Item {
	/** A tooltip line is cut at about this many letters. */
	static final int WRAP = 40;

	TornNote(Item.Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		String hint = stack.get(FishTackle.HINT);
		if (hint != null && FishTackle.HINTS.contains(hint)) {
			// (wrapped by hand: a tooltip line doesn't wrap)
			String text = net.minecraft.locale.Language.getInstance().getOrDefault("gui.jaymoskitchen.journal.hint." + hint);
			StringBuilder line = new StringBuilder();
			for (String word : text.split(" ")) {
				if (line.length() > 0 && line.length() + word.length() > WRAP) {
					builder.accept(Component.literal(line.toString()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
					line.setLength(0);
				}
				line.append(line.length() > 0 ? " " : "").append(word);
			}
			if (line.length() > 0) {
				builder.accept(Component.literal(line.toString()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			}
		}
	}
}
