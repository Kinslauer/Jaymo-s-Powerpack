package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Company;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.QuickOrders;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The four quick orders' keys ({@link QuickOrders}), rebindable, in the Followers group beside the orders screen's: Go on
 * the Up arrow, Come on the Down arrow, Help on the Left, Wait on the Right. A press sends
 * the order; there's no screen.
 */
public final class QuickOrderKeys {
	private static final KeyMapping[] KEYS = new KeyMapping[4];
	/**
	 * (medieval picks) The formation's keys ({@link Formations}): the next shape, go where you look or at whom, charge. None has
	 * a key to start (Andy's pick 2026-12-17: F8 and F9 are the keys people save clips with, and each clip gave an order).
	 */
	private static final KeyMapping[] FORMATION_KEYS = new KeyMapping[3];
	private static final int[] FORMATION_ORDERS = {Formations.CYCLE, Formations.POINT, Formations.CHARGE};
	/** (village mods rc2_groups) The next group of your company your orders go to ({@link Company}); unbound to start. */
	private static KeyMapping group;

	private QuickOrderKeys() {
	}

	static void register() {
		KeyMapping.Category category = KeyMapping.Category.register(JaymosKingdoms.id("quick_orders"));
		int[] defaults = {InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT};
		for (int kind = QuickOrders.GO; kind <= QuickOrders.HELP; kind++) {
			KEYS[kind] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.quick_" + new String[] {"go", "come", "wait", "help"}[kind],
				defaults[kind], category));
		}
		// (medieval picks) the formation's three: the next shape, go there or at them (where you look), charge. All start with
		// no key: F6 held four things (Andy, 2026-12-02: "Unbind them all"), and F8 and F9 are clip keys (Andy's pick 2026-12-17)
		for (int i = 0; i < FORMATION_KEYS.length; i++) {
			FORMATION_KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.formation_" + new String[] {"shape", "point", "charge"}[i],
				InputConstants.UNKNOWN.getValue(), category));
		}
		ClientLifecycleEvents.CLIENT_STARTED.register(QuickOrderKeys::unbindClipKeysOnce);
		group = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.company_group", InputConstants.UNKNOWN.getValue(), category));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (group.consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null && ClientPlayNetworking.canSend(Company.Pick.TYPE)) {
					ClientPlayNetworking.send(new Company.Pick());
				}
			}
			for (int kind = QuickOrders.GO; kind <= QuickOrders.HELP; kind++) {
				while (KEYS[kind].consumeClick()) {
					if (minecraft.player != null && minecraft.gui.screen() == null && ClientPlayNetworking.canSend(QuickOrders.Give.TYPE)) {
						ClientPlayNetworking.send(new QuickOrders.Give(kind));
					}
				}
			}
			for (int i = 0; i < FORMATION_KEYS.length; i++) {
				while (FORMATION_KEYS[i].consumeClick()) {
					if (minecraft.player != null && minecraft.gui.screen() == null && ClientPlayNetworking.canSend(Formations.Give.TYPE)) {
						ClientPlayNetworking.send(new Formations.Give(FORMATION_ORDERS[i], -1));
					}
				}
			}
		});
	}

	/** Bump to take the formation keys off F8 and F9 again. */
	private static final String CLIP_KEYS_MARKER = "jaymoskingdoms-formation-keys-v1";

	/**
	 * (Andy's pick 2026-12-17) Once per install, the formation's go-there and charge keys come off F8 and F9 where they still sit
	 * (options.txt keeps the old default as a choice of its own). Any other key someone put them on is left alone.
	 */
	private static void unbindClipKeysOnce(Minecraft minecraft) {
		Path marker = FabricLoader.getInstance().getConfigDir().resolve(CLIP_KEYS_MARKER);
		if (Files.exists(marker)) {
			return;
		}
		int unbound = 0;
		for (KeyMapping key : FORMATION_KEYS) {
			String on = key.saveString();
			if (on.equals("key.keyboard.f8") || on.equals("key.keyboard.f9")) {
				key.setKey(InputConstants.UNKNOWN);
				unbound++;
			}
		}
		if (unbound > 0) {
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
		try {
			Files.writeString(marker, "Jaymo's Kingdoms took " + unbound + " formation key(s) off F8/F9. Delete this file to do it again.\n");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't write {}", marker, e);
		}
	}
}
