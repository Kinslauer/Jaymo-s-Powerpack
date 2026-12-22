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
 * Stealth ring, Stealth ring size and Stealth eye size (Andy's crouch overlay picks c8 and t1, 2026-12-22), three rows
 * under HUD and hints on the Settings page ({@link KingdomsSettings}), for {@link StealthRing} and {@link SensesClient}.
 * Kept in {@code config/jaymoskingdoms-stealth-hud.properties}.
 */
public final class StealthHudSettings {
	/** Each ring size's radius (a share of the screen's height) and its arcs' thickness (gui pixels). */
	static final float[] RADIUS = {1.0F / 6.0F, 1.0F / 3.0F, 0.4F}, THICK = {2.0F, 3.0F, 4.0F};
	/** Each eye size's scale on the eye's 16 pixel drawing: 24, 32 or 40 pixels. */
	static final float[] EYE = {1.5F, 2.0F, 2.5F};
	static final int SMALL = 0, NORMAL = 1, LARGE = 2;

	private static final String FILE = "jaymoskingdoms-stealth-hud.properties";
	private static boolean ring = true, loaded;
	private static int ringSize = NORMAL, eyeSize;

	private StealthHudSettings() {
	}

	/** Whether the ring round the crosshair (and its line) shows. */
	static boolean ring() {
		ensure();
		return ring;
	}

	static void setRing(boolean on) {
		ensure();
		ring = on;
		save();
	}

	/** The Stealth ring size picked: {@link #SMALL}, {@link #NORMAL} or {@link #LARGE}. */
	static int ringSize() {
		ensure();
		return ringSize;
	}

	static void setRingSize(int value) {
		ensure();
		ringSize = Math.clamp(value, SMALL, LARGE);
		save();
	}

	/** The Stealth eye size picked: 0 Normal, 1 Large, 2 Largest. */
	static int eyeSize() {
		ensure();
		return eyeSize;
	}

	static void setEyeSize(int value) {
		ensure();
		eyeSize = Math.clamp(value, 0, EYE.length - 1);
		save();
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
			ring = Boolean.parseBoolean(props.getProperty("ring", "true").trim());
			ringSize = Math.clamp(Integer.parseInt(props.getProperty("ring_size", "1").trim()), SMALL, LARGE);
			eyeSize = Math.clamp(Integer.parseInt(props.getProperty("eye_size", "0").trim()), 0, EYE.length - 1);
		} catch (IOException | IllegalArgumentException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read the stealth HUD settings; using the usual ones", e);
			ring = true;
			ringSize = NORMAL;
			eyeSize = 0;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty("ring", Boolean.toString(ring));
		props.setProperty("ring_size", Integer.toString(ringSize));
		props.setProperty("eye_size", Integer.toString(eyeSize));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Kingdoms: stealth ring (true or false), its size (0 small, 1 normal, 2 large), the stealth eye's size (0 normal, 1 large, 2 largest)");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the stealth HUD settings", e);
		}
	}
}
