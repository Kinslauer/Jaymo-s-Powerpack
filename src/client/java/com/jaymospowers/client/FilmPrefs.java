package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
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
 * The films (Andy's accessibility picks, 2026-12-19: "Every film gets the ultimate films' skip key, and a Films setting:
 * All, Only my own, or None"). Every film that takes the camera (ultimates, the beam battle, executions, the Rig's kick and
 * suit-up, Time Flow's kill shot, the Z Fighter's arrivals; Kingdoms' handshake, spirit clash, boss entrances, places'
 * entrances and the rest, through {@code MotionPrefs}) reads this:
 * <ul>
 * <li>{@link #skipped}: the skip key (Backspace by default, "Skip Film" in Controls; the old ultimates' key, kept as it was
 * bound) ends whichever film is running, as it always ended an ultimate's.</li>
 * <li>{@link #allows}: All plays every film; Only my own plays those of what you did yourself (your ultimate, your
 * execution, your handshake) and not those you only witness; None plays none. A film left out still lets its moment
 * happen (the handshake is shaken, the boss arrives, the wormhole lands): only the camera stays with you.</li>
 * <li>{@link #cut}: with Reduced motion on ({@link MotionSettings}), a moving shot is held at its start and cuts once to its
 * end halfway through, instead of flying the camera between them.</li>
 * </ul>
 * Kept in {@code config/jaymospowers-films.properties}; on the Settings page and in Options, Accessibility.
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

	private static final String FILE = "jaymospowers-films.properties", KEY_MODE = "films";
	private static @Nullable KeyMapping skipKey;
	private static Mode mode = Mode.ALL;
	private static boolean loaded;

	private FilmPrefs() {
	}

	static void init() {
		// the ultimates' old key, by its old name, so a binding made for it stays
		skipKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.skip_cinematic", InputConstants.KEY_BACKSPACE,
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

	/** What the skip key is bound to, for a film to say. */
	public static net.minecraft.network.chat.Component skipKey() {
		return skipKey == null ? net.minecraft.network.chat.Component.empty() : skipKey.getTranslatedKeyMessage();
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
			JaymosPowers.LOGGER.warn("Couldn't read the films setting; playing them all", e);
			mode = Mode.ALL;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty(KEY_MODE, mode.id);
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: which films take the camera (all, own, none)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the films setting", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
