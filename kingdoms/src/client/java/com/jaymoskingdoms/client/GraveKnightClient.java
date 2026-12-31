package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.GraveArms;
import com.jaymoskingdoms.player.skills.GraveKnight;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * The grave knight on this client (RPG classes patch 6; {@link GraveKnight} and {@link GraveArms} on the server): a blade with a
 * path's runes carved into it says which, in the path's colour, under its name (which the carving leaves as it was).
 */
public final class GraveKnightClient {
	private GraveKnightClient() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			String path = GraveArms.carved(stack);
			if (path == null || !GraveKnight.PATHS.contains(path)) {
				return;
			}
			lines.add(Math.min(1, lines.size()), Component.translatable("tooltip.jaymoskingdoms.grave_carved",
				Component.translatable("grave.jaymoskingdoms.path." + path)).withStyle(Style.EMPTY.withColor(GraveKnight.colour(path)).withItalic(true)));
		});
	}
}
