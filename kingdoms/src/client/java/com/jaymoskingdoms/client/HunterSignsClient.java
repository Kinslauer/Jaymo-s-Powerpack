package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HunterSigns;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/**
 * The Hunter's signs' keys ({@link HunterSigns}): shove, flame, ward, glyph and charm, one key each, under their own heading.
 * They sit on the number pad's keys that nothing else in the pack uses (the pad's 0 to 9 are the speed powers' and the
 * medallion marks); all rebindable. A press is sent only with no screen open and a sign learned; the server works it, or
 * tells a Hunter with no Mage or Warlock that signs want one ({@link HunterSigns#open}).
 */
public final class HunterSignsClient {
	private static final String[] NAMES = {"sign_shove", "sign_flame", "sign_ward", "sign_glyph", "sign_charm"};
	private static final int[] DEFAULTS = {InputConstants.KEY_ADD, InputConstants.KEY_MULTIPLY, InputConstants.KEY_NUMPADENTER,
		InputConstants.KEY_NUMPADEQUALS, InputConstants.KEY_NUMPADCOMMA};
	private static final KeyMapping[] KEYS = new KeyMapping[NAMES.length];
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
					if (minecraft.player != null && minecraft.gui.screen() == null && (HunterSigns.knows(minecraft.player, i) || HunterSigns.learned(minecraft.player, i))) {
						ClientPlayNetworking.send(new HunterSigns.Sign(i));
					}
				}
			}
		});
	}
}
