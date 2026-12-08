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
 * Interactive Foliage (by Karto, shipped unchanged, build.gradle) on its own "Medium" preset, once per install, before the
 * game reads its config. Andy's spark profile of 2026-12-03 (tlVHvAZYLt) had it re-meshing plants on the game's thread for
 * 18% of every frame, 26% walking through the woods, half of that working out which plants a roof or wall shelters from
 * rain's wind out to half its drawn area (about 44 blocks). Andy picked Medium (2026-12-04): rain and storm wind (and our
 * own wind, Kingdoms' FoliageWindMixin) bends plants only as far as things push them, 16 blocks; calm sway and plants
 * bending away from people stay everywhere they did. Medium differs from its default in that one setting
 * ("weatherWindDistance"), so only that key is written; the rest of the file, and the player's later choices in its
 * settings, are left alone. Writing its config file changes no file of the mod itself.
 */
public final class FoliagePreset implements PreLaunchEntrypoint {
	/** Bump to apply the preset again. */
	private static final String MARKER = "jaymospowers-foliage-medium-v1";
	private static final String FILE = "mc2_interactivefoliage.json";

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("mc2_interactivefoliage") || loader.getEnvironmentType() != EnvType.CLIENT) {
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
					// a broken file: Interactive Foliage would fall back to its defaults too, so start from those
					json = new JsonObject();
				}
			}
			// Missing keys keep its own defaults (its settings class fills them in).
			json.addProperty("weatherWindDistance", "performance");
			Gson gson = new GsonBuilder().setPrettyPrinting().create();
			Files.createDirectories(config.getParent());
			Files.writeString(config, gson.toJson(json));
			Files.writeString(marker, "Jaymo's Powers put Interactive Foliage's rain wind on its Medium preset (only near you, "
				+ "for lag). Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set up {}", config, e);
		}
	}
}
