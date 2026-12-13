package com.jaymospowers.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Interactive Foliage (by Karto, shipped unchanged, build.gradle) set up for lag, before the game reads its config. Writing
 * its config files changes no file of the mod itself; keys we don't write keep its own defaults or the player's choices.
 * <p>
 * Medium, once per install: Andy's spark profile of 2026-12-03 (tlVHvAZYLt) had it re-meshing plants on the game's thread
 * for 18% of every frame, half of that working out which plants a roof or wall shelters from rain's wind out to half its
 * drawn area. Andy picked Medium (2026-12-04), which differs from its default only in {@code weatherWindDistance}.
 * <p>
 * Low, once per install: the next profile (2026-12-13, inAtzt3oaX) still had it at about 12%. Andy asked for its lowest
 * preset for everyone ("Change the pack"). Its Low preset ({@code FoliageSettings$Preset.LOW} in 2.2.1): plants bend away
 * from people on the GPU renderer, only close by ({@code gpuDistance} "performance"), and no rain wind. Low also turns
 * waving plants on; Andy had them switched back off in Andy's own game, so they're off here too, which costs less than Low.
 * <p>
 * Low-end mode ({@link LowEndMode}, read here from its file since the game hasn't started yet) turns the mod off
 * completely, as Andy asked: no bending ({@code enabled} in SWAY's {@code sway.json}, which is the mod's "interaction"
 * switch), no GPU renderer, no wind, no waving. What it had before is kept in {@link #BEFORE} and put back on the first
 * launch after low-end mode goes off. A switch with /lowend therefore reaches the plants on the next start.
 */
public final class FoliagePreset implements PreLaunchEntrypoint {
	/** Bump to apply the Medium preset again. */
	private static final String MARKER = "jaymospowers-foliage-medium-v1";
	/** Bump to apply the Low preset again. */
	private static final String LOW_MARKER = "jaymospowers-foliage-low-v1";
	private static final String FILE = "mc2_interactivefoliage.json";
	private static final String SWAY_FILE = "sway.json";
	/** The foliage and SWAY settings from before low-end mode switched them off (absent while low-end mode is off). */
	private static final String BEFORE = "jaymospowers-foliage-before-low-end.json";
	/** {@link LowEndMode}'s file and its "on" key. */
	private static final String LOW_END_FILE = "jaymospowers-low-end.properties";
	/** The foliage keys low-end mode switches off. */
	private static final String[] OFF_KEYS = {"gpuRenderer", "weatherWind", "wavingFoliage", "wavingLeaves"};

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("mc2_interactivefoliage") || loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path dir = loader.getConfigDir();
		Path config = dir.resolve(FILE);
		Path sway = dir.resolve(SWAY_FILE);
		try {
			if (!Files.exists(dir.resolve(MARKER))) {
				JsonObject json = read(config);
				json.addProperty("weatherWindDistance", "performance");
				write(config, json);
				Files.writeString(dir.resolve(MARKER), "Jaymo's Powers put Interactive Foliage's rain wind on its Medium preset "
					+ "(only near you, for lag). Delete this file to do it again.\n");
			}
			if (!Files.exists(dir.resolve(LOW_MARKER))) {
				JsonObject json = read(config);
				json.addProperty("gpuRenderer", true);
				json.addProperty("gpuDistance", "performance");
				json.addProperty("weatherWind", false);
				json.addProperty("weatherWindDistance", "performance");
				json.addProperty("wavingFoliage", false);
				write(config, json);
				Files.writeString(dir.resolve(LOW_MARKER), "Jaymo's Powers put Interactive Foliage on its Low preset, with waving "
					+ "plants off (plants bend only near you, no rain wind, for lag). Delete this file to do it again.\n");
			}
			Path before = dir.resolve(BEFORE);
			if (lowEndOn(dir.resolve(LOW_END_FILE))) {
				if (!Files.exists(before)) {
					switchOff(config, sway, before);
				}
			} else if (Files.exists(before)) {
				putBack(config, sway, before);
			}
		} catch (IOException | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set up {}", config, e);
		}
	}

	/** Keeps the settings low-end mode changes, then switches all of the mod's work off. */
	private static void switchOff(Path config, Path sway, Path before) throws IOException {
		JsonObject foliage = read(config);
		JsonObject swayJson = read(sway);
		JsonObject kept = new JsonObject();
		JsonObject keptFoliage = new JsonObject();
		for (String key : OFF_KEYS) {
			// a key the file doesn't have yet is the mod's default, which is on
			keptFoliage.add(key, foliage.has(key) ? foliage.get(key) : new JsonPrimitive(true));
			foliage.addProperty(key, false);
		}
		kept.add("foliage", keptFoliage);
		kept.add("swayEnabled", swayJson.has("enabled") ? swayJson.get("enabled") : new JsonPrimitive(true));
		swayJson.addProperty("enabled", false);
		// the record first, so a crash between the writes never loses what the player had
		write(before, kept);
		write(config, foliage);
		write(sway, swayJson);
	}

	/** Puts back what low-end mode switched off. */
	private static void putBack(Path config, Path sway, Path before) throws IOException {
		JsonObject kept = read(before);
		JsonObject foliage = read(config);
		if (kept.get("foliage") instanceof JsonObject keptFoliage) {
			for (String key : OFF_KEYS) {
				JsonElement value = keptFoliage.get(key);
				if (value != null) {
					foliage.add(key, value);
				}
			}
		}
		write(config, foliage);
		JsonObject swayJson = read(sway);
		JsonElement enabled = kept.get("swayEnabled");
		swayJson.add("enabled", enabled != null ? enabled : new JsonPrimitive(true));
		write(sway, swayJson);
		Files.delete(before);
	}

	private static boolean lowEndOn(Path file) {
		if (!Files.exists(file)) {
			return false;
		}
		Properties state = new Properties();
		try (InputStream in = Files.newInputStream(file)) {
			state.load(in);
		} catch (IOException e) {
			return false;
		}
		return Boolean.parseBoolean(state.getProperty("on", "false"));
	}

	/** The file's settings, or none for a missing or broken file (the mods fall back to their defaults then too). */
	private static JsonObject read(Path file) throws IOException {
		if (!Files.exists(file)) {
			return new JsonObject();
		}
		try {
			return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		} catch (RuntimeException e) {
			return new JsonObject();
		}
	}

	private static void write(Path file, JsonObject json) throws IOException {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		Files.createDirectories(file.getParent());
		Files.writeString(file, gson.toJson(json));
	}
}
