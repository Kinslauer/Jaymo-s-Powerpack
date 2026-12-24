package com.jaymospowers.client.tinkering.smithing;

import com.jaymospowers.tinkering.smithing.Edges;
import com.jaymospowers.tinkering.smithing.Provenance;
import com.jaymospowers.tinkering.smithing.Wear;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** (Smithing) The maker's mark and the "Broken" line on tooltips. */
final class WiderSmithingClient {
	private WiderSmithingClient() {
	}

	static void init() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (lines.isEmpty()) {
				return;
			}
			if (Wear.broken(stack) || com.jaymospowers.core.ArmourWear.broken(stack)) {
				lines.add(1, Component.translatable("tooltip.jaymospowers.broken").withStyle(ChatFormatting.RED));
			}
			// (0.18.56) a Cold or Hot Edge from a quench
			String edge = stack.get(Edges.EDGE);
			if (edge != null) {
				String key = "trait.jaymospowers." + edge + "_edge";
				ChatFormatting colour = Edges.COLD.equals(edge) ? ChatFormatting.AQUA : ChatFormatting.GOLD;
				lines.add(Minecraft.getInstance().hasShiftDown() ? Component.translatable("tooltip.jaymospowers.tinkering.trait", Component.translatable(key),
					Component.translatable(key + ".desc").withStyle(ChatFormatting.DARK_GRAY)).withStyle(colour) : Component.translatable(key).withStyle(colour));
			}
			// (medieval picks) forged of a realm steel
			String realm = stack.get(com.jaymospowers.tinkering.smithing.RealmSteels.REALM_STEEL);
			if (realm != null) {
				lines.add(Component.translatable("molten.jaymospowers." + realm).withStyle(ChatFormatting.DARK_AQUA));
			}
			String maker = stack.get(Provenance.FORGED_BY);
			if (maker != null) {
				lines.add(Component.translatable("tooltip.jaymospowers.forged_by", maker).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			}
		});
	}
}
