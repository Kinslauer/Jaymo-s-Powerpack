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
import java.util.List;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Ember's Atlas's minimap in the top-left corner, drawn in its Antique style (Andy, 2026-12-23: "bring embers to the left
 * corner and make it the antique setting"). Where Xaero's minimap sat, so the top-left rail of badges goes under it
 * ({@link EmbersAtlasHud}).
 * <p>
 * Written before Ember's Atlas reads its files, into its pack defaults ({@code config/embersatlas/client-defaults.json},
 * the file it keeps for a modpack: a player's own {@code client.json} only holds what they changed from these). Only
 * {@link #LOOK}'s keys, {@link #SIZE} and {@link #IMPORTS} are set; anything else in the file is kept. The player
 * can still move it, size it or pick another style in its settings.
 * <p>
 * Once per install ({@link #MARKER}) a place or style already saved in {@code client.json} is dropped, so a player who had
 * it elsewhere gets the new corner and style too; after that their own changes are kept.
 */
public final class EmbersAtlasPreset implements PreLaunchEntrypoint {
	/** Bump to drop the saved place and style again. */
	static final String MARKER = "jaymospowers-embersatlas-look-v1";
	/** The pack's defaults: the corner, its own 8 px from the edges, and the ink-drawn style. */
	static final Map<String, String> LOOK = Map.of("anchor", "TOP_LEFT", "theme", "embersatlas:antique");
	/**
	 * How wide and high the map is, in GUI pixels (Andy: "the minimap is too large"). Its own 128 took a fifth of the
	 * screen's width and over a third of its height; it takes 64 to 256. A size the player picked is kept.
	 */
	static final int SIZE = 80;
	/**
	 * Off in the pack's defaults: copying Xaero's Minimap waypoints and Xaero's World Map land into a server's map the first
	 * time it opens (Andy, 2026-12-23: "Stop copying them (Xaero is out of the pack)"). Xaero kept one map for every world a
	 * server ever ran, so what it held for the Deck was old worlds' deathpoints and land. Distant Horizons' land stays on: it
	 * keeps one cache per world.
	 */
	static final Map<String, Boolean> IMPORTS = Map.of("autoImportWaypoints", false, "autoImportMap", false);
	/** What's dropped from the player's own file, once: where it sat and how it was drawn. */
	static final List<String> RESET = List.of("anchor", "offsetX", "offsetY", "theme");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (loader.getEnvironmentType() != EnvType.CLIENT || !loader.isModLoaded(com.jaymospowers.compat.EmbersAtlasRules.MOD)) {
			return;
		}
		Path dir = loader.getConfigDir().resolve(com.jaymospowers.compat.EmbersAtlasRules.MOD);
		try {
			Files.createDirectories(dir);
			Path defaults = dir.resolve("client-defaults.json");
			JsonObject pack = read(defaults);
			boolean changed = false;
			for (Map.Entry<String, String> e : LOOK.entrySet()) {
				JsonElement now = pack.get(e.getKey());
				if (now == null || !now.isJsonPrimitive() || !now.getAsString().equals(e.getValue())) {
					pack.addProperty(e.getKey(), e.getValue());
					changed = true;
				}
			}
			JsonElement size = pack.get("size");
			if (size == null || !size.isJsonPrimitive() || !size.getAsString().equals(String.valueOf(SIZE))) {
				pack.addProperty("size", SIZE);
				changed = true;
			}
			for (Map.Entry<String, Boolean> e : IMPORTS.entrySet()) {
				JsonElement now = pack.get(e.getKey());
				if (now == null || !now.isJsonPrimitive() || now.getAsBoolean() != e.getValue()) {
					pack.addProperty(e.getKey(), e.getValue());
					changed = true;
				}
			}
			if (changed) {
				Files.writeString(defaults, GSON.toJson(pack), StandardCharsets.UTF_8);
			}
			Path marker = loader.getConfigDir().resolve(MARKER);
			if (!Files.exists(marker)) {
				Path own = dir.resolve("client.json");
				if (Files.exists(own)) {
					JsonObject player = read(own);
					boolean dropped = false;
					for (String key : RESET) {
						dropped |= player.remove(key) != null;
					}
					if (dropped) {
						Files.writeString(own, GSON.toJson(player), StandardCharsets.UTF_8);
					}
				}
				Files.writeString(marker, "Jaymo's Powers put Ember's Atlas's minimap back in the top-left corner in its Antique "
					+ "style, once. Delete this file to do it again.\n");
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't set Ember's Atlas's minimap up in {}", dir, e);
		}
	}

	/** The file's object, or an empty one when it's missing or isn't one. */
	private static JsonObject read(Path file) throws IOException {
		if (!Files.exists(file)) {
			return new JsonObject();
		}
		try {
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			return root.isJsonObject() ? root.getAsJsonObject() : new JsonObject();
		} catch (RuntimeException e) {
			return new JsonObject();
		}
	}
}
