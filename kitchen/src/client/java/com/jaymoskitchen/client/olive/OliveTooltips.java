package com.jaymoskitchen.client.olive;

import com.jaymoskitchen.olive.AmphoraEntity;
import com.jaymoskitchen.olive.Olives;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** A marinated food says so; an amphora says what it holds and whether it is sealed (k7). */
public final class OliveTooltips {
	private OliveTooltips() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (Boolean.TRUE.equals(stack.get(Olives.MARINATED))) {
				lines.add(Component.translatable("tooltip.jaymoskitchen.marinated").withStyle(ChatFormatting.GOLD));
			}
			if (!stack.is(Olives.AMPHORA_ITEM)) {
				return;
			}
			AmphoraEntity.Contents c = stack.getOrDefault(Olives.AMPHORA_CONTENTS, AmphoraEntity.Contents.EMPTY);
			if (c.held().isEmpty()) {
				lines.add(Component.translatable("message.jaymoskitchen.amphora.empty").withStyle(ChatFormatting.GRAY));
			} else if (c.held().is(Olives.OLIVE)) {
				lines.add(Component.translatable("message.jaymoskitchen.amphora.olives", c.held().getCount(), AmphoraEntity.OLIVES_MOST)
					.withStyle(ChatFormatting.GRAY));
			} else {
				lines.add(Component.translatable("message.jaymoskitchen.amphora.servings", c.held().getCount(), AmphoraEntity.SERVINGS,
					c.held().getHoverName()).withStyle(ChatFormatting.GRAY));
			}
			if (c.sealed()) {
				lines.add(Component.translatable("tooltip.jaymoskitchen.amphora.sealed").withStyle(ChatFormatting.GOLD));
			}
		});
	}
}
