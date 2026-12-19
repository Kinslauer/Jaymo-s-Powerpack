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
 * Speech size and Reading time (Andy's accessibility pick i4, 2026-12-19), two rows under HUD and hints on the Settings page
 * ({@link KingdomsSettings}): the speech bubbles over people's heads drawn bigger (Large, Larger), and every line kept up
 * longer (Slower 1.5 times, Slowest twice), Beg pardon's too ({@link SpeechBubbles}). Kept in
 * {@code config/jaymoskingdoms-speech.properties}.
 */
public final class SpeechSettings {
	/** Each Speech size's scale on the bubbles, and each Reading time's on how long a line stays. */
	static final float[] SIZE = {1.0F, 1.25F, 1.5F}, READING = {1.0F, 1.5F, 2.0F};

	private static final String FILE = "jaymoskingdoms-speech.properties";
	private static int size, reading;
	private static boolean loaded;

	private SpeechSettings() {
	}

	/** The Speech size picked: 0 Normal, 1 Large, 2 Larger. */
	static int size() {
		ensure();
		return size;
	}

	static void setSize(int value) {
		ensure();
		size = Math.clamp(value, 0, SIZE.length - 1);
		save();
	}

	/** The Reading time picked: 0 Normal, 1 Slower, 2 Slowest. */
	static int reading() {
		ensure();
		return reading;
	}

	static void setReading(int value) {
		ensure();
		reading = Math.clamp(value, 0, READING.length - 1);
		save();
	}

	/** The bubbles' scale picked. */
	static float sizeScale() {
		return SIZE[size()];
	}

	/** {@code ms} at the Reading time picked. */
	static long reading(long ms) {
		return Math.round(ms * (double) READING[reading()]);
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
			reading = Math.clamp(Integer.parseInt(props.getProperty("reading", "0").trim()), 0, READING.length - 1);
		} catch (IOException | IllegalArgumentException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read the speech settings; using Normal", e);
			size = reading = 0;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty("size", Integer.toString(size));
		props.setProperty("reading", Integer.toString(reading));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Kingdoms: speech size (0 normal, 1 large, 2 larger), reading time (0 normal, 1 slower, 2 slowest)");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the speech settings", e);
		}
	}
}
