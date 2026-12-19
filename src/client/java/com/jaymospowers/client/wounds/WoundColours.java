package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Andy's Visceral pick (2026-12-01): "colour-blind body panel". An option (a button under the body screen) that draws
 * the wounds doll ({@link WoundsHud}) and the body screen ({@link BodyScreen}) in colours that read for colour-blind
 * players (Okabe and Ito's: sky blue whole, yellow, orange, vermillion), with a mark on each state as well as a colour:
 * one dot a little hurt, two badly, a row of three nearly gone. A festering mark turns blue. Kept per player in the config
 * folder. Since Andy's accessibility pick b4 (2026-12-19) the same switch also sets the fight's colours
 * ({@code client/combat/CombatColours}).
 */
public final class WoundColours {
	/** Colour-blind colours by fraction: above 0.75, 0.5-0.75, 0.25-0.5, above 0 (RGB). */
	static final int CB_GOOD = 0x56B4E9, CB_FAIR = 0xF0E442, CB_POOR = 0xE69F00, CB_BAD = 0xD55E00, CB_FESTER = 0x0072B2;
	/** The marks' colour. */
	static final int MARK = 0xFF000000;
	private static final String FILE = "jaymospowers-wound-colours.properties", KEY = "colour_blind";

	private static boolean loaded, on;

	private WoundColours() {
	}

	/** Whether the colour-blind colours and marks are on. */
	public static boolean on() {
		if (!loaded) {
			loaded = true;
			load();
		}
		return on;
	}

	public static void toggle() {
		on = !on();
		save();
	}

	/** The colour for a part {@code fraction} whole, either palette. */
	static int colour(float fraction) {
		if (!on()) {
			return BodyScreen.colour(fraction);
		}
		if (fraction > 0.75F) {
			return CB_GOOD;
		}
		if (fraction > 0.5F) {
			return CB_FAIR;
		}
		if (fraction > 0.25F) {
			return CB_POOR;
		}
		return fraction > 0.0F ? CB_BAD : WoundsHud.GONE;
	}

	/** How many dots mark a part {@code fraction} whole: none whole, 1, 2, 3 (none when gone: it's black). */
	static int dots(float fraction) {
		return fraction > 0.75F || fraction <= 0.0F ? 0 : fraction > 0.5F ? 1 : fraction > 0.25F ? 2 : 3;
	}

	/** With the option on, marks the box from (x0, y0) to (x1, y1) for a part {@code fraction} whole: dots down its middle, {@code size} pixels each. */
	static void mark(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float fraction, int size, int alpha) {
		int n = on() ? dots(fraction) : 0;
		if (n == 0) {
			return;
		}
		int cx = (x0 + x1 - size) / 2;
		int step = size + Math.max(1, size / 2);
		int total = n * size + (n - 1) * (step - size);
		if (total > y1 - y0) {
			step = size;
			total = n * size;
		}
		int y = (y0 + y1 - total) / 2;
		for (int i = 0; i < n; i++) {
			graphics.fill(cx, y + i * step, cx + size, y + i * step + size, (alpha << 24) | (MARK & 0xFFFFFF));
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty(KEY, Boolean.toString(on));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: the wounds doll and body screen in colour-blind colours, with marks");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the wound colours setting", e);
		}
	}

	private static void load() {
		Path path = file();
		if (!Files.isRegularFile(path)) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(path)) {
			props.load(in);
			on = Boolean.parseBoolean(props.getProperty(KEY, "false").trim());
		} catch (IOException | IllegalArgumentException e) {
			on = false;
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
