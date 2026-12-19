package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.core.Meditate;
import com.jaymoskitchen.pw.core.Sitting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The ] key, as in Jaymo's Powers: a tap does whatever was picked last on the ] wheel (Sit at first, see {@link Sitting});
 * held a moment, it opens the wheel ({@link ActionWheelScreen}). The Shadowbox key (I, Powers' Meditate key): held, it
 * tells the server; let go (or a screen opens), it tells it again ({@link Meditate.Shadow}). Powers' falling poses on ]
 * are left out of Kitchen.
 */
public final class MeditateClient {
	private static KeyMapping sit;
	private static KeyMapping shadow;
	private static boolean wasDown;
	/** (Andy, 2026-12-01) Held this long (ticks), ] opens the wheel ({@link ActionWheelScreen}); let go sooner, it does the last pick. */
	private static final int WHEEL_HOLD = 6;
	/** How long ] has been held since a press on the ground (ticks), or -1 when it isn't. */
	private static int held = -1;

	private MeditateClient() {
	}

	public static void init() {
		shadow = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskitchen.shadowbox", InputConstants.KEY_I, JaymosPowersClient.CATEGORY));
		sit = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskitchen.sit", InputConstants.KEY_RBRACKET, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(MeditateClient::tick);
		// the ] wheel held or tapped open (Andy's accessibility picks, 2026-12-19)
		WheelMode.init();
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.player == null || minecraft.getConnection() == null) {
			held = -1;
			wasDown = false;
			while (sit.consumeClick()) {
				// nothing to sit in
			}
			return;
		}
		while (sit.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				if (held < 0) {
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
		boolean down = shadow.isDown() && minecraft.gui.screen() == null;
		if (down != wasDown) {
			wasDown = down;
			ClientPlayNetworking.send(new Meditate.Shadow(down ? Meditate.Shadow.DOWN : Meditate.Shadow.UP));
		}
	}
}
