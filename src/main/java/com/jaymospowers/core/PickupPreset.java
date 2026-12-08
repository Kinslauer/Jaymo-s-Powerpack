package com.jaymospowers.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * (0.15.3) Picking things up is a choice: once per install, Interactic Renewed's auto pickup is switched off, so items
 * on the ground are picked up by right-clicking them (or its pickup key) instead of by walking over them. It's one of
 * Interactic's server-side options, so the server's file is what counts; this runs on both sides. Written before
 * Interactic (its 26.3 build, config by its bundled ewlib) reads {@code config/interactic.json5}. A new file gets all of
 * Interactic's own defaults but that one. After that, a player's or the server's own change is never touched.
 */
public final class PickupPreset implements PreLaunchEntrypoint {
	/** Bump to apply preset defaults again. */
	private static final String MARKER = "jaymospowers-pickup-preset-v2";
	/** Interactic Renewed 0.2.1's own defaults, with auto pickup and itemThrowing off (Hold Drop to Throw KKP owns Q-throw). */
	private static final String DEFAULTS = """
		{
			"clientOnlyMode": false,
			"rightClickPickup": true,
			"itemThrowing": false,
			"itemFilterEnabled": true,
			"itemsActAsProjectiles": true,
			"autoPickup": false,
			"fancyItemRendering": true,
			"renderItemTooltips": true,
			"renderFullTooltip": true,
			"swingArm": true,
			"blocksLayFlat": false
		}
		""";
	private static final Pattern AUTO_PICKUP = Pattern.compile("(\"autoPickup\"\\s*:\\s*)true");
	private static final Pattern ITEM_THROWING = Pattern.compile("(\"itemThrowing\"\\s*:\\s*)true");

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("interactic")) {
			return;
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		Path config = loader.getConfigDir().resolve("interactic.json5");
		try {
			if (Files.exists(config)) {
				String text = Files.readString(config);
				String updated = text;
				Matcher auto = AUTO_PICKUP.matcher(updated);
				if (auto.find()) {
					updated = auto.replaceFirst("$1false");
				}
				Matcher throwing = ITEM_THROWING.matcher(updated);
				if (throwing.find()) {
					updated = throwing.replaceFirst("$1false");
				}
				if (!updated.equals(text)) {
					Files.writeString(config, updated);
				}
			} else {
				Files.createDirectories(config.getParent());
				Files.writeString(config, DEFAULTS);
			}
			Files.writeString(marker, "Jaymo's Powers switched Interactic's auto pickup and item throwing off. Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't update Interactic preset in {}", config, e);
		}
	}
}
