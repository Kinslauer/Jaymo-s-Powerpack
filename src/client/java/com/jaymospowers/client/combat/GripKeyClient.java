package com.jaymospowers.client.combat;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.KeyClashes;
import com.jaymospowers.combat.WeaponKind;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The Grip switch on a key of its own (Andy, 2026-12-17: "it should be on both Y and the ] wheel"; his card's pick: Y with a
 * weapon in hand). The ] wheel's Grip slot still works. With a weapon in hand Y switches the grip ({@code combat.Grip});
 * with none it does nothing, and the Z Fighter's technique wheel, also on Y, opens as before ({@link #takes}). Any other key
 * that works for you on the same key keeps its press: the switch gives way, and the key clash window offers to move one.
 */
public final class GripKeyClient {
	private static KeyMapping key;

	private GripKeyClient() {
	}

	public static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.grip", InputConstants.KEY_Y, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			boolean pressed = false;
			while (key.consumeClick()) {
				pressed = true;
			}
			LocalPlayer player = minecraft.player;
			if (pressed && player != null && minecraft.gui.screen() == null && !player.isSpectator() && armed(player)
				&& KeyClashes.alsoOn(minecraft, player, KeyMappingHelper.getBoundKeyOf(key), key).isEmpty()) {
				ClientPlayNetworking.send(new com.jaymospowers.combat.Grip.Switch());
			}
		});
	}

	/** A weapon in hand whose grip can change: anything our weapon kinds know but bare fists. */
	static boolean armed(Player player) {
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		return kind != null && kind != WeaponKind.FIST;
	}

	/**
	 * Whether the grip switch takes a press of {@code other} (a key that gives way to it, the Z Fighter's wheel): bound to
	 * the same key, with a weapon in hand.
	 */
	public static boolean takes(Player player, KeyMapping other) {
		return key != null && !key.isUnbound() && armed(player)
			&& KeyMappingHelper.getBoundKeyOf(key).equals(KeyMappingHelper.getBoundKeyOf(other));
	}
}
