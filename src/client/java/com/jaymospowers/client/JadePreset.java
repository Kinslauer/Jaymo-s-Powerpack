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
 * <li>Andy's UI overhaul pick m1 (2026-12-30): Jade's box in the kit. With our HUD style its theme is {@link #KIT}
 * ({@code assets/jaymospowers/jade_themes/kit.json}: the hover box's warm plate and bronze line); with the vanilla HUD style it
 * goes back to Jade's own {@link #JADE_DARK}. Checked every start, so it follows the HUD style; a theme the player picked
 * in Jade's settings is left alone.</li>
 * </ul>
 * Jade writes its file the first time it runs, so on a fresh install this waits for the next start (no marker until
 * it's done).
 */
public final class JadePreset implements PreLaunchEntrypoint {
	/** Bump either to apply that half again. */
	private static final String SMALL_MARKER = "jaymospowers-jade-small-v1", ON_MARKER = "jaymospowers-jade-on-v1";
	/** How big Jade's box is drawn (Jade's own default is 1). */
	static final double SCALE = 0.75;
	/** Our theme for Jade's box, and Jade's own default. */
	static final String KIT = "jaymospowers:kit", JADE_DARK = "jade:dark";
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
		if (Files.exists(file)) {
			theme(file, dir);
		}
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

	/** Sets Jade's theme by the HUD style: {@link #KIT} with ours, {@link #JADE_DARK} with vanilla's; any other theme stays. */
	private static void theme(Path file, Path dir) {
		try {
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!root.isJsonObject()) {
				return;
			}
			JsonObject config = root.getAsJsonObject();
			JsonObject overlay = section(config, "overlay");
			JsonElement now = overlay.get("activeTheme");
			String theme = now != null && now.isJsonPrimitive() ? now.getAsString() : JADE_DARK;
			String wanted = vanillaHud(dir) ? JADE_DARK : KIT;
			if (!theme.equals(wanted) && (theme.equals(KIT) || theme.equals(JADE_DARK))) {
				overlay.addProperty("activeTheme", wanted);
				Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't set Jade's theme", e);
		}
	}

	/**
	 * Whether the vanilla HUD style is picked, read from the files {@code HudStyle} reads (no game classes this early):
	 * {@code config/jaymospowers-hud-look} if it says ours or vanilla, else the vanilla texture look's marker.
	 */
	private static boolean vanillaHud(Path dir) {
		try {
			Path pick = dir.resolve("jaymospowers-hud-look");
			if (Files.exists(pick)) {
				String said = Files.readString(pick).trim();
				if (said.startsWith("vanilla") || said.startsWith("ours")) {
					return said.startsWith("vanilla");
				}
			}
		} catch (IOException | RuntimeException e) {
			// unreadable: follow the texture look
		}
		return Files.exists(dir.resolve("jaymospowers-vanilla-look"));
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
