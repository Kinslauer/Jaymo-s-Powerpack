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
 * The Blow warning size setting (Andy's accessibility pick i3, 2026-12-19): Normal, Large (1.5 times) or Largest (twice).
 * It grows the mark round the lock dot or the crosshair ({@link IncomingBlowsClient}), the red lock dot in combat mode
 * ({@code LockOnClient}), and strengthens the edge glow by the same share. Kept in {@code config/jaymospowers-cue-size.properties}.
 */
public final class CueSize {
	public static final int NORMAL = 0, LARGE = 1, LARGEST = 2;
	/** Each size's scale. */
	static final float[] SCALE = {1.0F, 1.5F, 2.0F};

	private static final String FILE = "jaymospowers-cue-size.properties", KEY = "size";
	private static int size = NORMAL;
	private static boolean loaded;

	private CueSize() {
	}

	/** The size picked: {@link #NORMAL}, {@link #LARGE} or {@link #LARGEST}. */
	public static int size() {
		ensure();
		return size;
	}

	public static void setSize(int value) {
		ensure();
		size = Math.clamp(value, NORMAL, LARGEST);
		save();
	}

	/** The scale picked: 1, 1.5 or 2. */
	public static float scale() {
		return SCALE[size()];
	}

	/** {@code pixels} at the size picked, rounded, never less than it was. */
	public static int px(int pixels) {
		return Math.max(pixels, Math.round(pixels * scale()));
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
			size = Math.clamp(Integer.parseInt(props.getProperty(KEY, "0").trim()), NORMAL, LARGEST);
		} catch (IOException | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the blow warning size; using Normal", e);
			size = NORMAL;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty(KEY, Integer.toString(size));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: blow warning size (0 normal, 1 large, 2 largest)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the blow warning size", e);
		}
	}
}
