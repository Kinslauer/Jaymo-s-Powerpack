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
 * Two of Jade's settings, each set once per install in its own config ({@code config/jade/jade.json}) before Jade reads
 * it. Only these keys are written; the rest of the file is left as it is.
 * <ul>
 * <li>Andy (2026-12-21, after OpenWar - Z's near-empty HUD): "shrink jade". Jade's look-at box (top middle of the
 * screen) is drawn at {@link #SCALE} of its size ({@code overlay.overlayScale}). A player who already picked a size in
 * Jade's settings keeps it: only Jade's default of 1 is changed.</li>
 * <li>Andy (2026-12-21): "toggle it on by default". The box is switched on ({@code general.displayTooltip}), once, for
 * an install where Jade's toggle key had turned it off. Jade's own default is on, so a new install already shows it.
 * The toggle key still turns it off afterwards, and that choice is kept.</li>
 * </ul>
 * Jade writes its file the first time it runs, so on a fresh install this waits for the next start (no marker until
 * it's done).
 */
public final class JadePreset implements PreLaunchEntrypoint {
	/** Bump either to apply that half again. */
	private static final String SMALL_MARKER = "jaymospowers-jade-small-v1", ON_MARKER = "jaymospowers-jade-on-v1";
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
		Path small = dir.resolve(SMALL_MARKER), on = dir.resolve(ON_MARKER);
		Path file = dir.resolve("jade").resolve("jade.json");
		boolean doSmall = !Files.exists(small), doOn = !Files.exists(on);
		if (!doSmall && !doOn || !Files.exists(file)) {
			return;
		}
		try {
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!root.isJsonObject()) {
				return;
			}
			JsonObject config = root.getAsJsonObject();
			boolean changed = false;
			if (doSmall) {
				JsonObject overlay = section(config, "overlay");
				JsonElement scale = overlay.get("overlayScale");
				boolean untouched = scale == null || scale.isJsonPrimitive() && scale.getAsJsonPrimitive().isNumber()
					&& Math.abs(scale.getAsDouble() - 1.0) < 1.0E-4;
				if (untouched) {
					overlay.addProperty("overlayScale", SCALE);
					changed = true;
				}
			}
			if (doOn) {
				JsonObject general = section(config, "general");
				JsonElement shown = general.get("displayTooltip");
				if (shown == null || !shown.isJsonPrimitive() || !shown.getAsBoolean()) {
					general.addProperty("displayTooltip", true);
					changed = true;
				}
			}
			if (changed) {
				Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
			}
			if (doSmall) {
				Files.writeString(small, "Jaymo's Powers drew Jade's look-at box at " + SCALE + " of its size (only if it was "
					+ "still at Jade's default). Delete this file to do it again.\n");
			}
			if (doOn) {
				Files.writeString(on, "Jaymo's Powers switched Jade's look-at box on. Delete this file to do it again.\n");
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't set up Jade's box", e);
		}
	}

	/** The object at {@code key} in {@code config}, made and added if it isn't there. */
	private static JsonObject section(JsonObject config, String key) {
		if (config.has(key) && config.get(key).isJsonObject()) {
			return config.getAsJsonObject(key);
		}
		JsonObject made = new JsonObject();
		config.add(key, made);
		return made;
	}
}
