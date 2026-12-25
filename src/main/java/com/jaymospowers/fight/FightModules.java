package com.jaymospowers.fight;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Each piece of the rebuilt fight has its own switch (Andy, 2026-12-25: "do every feature works standalone?"), all in
 * {@code config/jaymospowers/fight.properties}, read once at start. A module that's off does nothing at all and the game
 * plays as if it weren't there. A switch missing from the file is on, and is written in.
 */
public final class FightModules {
	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");
	private static final Properties FILE = load();

	/** Combat mode: the switch that readies you to fight ({@link FightMode}). */
	public static final boolean COMBAT_MODE = on("combat_mode", "Combat mode: Caps Lock or a hit readies you to fight, Tab ends it");

	private FightModules() {
	}

	private static Properties load() {
		Properties properties = new Properties();
		Path path = path();
		if (Files.isRegularFile(path)) {
			try (Reader reader = Files.newBufferedReader(path)) {
				properties.load(reader);
			} catch (IOException e) {
				LOG.warn("Couldn't read {}, every fight module stays on", path, e);
			}
		}
		return properties;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("fight.properties");
	}

	/** Whether module {@code key} is on (default on), writing it into the file when it's missing. */
	static synchronized boolean on(String key, String about) {
		String value = FILE.getProperty(key);
		if (value != null) {
			return !"false".equalsIgnoreCase(value.trim());
		}
		FILE.setProperty(key, "true");
		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path)) {
				FILE.store(writer, "Jaymo's Powers: the fight's modules, each on (true) or off (false). " + key + " = " + about);
			}
		} catch (IOException e) {
			LOG.warn("Couldn't write {}", path, e);
		}
		return true;
	}
}
