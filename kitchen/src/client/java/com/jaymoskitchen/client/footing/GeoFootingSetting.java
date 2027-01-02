package com.jaymoskitchen.client.footing;

import com.jaymoskitchen.JaymosKitchen;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Whether the pack's GeckoLib mobs are drawn with {@link GeoFooting}: a button in Options, Video Settings, kept in
 * {@code config/jaymoskitchen-creatures.properties}. On unless it's turned off.
 */
public final class GeoFootingSetting {
	private static final String FILE = "jaymoskitchen-creatures.properties", KEY = "smooth";
	private static boolean on = true, loaded;

	private GeoFootingSetting() {
	}

	public static boolean on() {
		if (!loaded) {
			load();
		}
		return on;
	}

	public static void set(boolean value) {
		loaded = true;
		on = value;
		Properties props = new Properties();
		props.setProperty(KEY, Boolean.toString(on));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Creatures' moves carry over into each other and their feet stay where they're set down (true), or not (false)");
		} catch (IOException e) {
			JaymosKitchen.LOGGER.warn("Couldn't save the creature movement setting", e);
		}
	}

	private static void load() {
		loaded = true;
		if (!Files.isRegularFile(file())) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(file())) {
			props.load(in);
			on = Boolean.parseBoolean(props.getProperty(KEY, "true").trim());
		} catch (IOException | IllegalArgumentException e) {
			JaymosKitchen.LOGGER.warn("Couldn't read the creature movement setting; it stays on", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
