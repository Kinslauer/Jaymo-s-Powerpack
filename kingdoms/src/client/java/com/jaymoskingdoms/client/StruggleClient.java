package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.combat.Struggles;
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
 * Struggling free ({@link Struggles}): while the server shows the player a struggle bar ({@link Struggles#BAR}), or keeps a
 * hold of its own open to heaves ({@link Struggles#HEAVING}: a pin, a rope, fangs), every fresh
 * press of jump, sneak or a walk key, and every swing at nothing (a swing that lands on someone is only a weak blow), sends a
 * heave. The server counts at most one each {@link Struggles#GAP} ticks. The bar sits in the focus band.
 * <p>
 * Andy's accessibility pick i1 (2026-12-19): a struggle key held down heaves again each {@link #HOLD_EVERY} ticks, a
 * middling pace, so nobody has to hammer a key. Nothing new is said on screen.
 */
public final class StruggleClient {
	private static final int BAR_W = 120, BAR_H = 5;
	/** Which of the struggle keys were down last tick (so only a fresh press heaves). */
	private static boolean[] was = new boolean[0];
	/** A struggle key held down heaves again this often (ticks): four a second. */
	static final int HOLD_EVERY = 5;
	/** Ticks a struggle key has been held since the last heave (0: none held). */
	private static int heldFor;

	private StruggleClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(StruggleClient::tick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("struggle_bar"), StruggleClient::hud);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		Long heaving = player == null ? null : player.getAttached(Struggles.HEAVING);
		if (player == null || player.getAttached(Struggles.BAR) == null && (heaving == null || heaving <= player.level().getGameTime())) {
			was = new boolean[0];
			heldFor = 0;
			return;
		}
		Options options = minecraft.options;
		KeyMapping[] keys = {options.keyJump, options.keyShift, options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyAttack};
		boolean fresh = false, held = false;
		boolean[] now = new boolean[keys.length];
		for (int i = 0; i < keys.length; i++) {
			now[i] = keys[i].isDown() && minecraft.gui.screen() == null;
			boolean before = i < was.length && was[i];
			if (now[i] && !before) {
				// (a swing only heaves when it isn't landing on someone)
				boolean blow = keys[i] == options.keyAttack && minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY;
				fresh |= !blow;
			}
			held |= now[i] && !(keys[i] == options.keyAttack && minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY);
		}
		was = now;
		if (fresh) {
			heldFor = 1;
		} else if (held && heldFor > 0) {
			if (++heldFor > HOLD_EVERY) {
				heldFor = 1;
				fresh = true;
			}
		} else {
			heldFor = 0;
		}
		if (fresh) {
			ClientPlayNetworking.send(new Struggles.Heave());
		}
	}

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		Struggles.Bar bar = minecraft.player == null ? null : minecraft.player.getAttached(Struggles.BAR);
		if (bar == null) {
			return;
		}
		// focus band, beside the seizure's struggle bar if both ever show: the text on top, the bar under it
		int[] at = HudZones.place(HudZones.FOCUS, "jaymoskingdoms:struggle_bar", 10, BAR_W + 2, 11 + BAR_H + 2);
		if (at == null) {
			return;
		}
		int x = at[0] + 1;
		int y = at[1] + 11 + 1;
		int fill = Math.round(BAR_W * Math.min(100, Math.max(0, bar.torn())) / 100.0F);
		graphics.fill(x - 1, y - 1, x + BAR_W + 1, y + BAR_H + 1, HudStyle.PLATE);
		graphics.fill(x, y, x + fill, y + BAR_H, 0xFFC8A060);
		graphics.centeredText(minecraft.font, Component.translatable(bar.what().key()), at[0] + (BAR_W + 2) / 2, y - 11, 0xFFE0D0D0);
	}
}
