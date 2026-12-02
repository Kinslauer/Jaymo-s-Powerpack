package com.jaymoskingdoms.titans;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A piece of Titan armour ({@link TitanArmour}): its element, what that element does at one piece and at two or more,
 * its stage and how much resonance it holds toward the next. Ported from Celestial Ascent's {@code TitanArmorItem} and
 * {@code ArmorStages#tooltip} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): here each element is its
 * own item, not a component on one.
 */
public class TitanArmourItem extends Item {
	public final Element element;
	/** 0 helmet, 1 chestplate, 2 leggings, 3 boots ({@link TitanArmour#PIECES}). */
	public final int piece;

	public TitanArmourItem(Item.Properties properties, Element element, int piece) {
		super(properties);
		this.element = element;
		this.piece = piece;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.translatable("tooltip.jaymoskingdoms.titan_armour.element", Component.translatable("element.jaymoskingdoms." + this.element.key))
			.withColor(this.element.color));
		lines.accept(Component.translatable("tooltip.jaymoskingdoms.titan_armour." + this.element.key + ".one").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("tooltip.jaymoskingdoms.titan_armour." + this.element.key + ".two").withStyle(ChatFormatting.GRAY));
		int stage = TitanArmour.stage(stack);
		String roman = stage == 1 ? "I" : stage == 2 ? "II" : "III";
		lines.accept(Component.translatable("tooltip.jaymoskingdoms.titan_armour.stage", roman)
			.withStyle(stage == 3 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA));
		if (stage >= 3) {
			lines.accept(Component.translatable("tooltip.jaymoskingdoms.titan_armour.full").withStyle(ChatFormatting.DARK_PURPLE));
			return;
		}
		int resonance = TitanArmour.resonance(stack), need = stage == 1 ? TitanArmour.STAGE_TWO : TitanArmour.STAGE_THREE;
		int filled = Math.max(0, Math.min(20, Math.round(20.0F * resonance / need)));
		lines.accept(Component.literal(" ").append(Component.literal("|".repeat(filled)).withStyle(ChatFormatting.LIGHT_PURPLE))
			.append(Component.literal("|".repeat(20 - filled)).withStyle(ChatFormatting.DARK_GRAY)).append(" ")
			.append(Component.translatable("tooltip.jaymoskingdoms.titan_armour.resonance", resonance, need).withStyle(ChatFormatting.GRAY)));
	}
}
