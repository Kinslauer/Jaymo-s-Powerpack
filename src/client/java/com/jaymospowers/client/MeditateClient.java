package com.jaymospowers.client;

import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Sitting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The Meditate key (I by default; shown as Shadowbox since Motion patch 0): held, it tells the server; let go (or a screen
 * opens), it tells it again. (0.19.67) The Sit key (] by default): each press tells the server (see {@link Sitting}); in
 * midair, falling, it asks for the next falling pose instead (see {@link FreefallPose#fallKeyShown}). (2026-12-01) Held a
 * moment on the ground, it opens the ] wheel ({@link ActionWheelScreen}): the heritage ability, and emotes.
 */
final class MeditateClient {
	private static KeyMapping key;
	private static KeyMapping sit;
	private static boolean wasDown;
	/** (Andy, 2026-12-01) Held this long (ticks), ] opens the wheel ({@link ActionWheelScreen}); let go sooner, it does the last pick. */
	private static final int WHEEL_HOLD = 6;
	/** How long ] has been held since a press on the ground (ticks), or -1 when it isn't. */
	private static int held = -1;

	private MeditateClient() {
	}

	static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.meditate", InputConstants.KEY_I, JaymosPowersClient.CATEGORY));
		sit = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.sit", InputConstants.KEY_RBRACKET, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(MeditateClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.player == null || minecraft.getConnection() == null) {
			wasDown = false;
			held = -1;
			while (sit.consumeClick()) {
				// nothing to sit in
			}
			return;
		}
		while (sit.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				int shown = FreefallPose.fallKeyShown(minecraft.player);
				if (shown >= -1) {
					ClientPlayNetworking.send(new Sitting.FallKey(shown));
					held = -1;
				} else if (held < 0) {
					held = 0;
				}
			}
		}
		if (held >= 0) {
			if (minecraft.gui.screen() != null) {
				held = -1;
			} else if (sit.isDown()) {
				// held: the ] wheel
				if (++held >= WHEEL_HOLD) {
					held = -1;
					ActionWheelScreen.open(sit);
				}
			} else {
				// a tap: whatever was last picked on the wheel (Sit, or change how you sit, until something else is)
				held = -1;
				ActionWheelScreen.tap(minecraft.player);
			}
		}
		boolean down = key.isDown() && minecraft.gui.screen() == null;
		if (down != wasDown) {
			wasDown = down;
			ClientPlayNetworking.send(new Meditate.Key(down));
		}
	}
}
