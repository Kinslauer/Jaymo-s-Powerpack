package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/**
 * The Arsenal's stance keys ({@link ArsenalLeaning}), rebindable: right arrow Close, left Far, up Footwork, down Guard.
 * Only an Arsenal's presses go to the server. The arrows are also Kingdoms' art keys and quick orders; the game lets one
 * key work several bindings, and each of those does nothing without its arts or followers.
 */
final class ArsenalStanceKeys {
	private static final String[] NAMES = {"stance_close", "stance_far", "stance_footwork", "stance_guard"};
	private static final int[] DEFAULTS = {InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT, InputConstants.KEY_UP, InputConstants.KEY_DOWN};
	private static final KeyMapping[] KEYS = new KeyMapping[ArsenalLeaning.COUNT];
	/** What we last told the server of the guard key for the rift arms. */
	private static boolean guardSent;

	private ArsenalStanceKeys() {
	}

	static void init() {
		for (int i = 0; i < KEYS.length; i++) {
			KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.arsenal_" + NAMES[i], DEFAULTS[i], JaymosPowersClient.CATEGORY));
		}
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			// the Guard stance's rift arms ride the guard key (F)
			boolean guard = minecraft.player != null && minecraft.gui.screen() == null && com.jaymospowers.power.arsenal.ArsenalGuard.owns(minecraft.player)
				&& com.jaymospowers.client.combat.GuardKeyClient.down();
			if (guard != guardSent && ClientPlayNetworking.canSend(com.jaymospowers.power.arsenal.ArsenalGuard.Hold.TYPE)) {
				guardSent = guard;
				ClientPlayNetworking.send(new com.jaymospowers.power.arsenal.ArsenalGuard.Hold(guard));
			}
			for (int i = 0; i < KEYS.length; i++) {
				while (KEYS[i].consumeClick()) {
					if (minecraft.player != null && minecraft.gui.screen() == null && Powers.has(minecraft.player, ArsenalPower.INSTANCE)
						&& ArsenalLeaning.of(minecraft.player) != i && ClientPlayNetworking.canSend(ArsenalLeaning.Pick.TYPE)) {
						ClientPlayNetworking.send(new ArsenalLeaning.Pick(i));
					}
				}
			}
		});
	}
}
