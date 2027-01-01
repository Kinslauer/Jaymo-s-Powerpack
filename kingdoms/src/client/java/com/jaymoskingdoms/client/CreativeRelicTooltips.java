package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.gear.Relics;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * (Andy, 2026-12-18: "when in creative all baubles should unlock without the req", and his pick that an unknown thing shows
 * what it does there) A found relic not yet known keeps its "unknown" name and lore, which are written on the item; in
 * creative its tooltip adds what it does under them ({@link Relics#unknownLines}), without making it known.
 */
final class CreativeRelicTooltips {
	private CreativeRelicTooltips() {
	}

	static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			LocalPlayer me = Minecraft.getInstance().player;
			if (me == null || !me.isCreative() || stack.isEmpty()) {
				return;
			}
			lines.addAll(Relics.unknownLines(stack));
		});
	}
}
