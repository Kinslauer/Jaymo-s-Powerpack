package com.jaymospowers.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.world.phys.HitResult;

/**
 * The keys that struggle against a hold (a grapple, an execution, webbing, being carried): a fresh press of jump, sneak or
 * any walk key, or a swing at nothing (a swing that lands on someone is a blow, not a struggle). Read at the start of each
 * client tick, so every hold's own client code sees the same press that tick; the server still counts heaves at its own pace.
 */
public final class StruggleKeys {
	private static final boolean[] WAS = new boolean[7];
	private static boolean pressed;

	private StruggleKeys() {
	}

	public static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(StruggleKeys::tick);
	}

	/** Whether a struggle key was freshly pressed this tick (never while a screen is open). */
	public static boolean pressed() {
		return pressed;
	}

	private static void tick(Minecraft minecraft) {
		Options options = minecraft.options;
		KeyMapping[] keys = {options.keyJump, options.keyShift, options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyAttack};
		boolean open = minecraft.gui.screen() != null;
		boolean fresh = false;
		for (int i = 0; i < keys.length; i++) {
			// (a swing at nothing still struggles while HandsOff keeps it from swinging: read as it is)
			boolean down = (keys[i] == options.keyAttack ? HandsOff.raw(keys[i]) : keys[i].isDown()) && !open;
			if (down && !WAS[i]) {
				boolean blow = keys[i] == options.keyAttack && minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY;
				fresh |= !blow;
			}
			WAS[i] = down;
		}
		pressed = fresh && minecraft.player != null;
	}
}
