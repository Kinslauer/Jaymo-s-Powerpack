package com.jaymospowers.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Andy (2026-12-21, after OpenWar - Z's near-empty HUD): "shrink jade". Jade's look-at box (top middle of the screen)
 * is drawn at {@link #SCALE} of its size, set once per install in its own config ({@code config/jade/jade.json},
 * {@code overlay.overlayScale}) before Jade reads it. A player who already picked a size in Jade's settings keeps it:
 * only Jade's default of 1 is changed. Jade writes its file the first time it runs, so on a fresh install this waits for
 * the next start (no marker until it's done). Only that one key is written; the rest of the file is left as it is.
 */
public final class JadePreset implements PreLaunchEntrypoint {
	/** Bump to apply the preset again. */
	private static final String MARKER = "jaymospowers-jade-small-v1";
	/** How big Jade's box is drawn (Jade's own default is 1). */
	static final double SCALE = 0.75;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (loader.getEnvironmentType() != EnvType.CLIENT || !loader.isModLoaded("jade")) {
			return;
		}
		Path dir = loader.getConfigDir();
		Path marker = dir.resolve(MARKER);
		Path file = dir.resolve("jade").resolve("jade.json");
		if (Files.exists(marker) || !Files.exists(file)) {
			return;
		}
		try {
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!root.isJsonObject()) {
				return;
			}
			JsonObject config = root.getAsJsonObject();
			JsonObject overlay = config.has("overlay") && config.get("overlay").isJsonObject()
				? config.getAsJsonObject("overlay") : new JsonObject();
			JsonElement scale = overlay.get("overlayScale");
			boolean untouched = scale == null || scale.isJsonPrimitive() && scale.getAsJsonPrimitive().isNumber()
				&& Math.abs(scale.getAsDouble() - 1.0) < 1.0E-4;
			if (untouched) {
				overlay.addProperty("overlayScale", SCALE);
				config.add("overlay", overlay);
				Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
			}
			Files.writeString(marker, "Jaymo's Powers drew Jade's look-at box at " + SCALE + " of its size (only if it was still "
				+ "at Jade's default). Delete this file to do it again.\n");
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't make Jade's box smaller", e);
		}
	}
}
