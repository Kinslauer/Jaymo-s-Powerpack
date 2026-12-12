package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Nets;
import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.client.hud.HudZones;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.HitResult;

/**
 * Struggling out of a net ({@link Nets}): while the server says the player is in one ({@link Nets#TORN}), every fresh press
 * of jump, sneak or a walk key, and every swing at nothing (a swing that lands on someone is only a weak blow), sends a
 * heave. The server counts at most one each {@link Nets#HEAVE_GAP} ticks. A small bar in the focus band shows how far the
 * net is torn.
 */
public final class NetStruggleClient {
	private static final int BAR_W = 120, BAR_H = 5;
	/** Which of the struggle keys were down last tick (so only a fresh press heaves). */
	private static boolean[] was = new boolean[0];

	private NetStruggleClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(NetStruggleClient::tick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("net_struggle"), NetStruggleClient::hud);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || player.getAttached(Nets.TORN) == null) {
			was = new boolean[0];
			return;
		}
		Options options = minecraft.options;
		KeyMapping[] keys = {options.keyJump, options.keyShift, options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyAttack};
		boolean fresh = false;
		boolean[] now = new boolean[keys.length];
		for (int i = 0; i < keys.length; i++) {
			now[i] = keys[i].isDown() && minecraft.screen == null;
			boolean before = i < was.length && was[i];
			if (now[i] && !before) {
				// (a swing only heaves when it isn't landing on someone)
				boolean blow = keys[i] == options.keyAttack && minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY;
				fresh |= !blow;
			}
		}
		was = now;
		if (fresh) {
			ClientPlayNetworking.send(new Nets.Heave());
		}
	}

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		Integer torn = minecraft.player == null ? null : minecraft.player.getAttached(Nets.TORN);
		if (torn == null) {
			return;
		}
		// focus band, beside the seizure's struggle bar if both ever show: the text on top, the bar under it
		int[] at = HudZones.place(HudZones.FOCUS, "jaymoskingdoms:net_struggle", 10, BAR_W + 2, 11 + BAR_H + 2);
		if (at == null) {
			return;
		}
		int x = at[0] + 1;
		int y = at[1] + 11 + 1;
		int fill = Math.round(BAR_W * Math.min(100, Math.max(0, torn)) / 100.0F);
		graphics.fill(x - 1, y - 1, x + BAR_W + 1, y + BAR_H + 1, HudStyle.PLATE);
		graphics.fill(x, y, x + fill, y + BAR_H, 0xFFC8A060);
		graphics.centeredText(minecraft.font, Component.translatable("hud.jaymoskingdoms.net.struggle"), at[0] + (BAR_W + 2) / 2, y - 11, 0xFFE0D0D0);
	}
}
