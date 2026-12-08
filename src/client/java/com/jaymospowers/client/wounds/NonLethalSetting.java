package com.jaymospowers.client.wounds;

import com.jaymospowers.core.wounds.Knockout;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/**
 * Client-side helper for the character menu's non-lethal knockout toggle ({@link Knockout#NON_LETHAL}), styled like
 * Kingdoms' {@code DarkvisionSetting}. Also reached by reflection from Kingdoms' Attributes tab.
 */
public final class NonLethalSetting {
	private NonLethalSetting() {
	}

	/** Whether non-lethal blunt knockouts are currently switched on for the local player. */
	public static boolean on() {
		Player player = Minecraft.getInstance().player;
		return player != null && Knockout.isNonLethal(player);
	}

	/** Flip non-lethal mode: updates local state immediately and tells the server. */
	public static void flip() {
		Player player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		if (Knockout.isNonLethal(player)) {
			player.removeAttached(Knockout.NON_LETHAL);
		} else {
			player.setAttached(Knockout.NON_LETHAL, true);
		}
		ClientPlayNetworking.send(new Knockout.Toggle());
	}

	/** Button label for the current state. */
	public static Component label() {
		return Component.translatable(on() ? "gui.jaymospowers.knockout.on" : "gui.jaymospowers.knockout.off");
	}

	/** Tooltip explaining the toggle. */
	public static Component tip() {
		return Component.translatable("gui.jaymospowers.knockout.tip");
	}

	/** Updates {@code button}'s label and tooltip to match the current state. */
	public static void refresh(Button button) {
		button.setMessage(label());
		button.setTooltip(Tooltip.create(tip()));
	}
}
