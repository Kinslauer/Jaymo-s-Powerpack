package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Talk size (Andy's pick s1, 2026-12-25, after "the talk and hails screen are too large and distracting"): a row under HUD
 * and hints on the Settings page ({@link KingdomsSettings}) that draws the hail's prompts ({@link HailPrompts}) bigger:
 * Small (as designed, the default), Normal or Large. Kept in {@code config/jaymoskingdoms-talk.properties}.
 */
public final class TalkSettings {
	/** Each Talk size's scale. */
	static final float[] SIZE = {1.0F, 1.25F, 1.5F};

	private static final String FILE = "jaymoskingdoms-talk.properties";
	private static int size;
	private static boolean loaded;

	private TalkSettings() {
	}

	/** The Talk size picked: 0 Small, 1 Normal, 2 Large. */
	static int size() {
		ensure();
		return size;
	}

	static void setSize(int value) {
		ensure();
		size = Math.clamp(value, 0, SIZE.length - 1);
		save();
	}

	/** The scale the Talk size picked draws at. */
	static float scale() {
		return SIZE[size()];
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static void ensure() {
		if (loaded) {
			return;
		}
		loaded = true;
		Path path = file();
		if (!Files.isRegularFile(path)) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(path)) {
			props.load(in);
			size = Math.clamp(Integer.parseInt(props.getProperty("size", "0").trim()), 0, SIZE.length - 1);
		} catch (IOException | IllegalArgumentException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read the talk settings; using Small", e);
			size = 0;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty("size", Integer.toString(size));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Kingdoms: talk size (0 small, 1 normal, 2 large)");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the talk settings", e);
		}
	}
}
