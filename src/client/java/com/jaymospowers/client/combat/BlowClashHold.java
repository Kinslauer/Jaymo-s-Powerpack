package com.jaymospowers.client.combat;

import com.jaymospowers.client.HandsOff;
import com.jaymospowers.core.BlowClash;
import com.jaymospowers.core.HeldMash;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Andy's accessibility pick i1 (2026-12-19): locked in a clash of blows ({@link BlowClash}, seen here by its root on your
 * speed), the attack key held down counts as steady mashes, one each {@link HeldMash#EVERY} ticks after it went down
 * ({@link BlowClash.HeldTap}); a fresh press still counts as a swing does. Nothing new is said on screen.
 */
public final class BlowClashHold {
	/** Ticks the attack key has been held in the clash (0: up). */
	private static int heldFor;

	private BlowClashHold() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(BlowClashHold::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		AttributeInstance speed = player == null ? null : player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null || !speed.hasModifier(BlowClash.SLOW_ID) || minecraft.gui.screen() != null
			|| !HandsOff.raw(minecraft.options.keyAttack)) {
			heldFor = 0;
			return;
		}
		if (++heldFor > HeldMash.EVERY) {
			heldFor = 1;
			if (ClientPlayNetworking.canSend(BlowClash.HeldTap.TYPE)) {
				ClientPlayNetworking.send(new BlowClash.HeldTap());
			}
		}
	}
}
