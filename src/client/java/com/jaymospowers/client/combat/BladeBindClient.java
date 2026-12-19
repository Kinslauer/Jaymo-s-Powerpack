package com.jaymospowers.client.combat;

import com.jaymospowers.combat.BladeBind;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The blade bind on this side ({@link BladeBind}, Andy's Kingdom Come pick m3): while you're bound, every click of attack is a
 * push ({@link BladeBind.Mash}) and not a blow ({@link #mash}), and the action bar shows the tug: your blade's way gold, theirs
 * grey, with "Mash attack" under it. Attack held down pushes too, one each {@link com.jaymospowers.core.HeldMash#EVERY} ticks
 * after the click (Andy's accessibility pick i1, 2026-12-19).
 */
public final class BladeBindClient {
	/** Cells either side of the middle in the tug line. */
	private static final int CELLS = 8;
	/** A bind the server forgot to end lets go after this long (ticks). */
	private static final int STALE = 100;

	private static boolean bound;
	private static float lead;
	private static int quiet;
	/** Ticks attack has been held while bound (0: up). */
	private static int heldFor;

	private BladeBindClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(BladeBind.Bound.TYPE, (payload, context) -> {
			bound = payload.on();
			lead = payload.lead();
			quiet = 0;
			Minecraft minecraft = context.client();
			if (minecraft.player != null) {
				minecraft.player.sendOverlayMessage(bound ? tug() : Component.empty());
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (bound && ++quiet > STALE) {
				bound = false;
			}
			// attack held down, bound: a steady push
			if (!bound || minecraft.gui.screen() != null || !com.jaymospowers.client.HandsOff.raw(minecraft.options.keyAttack)) {
				heldFor = 0;
			} else if (++heldFor > com.jaymospowers.core.HeldMash.EVERY) {
				heldFor = 1;
				mash();
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> bound = false);
	}

	/** Whether this player is bound just now. */
	public static boolean bound() {
		return bound;
	}

	/** A click while bound: a push, sent; true when it was one (the click is spent). */
	public static boolean mash() {
		if (!bound) {
			return false;
		}
		if (ClientPlayNetworking.canSend(BladeBind.Mash.TYPE)) {
			ClientPlayNetworking.send(new BladeBind.Mash());
		}
		return true;
	}

	/** The tug: gold cells your way, grey theirs, and what to do. */
	private static Component tug() {
		int mine = Math.round((lead + 1.0F) * 0.5F * CELLS * 2);
		MutableComponent line = Component.translatable("message.jaymospowers.blade_bind.mash").withStyle(ChatFormatting.WHITE).append(" ");
		StringBuilder gold = new StringBuilder();
		StringBuilder grey = new StringBuilder();
		for (int i = 0; i < CELLS * 2; i++) {
			(i < mine ? gold : grey).append('|');
		}
		return line.append(Component.literal(gold.toString()).withStyle(ChatFormatting.GOLD))
			.append(Component.literal(grey.toString()).withStyle(ChatFormatting.DARK_GRAY));
	}
}
