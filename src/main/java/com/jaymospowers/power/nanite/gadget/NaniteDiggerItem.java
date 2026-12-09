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

/** The Nanite Digger, as an item (see NaniteDiggerBlock). */
public class NaniteDiggerItem extends BlockItem {
	public NaniteDiggerItem(final Block block, final Properties properties) {
		super(block, properties);
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("nanite_digger_item.place_it_facing_the_way", "Place it facing the way it should dig.").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_digger_item.fill_it_with_seed_nanites", "Fill it with Seed Nanites: each one digs a").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_digger_item.3_by_3_tunnel_3", "3 by 3 tunnel 3 blocks further (up to 16).").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_digger_item.start_it_with_an_empty", "Start it with an empty hand or redstone.").withStyle(ChatFormatting.DARK_GRAY));
	}
}
