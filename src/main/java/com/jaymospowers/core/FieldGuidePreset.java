package com.jaymospowers.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Field Guide (code MIT, art all rights reserved, evanbones and Kobber; shipped untouched) with its options as Andy
 * picked them (2026-12-08), set once per install; after that a player's or the server's own change is never touched.
 *
 * <ul>
 * <li>Scanning gives no experience: what a page earns comes from your class (Kingdoms' fieldguide package).</li>
 * <li>Unknown until found: undiscovered entries stay hidden from the book's search and Jade's panel never names a
 * creature you have no page for.</li>
 * <li>No inventory or pause-menu button: the guide opens from the H menu's World plates.</li>
 * <li>No scan icon by the crosshair (Andy 2026-12-19: "the ranger icons near the crosshair need to be removed as well,
 * the loading animation is enough", then "this and the spyglass"): Field Guide's book with the quill writing while you
 * scan, and its crossed-out spyglass when the target is out of range, are gone. The glow that fills over what you're
 * scanning stays, and so does the out-of-range glow.</li>
 * </ul>
 *
 * Field Guide reads both files with Gson onto its own defaults, so a file holding only these keys is complete; an
 * existing file has just these keys set. Its server options sync to players from the server, so the server's file is
 * what counts for those; this runs on both sides.
 */
public final class FieldGuidePreset implements PreLaunchEntrypoint {
	/** Bump to set these options again. */
	private static final String MARKER = "jaymospowers-fieldguide-preset-v2";
	/** An install the first preset already set: only what's new since is set on it, so its own changes stay. */
	private static final String MARKER_V1 = "jaymospowers-fieldguide-preset-v1";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static final Map<String, Object> SERVER = Map.of(
		"grantXpOnScan", false,
		"xpAmountOnScan", 0,
		"showUndiscoveredNames", false,
		"hideUndiscoveredFromSearch", true,
		"hideUndiscoveredInJade", true,
		"enableSpyglassScanning", true,
		"enableNakedEyeScanning", false
	);
	private static final Map<String, Object> CLIENT = Map.of(
		"showPauseMenuButton", false,
		"showInventoryButton", false,
		"showScanIcon", false
	);
	/** What the second preset adds to the first. */
	private static final Map<String, Object> CLIENT_V2 = Map.of(
		"showScanIcon", false
	);

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("fieldguide")) {
			return;
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		try {
			if (Files.exists(loader.getConfigDir().resolve(MARKER_V1))) {
				set(loader.getConfigDir().resolve("fieldguide-client.json"), CLIENT_V2);
			} else {
				set(loader.getConfigDir().resolve("fieldguide-server.json"), SERVER);
				set(loader.getConfigDir().resolve("fieldguide-client.json"), CLIENT);
			}
			Files.writeString(marker, "Jaymo's Powers set Field Guide's options. Delete this file to do it again.\n");
		} catch (IOException | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set Field Guide's options", e);
		}
	}

	private static void set(Path file, Map<String, Object> values) throws IOException {
		JsonObject json = Files.exists(file) ? JsonParser.parseString(Files.readString(file)).getAsJsonObject() : new JsonObject();
		values.forEach((key, value) -> {
			if (value instanceof Boolean b) {
				json.addProperty(key, b);
			} else if (value instanceof Number n) {
				json.addProperty(key, n);
			}
		});
		Files.createDirectories(file.getParent());
		Files.writeString(file, GSON.toJson(json));
	}
}
