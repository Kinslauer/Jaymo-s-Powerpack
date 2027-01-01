package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.Absorption;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.Hemomancy;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.WayOfForce;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/**
 * A Monk's Way of Force on this client (RPG classes patch 4; {@link WayOfForce} on the server):
 * <ul>
 * <li><b>The force bar</b>: a thin upright bar beside the hotbar, as the Brute's rage bar ({@link BruteRageHud}) is drawn, pale
 * gold as it fills, a shimmering near-white when full, its frame stone-grey while Stone Fists holds. Hidden while empty. It
 * takes the right of the hotbar (where the rage bar and a Sorcerer's reserve sit) unless the player's other class has that side,
 * then the left (where a Warlord's composure and a Hunter's adrenaline pips sit); a player is two classes at most, so one side is
 * always free.</li>
 * <li><b>The held key</b>: for Hundred Fists, whether the Monk's class key (J, or the second class's key for a Monk taken second)
 * is down, sent to the server as it changes ({@link WayOfForce.Hold}). Only for a Monk who has learned it.</li>
 * </ul>
 */
public final class WayOfForceClient {
	/** The bar's size and gap from the hotbar (gui pixels). */
	static final int WIDTH = 3, HEIGHT = 20, GAP = 3;
	/** The frame: plain, and stone-grey in Stone Fists. */
	static final int FRAME = HudStyle.PLATE, STONE_FRAME = 0xFF8A8A84;

	/** The hold last sent. */
	private static boolean sent;

	private WayOfForceClient() {
	}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, JaymosKingdoms.id("monk_force"), WayOfForceClient::draw);
		ClientTickEvents.END_CLIENT_TICK.register(WayOfForceClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer self = minecraft.player;
		KeyMapping key = null;
		if (self != null && WayOfForce.has(self, WayOfForce.HUNDRED_FISTS)) {
			key = Classes.classOf(self) == Classes.PlayerClass.MONK ? ClassKeys.classKey()
				: Classes.second(self) == Classes.PlayerClass.MONK ? ClassKeys.secondKey() : null;
		}
		boolean down = key != null && key.isDown() && minecraft.gui.screen() == null;
		if (down != sent && minecraft.getConnection() != null) {
			sent = down;
			ClientPlayNetworking.send(new WayOfForce.Hold(down));
		} else if (minecraft.getConnection() == null) {
			sent = false;
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer self = minecraft.player;
		if (self == null || self.isSpectator() || !Classes.is(self, Classes.PlayerClass.MONK)) {
			return;
		}
		float fill = WayOfForce.gauge(self);
		if (fill <= 0.0F) {
			return;
		}
		boolean rightTaken = Classes.is(self, Classes.PlayerClass.BRUTE) || Hemomancy.bloodMage(self) || Absorption.absorber(self);
		int x = rightTaken ? graphics.guiWidth() / 2 - 91 - GAP - WIDTH : graphics.guiWidth() / 2 + 91 + GAP, bottom = graphics.guiHeight() - 1;
		int top = bottom - HEIGHT;
		graphics.fill(x - 1, top - 1, x + WIDTH + 1, bottom + 1, WayOfForce.stone(self) ? STONE_FRAME : FRAME);
		int filled = Math.max(1, Math.round(HEIGHT * Math.min(1.0F, fill)));
		int colour;
		if (fill >= 0.999F) {
			float glint = 0.85F + 0.15F * Mth.sin((self.tickCount + delta.getGameTimeDeltaPartialTick(false)) * 0.5F);
			colour = ARGB.color(255, Math.round(ARGB.red(WayOfForce.LIGHT) * glint), Math.round(ARGB.green(WayOfForce.LIGHT) * glint),
				Math.round(ARGB.blue(WayOfForce.LIGHT) * glint));
		} else {
			float b = 0.6F + 0.4F * fill;
			colour = ARGB.color(255, Math.round(ARGB.red(WayOfForce.COLOUR) * b), Math.round(ARGB.green(WayOfForce.COLOUR) * b),
				Math.round(ARGB.blue(WayOfForce.COLOUR) * b));
		}
		graphics.fill(x, bottom - filled, x + WIDTH, bottom, colour);
	}
}
