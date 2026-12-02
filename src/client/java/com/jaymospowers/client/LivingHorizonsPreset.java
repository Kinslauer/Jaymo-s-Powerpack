package com.jaymospowers.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Living Horizons (by TheKryzzz_; all rights reserved, shipped unchanged by its CurseForge id, build.gradle) draws
 * shore foam, ocean swells, ripples and boat wakes on water without a shader pack, plus haze, sun glare, night skies and
 * wildlife. Andy, 2026-12-01: "i dont usually play with shaders ... it's waves are nice, and the other effects are a
 * good bonus that we lack".
 *
 * <p>Once per install, before the game reads its config, this switches off the parts other pack mods already do, so
 * nothing is drawn twice: footprints (Soft Imprints), fireflies (Effectual and Vanilla Fireflies), wind streaks (Windy),
 * rain rings on water (Visuality) and grass/flower sway (Interactive Foliage with SWAY API; its leaves still sway).
 * Everything else stays at its own defaults, and after this the player's choices in its settings (K) are never touched.
 * Writing its config file changes no file of the mod itself.
 */
public final class LivingHorizonsPreset implements PreLaunchEntrypoint {
	/** Bump to apply the preset again (for a new overlap in a later pack version). */
	private static final String MARKER = "jaymospowers-living-horizons-preset-v1";
	private static final String FILE = "livinghorizons.json";
	/** Its config keys we turn off, each already done by another mod in the pack. */
	private static final String[] OFF = {"footprints", "fireflies", "windStreaks", "rainRipples", "plantSway"};

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("livinghorizons") || loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		Path config = loader.getConfigDir().resolve(FILE);
		try {
			JsonObject json = new JsonObject();
			if (Files.exists(config)) {
				try {
					json = JsonParser.parseString(Files.readString(config)).getAsJsonObject();
				} catch (RuntimeException e) {
					// a broken file: Living Horizons would fall back to its defaults too, so start from those
					json = new JsonObject();
				}
			}
			for (String key : OFF) {
				json.addProperty(key, false);
			}
			// Missing keys keep Living Horizons' own defaults: Gson builds the config through its no-argument constructor.
			Gson gson = new GsonBuilder().setPrettyPrinting().create();
			Files.createDirectories(config.getParent());
			Files.writeString(config, gson.toJson(json));
			Files.writeString(marker, "Jaymo's Powers switched off Living Horizons' footprints, fireflies, wind streaks, "
				+ "rain ripples and plant sway (other pack mods draw those). Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set up {}", config, e);
		}
	}
}
