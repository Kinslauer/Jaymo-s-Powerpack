package com.jaymoskingdoms.client;

import com.jaymoskingdoms.world.hunters.HunterSigns;
import com.jaymoskingdoms.world.hunters.HunterStrongSigns;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The Hunter's signs' keys ({@link HunterSigns}): shove, flame, ward, glyph and charm, one key each, under their own heading.
 * They sit on the number pad's keys that nothing else in the pack uses (the pad's 0 to 9 are the speed powers' and the
 * medallion marks); all rebindable. A press is sent only with no screen open and a sign learned; the server works it, or
 * tells a Hunter with no Mage or Warlock that signs want one ({@link HunterSigns#open}).
 * <p>
 * A sign whose strong form is learned ({@link HunterStrongSigns}) is told apart as it's let go, the way the class key tells
 * the Ranger's tap from the senses' hold ({@code HunterWaysClient}): let go before {@link #STRONG_HOLD} ticks it is the plain
 * sign; held that long the strong form is asked for, and letting go after tells the server (a flame stream stops). A sign
 * without a strong form is sent as the key goes down, as before.
 */
public final class HunterSignsClient {
	private static final String[] NAMES = {"sign_shove", "sign_flame", "sign_ward", "sign_glyph", "sign_charm"};
	private static final int[] DEFAULTS = {InputConstants.KEY_ADD, InputConstants.KEY_MULTIPLY, InputConstants.KEY_NUMPADENTER,
		InputConstants.KEY_NUMPADEQUALS, InputConstants.KEY_NUMPADCOMMA};
	private static final KeyMapping[] KEYS = new KeyMapping[NAMES.length];
	/** How long a sign's key is held (ticks) before it is the strong form, not a tap. */
	static final int STRONG_HOLD = 6;
	/** Each sign's key held for a strong form: the ticks so far; -1 when not. */
	private static final int[] held = {-1, -1, -1, -1, -1};
	/** The signs' key heading; 26.3 throws if a heading is registered twice, so the Hunter's swap key shares it. */
	private static KeyMapping.Category category;

	private HunterSignsClient() {
	}

	/** The signs' key heading, registered the first time it's asked for. */
	static KeyMapping.Category category() {
		if (category == null) {
			category = KeyMapping.Category.register(JaymosKingdoms.id("hunter_signs"));
		}
		return category;
	}

	static void register() {
		KeyMapping.Category category = category();
		for (int i = 0; i < NAMES.length; i++) {
			KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms." + NAMES[i], DEFAULTS[i], category));
		}
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			for (int i = 0; i < KEYS.length; i++) {
				while (KEYS[i].consumeClick()) {
					if (held[i] >= 0 || minecraft.player == null || minecraft.gui.screen() != null
						|| !HunterSigns.knows(minecraft.player, i) && !HunterSigns.learned(minecraft.player, i)) {
						// (a key held down clicks again and again)
						continue;
					}
					if (HunterStrongSigns.learned(minecraft.player, i) || minecraft.player.isCreative()) {
						held[i] = 0;
					} else {
						ClientPlayNetworking.send(new HunterSigns.Sign(i));
					}
				}
				hold(minecraft, i);
			}
		});
	}

	/** A sign's key held for its strong form: let go early it is the plain sign; held {@link #STRONG_HOLD} it is the strong form. */
	private static void hold(Minecraft minecraft, int which) {
		if (held[which] < 0) {
			return;
		}
		boolean connected = minecraft.getConnection() != null;
		if (minecraft.player == null || minecraft.gui.screen() != null || !connected || !KEYS[which].isDown()) {
			if (connected && held[which] >= STRONG_HOLD) {
				ClientPlayNetworking.send(new HunterStrongSigns.Strong(which, false));
			} else if (connected && minecraft.player != null && minecraft.gui.screen() == null) {
				ClientPlayNetworking.send(new HunterSigns.Sign(which));
			}
			held[which] = -1;
		} else if (held[which] < STRONG_HOLD && ++held[which] >= STRONG_HOLD) {
			// it stays at the full count until the key is let go, so the hold isn't followed by a tap
			ClientPlayNetworking.send(new HunterStrongSigns.Strong(which, true));
		}
	}
}
