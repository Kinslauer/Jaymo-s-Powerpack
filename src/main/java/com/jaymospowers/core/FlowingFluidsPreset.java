package com.jaymospowers.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Flowing Fluids (LGPL-3.0, Traben; shipped unchanged) set up as Andy picked (2026-12-10, reach and quality cut for server
 * time on 2026-12-11), written before it reads its files:
 * <ul>
 * <li>{@code config/flowing_fluids_launch.json}: leveled waterlogging off ({@code leveledWaterloggingMaxBlockStates} 0), so
 * waterloggable blocks stay full or empty as before and keep their block states (eight times as many otherwise, which costs
 * memory in a pack this size). It must match on the server and every client or they can't join, so it's set at every
 * launch.</li>
 * <li>{@code config/flowing_fluids.json}, once per install (after that a server owner's own changes are kept): no plugging
 * of water at world generation (lakes find their own level), farmland and breeding don't drain water (buckets and bottles
 * still take real water), water only moves within 32 blocks of a player ({@link com.jaymospowers.compat.FlowingFluidsCompat}
 * keeps it there when its auto performance resets it), auto performance at medium quality (water looks 3 blocks for an edge
 * to fall off, not 4; Nether lava spreads 3, not 4), and no chat messages from it (its start message and auto
 * performance notes). Rivers, seas and swamps keep refilling and its river currents stay on, as it ships.</li>
 * </ul>
 */
public final class FlowingFluidsPreset implements PreLaunchEntrypoint {
	/** Bump to write the main settings again. */
	private static final String MARKER = "jaymospowers-flowing-fluids-preset-v2";
	private static final String GLOBAL_OVERRIDE = "jaymospowers-flowing-fluids-preset-v3";
	/** How far from a player water keeps moving (blocks). */
	public static final int REACH = 32;

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("flowing_fluids")) {
			return;
		}
		Path dir = loader.getConfigDir();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			Files.createDirectories(dir);
			JsonObject launch = read(dir.resolve("flowing_fluids_launch.json"));
			if (!launch.has("leveledWaterloggingMaxBlockStates") || launch.get("leveledWaterloggingMaxBlockStates").getAsInt() != 0) {
				launch.addProperty("leveledWaterloggingMaxBlockStates", 0);
				Files.writeString(dir.resolve("flowing_fluids_launch.json"), gson.toJson(launch));
			}
			Path marker = dir.resolve(MARKER);
			Path file = dir.resolve("flowing_fluids.json");
			// Undo only the pack's former global override. Keep the owner's other settings.
			Path previous = dir.resolve(GLOBAL_OVERRIDE);
			if (Files.exists(previous) && Files.exists(file)) {
				JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				if (saved.has("waterLogFlowModeV2") && "IGNORE".equals(saved.get("waterLogFlowModeV2").getAsString())) {
					saved.remove("waterLogFlowModeV2");
					Files.writeString(file, gson.toJson(saved));
				}
				Files.move(previous, marker, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				return;
			}
			if (Files.exists(marker)) {
				return;
			}
			JsonObject config = read(file);
			config.addProperty("encloseAllFluidOnWorldGen", false);
			config.addProperty("farmlandDrainWaterChance", 0.0F);
			config.addProperty("drinkWaterToBreedAnimalChance", 0.0F);
			config.addProperty("playerBlockDistanceForFlowing", REACH);
			config.addProperty("autoPerformanceMode", "MEDIUM_QUALITY");
			config.addProperty("autoPerformanceShowMessages", false);
			config.addProperty("hideStartMessage", true);
			Files.writeString(file, gson.toJson(config));
			Files.writeString(marker, "Jaymo's Powers set Flowing Fluids up for the pack. Delete this file to do it again.\n");
		} catch (IOException | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set Flowing Fluids up in {}", dir, e);
		}
	}

	/** The JSON object in {@code file}, or an empty one if there is none or it can't be read. */
	private static JsonObject read(Path file) {
		try {
			if (Files.exists(file)) {
				JsonElement json = JsonParser.parseString(Files.readString(file));
				if (json.isJsonObject()) {
					return json.getAsJsonObject();
				}
			}
		} catch (IOException | RuntimeException e) {
			// unreadable: Flowing Fluids itself moves a broken file aside; start from its defaults
		}
		return new JsonObject();
	}
}
