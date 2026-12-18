package com.jaymospowers.client.baubles;

import com.jaymospowers.baubles.Bonds;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The tooltip lines for bonding: whether a strong thing is bonded to you, a curse once it has shown, an unknown nature. */
public final class BondsClient {
	private BondsClient() {
	}

	public static void init() {
		// tooltips have no player of their own: the one looking is ours (creative shows unknown things' powers)
		Bonds.viewer = () -> Minecraft.getInstance().player;
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (!Bonds.needs(stack)) {
				return;
			}
			Player player = Minecraft.getInstance().player;
			if (player == null) {
				return;
			}
			if (Bonds.bonded(player, stack)) {
				lines.add(Component.translatable("tooltip.jaymospowers.bonded", Bonds.bonds(player).size(), Bonds.MOST).withStyle(ChatFormatting.LIGHT_PURPLE));
			} else if (player.isCreative()) {
				lines.add(Component.translatable("tooltip.jaymospowers.creative_unbonded").withStyle(ChatFormatting.DARK_GRAY));
			} else {
				lines.add(Component.translatable("tooltip.jaymospowers.unbonded").withStyle(ChatFormatting.DARK_GRAY));
			}
			addCurse(player, stack, lines);
		});
	}

	/** A curse's line once it has shown itself; in creative always, since it works there unbonded (to be tried). */
	private static void addCurse(Player player, ItemStack stack, java.util.List<Component> lines) {
		String curse = Bonds.curse(stack);
		if (curse != null && (player.isCreative() || Bonds.curseShown(stack) && (Bonds.has(stack, Bonds.BOND) || Bonds.has(stack, Bonds.KNOWN)))) {
			lines.add(Component.translatable("tooltip.jaymospowers.curse." + curse).withStyle(ChatFormatting.DARK_RED));
		}
	}
}
