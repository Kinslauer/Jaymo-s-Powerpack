package com.jaymoskitchen.mythos;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import java.util.function.Consumer;

/**
 * Wine: gives a short boldness against being overcome.
 *
 * <p>The boldness effect ({@link BoldnessEffect}) lasts about 10 seconds and is
 * a beneficial effect, shown as a golden glow.
 */
public class WineItem extends Item {

	/** How long the boldness lasts (ticks). */
	public static final int BOLDNESS_DURATION = 200; // 10 seconds

	public WineItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context,
		net.minecraft.world.item.component.TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymoskitchen.wine.boldness")
			.withStyle(ChatFormatting.GRAY));
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
