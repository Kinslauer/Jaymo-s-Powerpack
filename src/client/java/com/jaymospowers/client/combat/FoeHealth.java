package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Whether the locked foe's name and health show over their posture bar ({@link PostureBar}); off (Andy, 2026-12-24:
 * "keep it off") unless turned on on the Settings page (HUD). Kept in {@code config/jaymospowers-foe-health.properties}.
 */
public final class FoeHealth {
	private static final String FILE = "jaymospowers-foe-health.properties", KEY = "shown";
	private static boolean on, loaded;

	private FoeHealth() {
	}

	public static boolean on() {
		if (!loaded) {
			loaded = true;
			Path path = file();
			if (Files.isRegularFile(path)) {
				Properties props = new Properties();
				try (InputStream in = Files.newInputStream(path)) {
					props.load(in);
					on = Boolean.parseBoolean(props.getProperty(KEY, "false").trim());
				} catch (IOException | IllegalArgumentException e) {
					JaymosPowers.LOGGER.warn("Couldn't read the foe health setting; leaving it off", e);
				}
			}
		}
		return on;
	}

	public static void set(boolean value) {
		loaded = true;
		on = value;
		Properties props = new Properties();
		props.setProperty(KEY, Boolean.toString(value));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: the locked foe's name and health over their posture bar");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the foe health setting", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
