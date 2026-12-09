package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/** Glow Nanites: put a patch of them on any face of a block (see GlowNanitesBlock). */
public class GlowNanitesItem extends BlockItem {
	public GlowNanitesItem(final Block block, final Properties properties) {
		super(block, properties);
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("glow_nanites_item.a_patch_of_glowing_nanites", "A patch of glowing nanites for any wall,").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("glow_nanites_item.floor_or_ceiling_a_cool", "floor or ceiling: a cool white light, as").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("glow_nanites_item.bright_as_light_gets_underwater", "bright as light gets, underwater too.").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("glow_nanites_item.right_click_one_with_an", "Right-click one with an empty hand to dim it.").withStyle(ChatFormatting.DARK_GRAY));
	}
}
