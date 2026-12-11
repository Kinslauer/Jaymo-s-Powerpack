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
 * opens), it tells it again. The Sit key (] by default): a tap does the ] wheel's last pick (Sit at first, see
 * {@link Sitting}); held a moment, it opens the ] wheel ({@link ActionWheelScreen}). (Andy, 2026-12-10) Both work on the
 * ground and in the air alike: the key no longer swaps falling poses (that's Settings and Sneak now, {@link FreefallDive}).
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

	/** The Sit key (] by default), which opens the ] wheel. */
	static KeyMapping sitKey() {
		return sit;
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
			// (Andy, 2026-12-10) on the ground or in the air alike: falling poses are Sneak's now (FreefallDive), not this key's
			if (minecraft.gui.screen() == null && held < 0) {
				held = 0;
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
