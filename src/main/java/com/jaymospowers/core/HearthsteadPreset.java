package com.jaymospowers.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Hearthstead: Biome Villages (CobraCanaria8, all rights reserved, shipped untouched) defaults to replacing vanilla
 * villages with its own. Kingdoms are founded only at Epic Structures villages (Andy's ruling), so its villages must be
 * added beside them instead ({@code villageMode=BOTH}), where Kingdoms treats them as villages to ally with or, walled,
 * as a kingdom's fief. Its own village life runs on vanilla villagers and pays in emeralds, so it is switched off and
 * Kingdoms settles and works the villages with its own people (Andy's picks, 2026-12-02): quest boards, night patrols,
 * profession routines, festival decorations, caravans, biome outfits and the "living landscapes" tree and flower pack
 * are off, and doors keep our own swing. Golem skins and abilities, ambience and walled towns stay as it ships them.
 * Its options are in {@code config/hearthstead.properties} (a Java properties file it writes with its defaults).
 * Village generation is the server's, so the server's file is what counts; this runs on both sides. Once per install;
 * after this, a player's or the server's own change is kept.
 */
public final class HearthsteadPreset implements PreLaunchEntrypoint {
	/** Bump to set the options again. */
	private static final String MARKER = "jaymospowers-hearthstead-preset-v1";
	private static final String FILE = "hearthstead.properties";
	/** The options we set; everything else keeps Hearthstead's default. */
	static final Map<String, String> OURS = new LinkedHashMap<>();
	static {
		OURS.put("villageMode", "BOTH");
		OURS.put("villagerOutfits", "false");
		OURS.put("quests", "false");
		OURS.put("patrols", "false");
		OURS.put("routines", "false");
		OURS.put("festivals", "NONE");
		OURS.put("caravans", "false");
		OURS.put("doorSwing", "false");
		OURS.put("nature", "false");
	}

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("hearthstead")) {
			return;
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		Path config = loader.getConfigDir().resolve(FILE);
		try {
			String text = Files.exists(config) ? Files.readString(config) : "";
			Files.createDirectories(config.getParent());
			Files.writeString(config, set(text));
			Files.writeString(marker, "Jaymo's Powers set Hearthstead's villages to sit beside ours with its own village life off. Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set Hearthstead's options in {}", config, e);
		}
	}

	/** {@code text} with each of {@link #OURS} set, replacing the key's line or adding it at the end. */
	static String set(String text) {
		StringBuilder out = new StringBuilder(text);
		for (Map.Entry<String, String> e : OURS.entrySet()) {
			Matcher m = Pattern.compile("(?m)^\\s*" + Pattern.quote(e.getKey()) + "\\s*[=:].*$").matcher(out);
			String line = e.getKey() + "=" + e.getValue();
			if (m.find()) {
				out.replace(m.start(), m.end(), line);
			} else {
				if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
					out.append('\n');
				}
				out.append(line).append('\n');
			}
		}
		return out.toString();
	}
}
