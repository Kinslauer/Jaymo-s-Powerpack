package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/**
 * The art keys ({@link ArtKeys}; the arrow keys up, down and right, on every keyboard, rebindable, under their own
 * heading): Soul, Wild and Sun (the Claw key, left, is gone: a vampire's claw moves are on the skill bar). Each key's
 * press and release go to the server, which reads the gesture (as the Rot key's is read). Sent only with no screen open; the
 * server ignores a key whose arts are not the player's.
 */
public final class ArtKeysClient {
	private static final String[] NAMES = {"art_soul", "art_claw", "art_wild", "art_sun"};
	private static final int[] DEFAULTS = {InputConstants.KEY_UP, InputConstants.KEY_LEFT, InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT};
	private static final KeyMapping[] KEYS = new KeyMapping[ArtKeys.ARTS];
	private static final boolean[] DOWN = new boolean[ArtKeys.ARTS];

	/** The art keys there are, for the Skill Bar page to show and rebind. */
	public static java.util.List<KeyMapping> keys() {
		return java.util.Arrays.stream(KEYS).filter(java.util.Objects::nonNull).toList();
	}

	private ArtKeysClient() {
	}

	static void register() {
		KeyMapping.Category category = KeyMapping.Category.register(JaymosKingdoms.id("arts"));
		for (int i = 0; i < ArtKeys.ARTS; i++) {
			if (i != ArtKeys.CLAW) {
				KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms." + NAMES[i], DEFAULTS[i], category));
			}
		}
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			for (int i = 0; i < ArtKeys.ARTS; i++) {
				if (i == ArtKeys.CLAW) {
					continue;
				}
				boolean now = KEYS[i].isDown() && minecraft.player != null && minecraft.gui.screen() == null;
				if (now != DOWN[i]) {
					DOWN[i] = now;
					if (minecraft.player != null) {
						ClientPlayNetworking.send(new ArtKeys.Key(i, now));
					}
				}
			}
		});
	}
}
