package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.gear.WeaponDeeds;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * A weapon's tally in its tooltip ({@link WeaponDeeds}): what it has done, its stain, polish or notches, and a relic's
 * three carvings (plain to one who has read them in the old tongue) and the virtues woken.
 */
final class WeaponDeedsTooltips {
	private WeaponDeedsTooltips() {
	}

	static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			WeaponDeeds.Tally t = WeaponDeeds.tally(stack);
			if (t == null) {
				return;
			}
			List<Component> counts = new ArrayList<>();
			for (String kind : WeaponDeeds.KINDS_SHOWN) {
				int n = t.count(kind);
				if (n > 0) {
					counts.add(Component.translatable("tooltip.jaymoskingdoms.deeds." + kind, n)
						.withStyle(kind.equals("innocents") ? ChatFormatting.DARK_RED : ChatFormatting.GRAY));
				}
			}
			if (!counts.isEmpty()) {
				MutableComponent joined = Component.empty();
				for (int i = 0; i < counts.size(); i++) {
					if (i > 0) {
						joined.append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY));
					}
					joined.append(counts.get(i));
				}
				lines.add(Component.translatable("tooltip.jaymoskingdoms.deeds.tally", joined).withStyle(ChatFormatting.DARK_GRAY));
			}
			if (WeaponDeeds.stained(t)) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.deeds.stain").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
			} else if (WeaponDeeds.polished(t)) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.deeds.polish").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
			}
			int notches = t.count("captains");
			if (notches > 0) {
				lines.add(Component.translatable(notches == 1 ? "tooltip.jaymoskingdoms.deeds.notch" : "tooltip.jaymoskingdoms.deeds.notches", notches)
					.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			}
			String viewer = Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.getStringUUID();
			for (int i = 0; i < t.virtues().size(); i++) {
				String woken = WeaponDeeds.woken(t, i);
				if (woken != null) {
					lines.add(Component.translatable("tooltip.jaymoskingdoms.deeds.woken", Component.translatable("deeds.jaymoskingdoms.virtue." + woken),
						Component.translatable("deeds.jaymoskingdoms.virtue." + woken + ".desc")).withStyle(ChatFormatting.GOLD));
				} else {
					lines.add(WeaponDeeds.carving(t, i, viewer));
				}
			}
		});
	}
}
