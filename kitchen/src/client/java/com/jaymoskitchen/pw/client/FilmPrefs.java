package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla+'s (Kitchen's) copy of Powers' films setting (Andy's accessibility picks, 2026-12-19): the execution camera
 * ({@code finisher.ExecutionCamera}) is the one film Kitchen has. The Skip Film key in Controls ends it; the Films button in
 * Options, Accessibility (All, Only my own, None) leaves it out; with Reduced motion on ({@link MotionSettings}) a moving
 * shot cuts ({@link #cut}). With Powers installed, Powers' own is used and this one is off, as the rest of this package.
 * Kept in {@code config/jaymoskitchen-films.properties}.
 */
public final class FilmPrefs {
	public enum Mode {
		ALL("all"), OWN("own"), NONE("none");

		private final String id;

		Mode(String id) {
			this.id = id;
		}

		public String id() {
			return this.id;
		}
	}

	private static final String FILE = "jaymoskitchen-films.properties", KEY_MODE = "films";
	private static @Nullable KeyMapping skipKey;
	private static Mode mode = Mode.ALL;
	private static boolean loaded;

	private FilmPrefs() {
	}

	public static void init() {
		skipKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskitchen.skip_film", InputConstants.KEY_BACKSPACE,
			JaymosPowersClient.CATEGORY));
	}

	/** Whether the skip key was pressed since last asked (every press waiting is taken). */
	public static boolean skipped() {
		boolean any = false;
		while (skipKey != null && skipKey.consumeClick()) {
			any = true;
		}
		return any;
	}

	/** Forgets presses from before a film started, so they don't skip it. */
	public static void drain() {
		skipped();
	}

	public static Mode mode() {
		ensure();
		return mode;
	}

	public static void setMode(Mode now) {
		ensure();
		mode = now;
		save();
	}

	/** Whether a film plays: {@code own} for one of something you did yourself, false for one you only witness. */
	public static boolean allows(boolean own) {
		return switch (mode()) {
			case ALL -> true;
			case OWN -> own;
			case NONE -> false;
		};
	}

	/** A moving shot's progress {@code t} (0 to 1): as it is, or with Reduced motion on, its start, then its end from halfway. */
	public static float cut(float t) {
		return MotionSettings.reduced() ? (t < 0.5F ? 0.0F : 1.0F) : t;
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
			String read = props.getProperty(KEY_MODE, "all").trim();
			for (Mode m : Mode.values()) {
				if (m.id.equals(read)) {
					mode = m;
				}
			}
		} catch (IOException | IllegalArgumentException e) {
			JaymosKitchen.LOGGER.warn("Couldn't read the films setting; playing them all", e);
			mode = Mode.ALL;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty(KEY_MODE, mode.id);
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Kitchen: whether executions take the camera (all, own, none)");
		} catch (IOException e) {
			JaymosKitchen.LOGGER.warn("Couldn't save the films setting", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
