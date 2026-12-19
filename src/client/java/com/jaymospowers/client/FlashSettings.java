package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Flashes (Andy's accessibility picks, 2026-12-19, row b1, after the Game Accessibility Guidelines: nothing should flash
 * or flicker fast, for players that bright or flickering light hurts or sets off). A row on the Settings page's Camera and
 * motion section: Full (as designed, the default), Soft or Off. It's its own switch: Reduced motion leaves it alone.
 * <ul>
 * <li><b>Full:</b> every flash as it was made.</li>
 * <li><b>Soft:</b> no whiteout stronger than {@link #SOFT_MOST}; impact frames are one soft dark beat (no white frame);
 * nothing that flickers or blinks changes faster than about three times a second ({@link #SOFT_HALF_TICKS} each way);
 * the danger sense's lightning holds each shape that long.</li>
 * <li><b>Off:</b> no whiteouts and no impact frames at all; the warnings themselves (the edge glow, the marks) stay,
 * steady.</li>
 * </ul>
 * Users: {@code BlastFx}, {@code BandFlashHud}, {@code ChronoTimeStopClient}, {@code ZFighterImpactFramesClient},
 * {@code IncomingBlowsClient}, {@code RigHud}, {@code RigHelmView}, and Kingdoms' {@code ShockwavesClient} by reflection
 * ({@link #flashShare}). Saved in {@code config/jaymospowers-flashes.properties}.
 */
public final class FlashSettings {
	public static final int FULL = 0, SOFT = 1, OFF = 2;
	/** The most of a whiteout (0-1 of the screen) Soft lets through. */
	public static final float SOFT_MOST = 0.66F;
	/** Soft's slowest-allowed flicker: each on or off lasts at least this many ticks (20 a second: under 3 changes a second each way). */
	public static final int SOFT_HALF_TICKS = 4;

	private static final String FILE = "jaymospowers-flashes.properties", KEY = "flashes";
	private static int mode = FULL;
	private static boolean loaded;

	private FlashSettings() {
	}

	/** {@link #FULL}, {@link #SOFT} or {@link #OFF}. */
	public static int mode() {
		ensure();
		return mode;
	}

	/**
	 * The setting as it acts: {@link #mode}, but at least {@link #SOFT} while the game's own Hide Lightning Flashes (Options,
	 * Accessibility) is on, so a player who asked the game to spare them flashes is spared ours too (Andy's accessibility
	 * picks, 2026-12-19). The Settings page still shows and steps {@link #mode} itself.
	 */
	public static int effective() {
		int set = mode();
		return set == FULL && net.minecraft.client.Minecraft.getInstance().options.hideLightningFlash().get() ? SOFT : set;
	}

	public static void setMode(int value) {
		ensure();
		mode = Math.clamp(value, FULL, OFF);
		save();
	}

	/** Whether flashes are softened or off. */
	public static boolean tamed() {
		return effective() != FULL;
	}

	/** A whiteout of {@code share} (0-1 of the screen) as this player sees it: as is, at most {@link #SOFT_MOST}, or none. */
	public static float flash(float share) {
		return switch (effective()) {
			case SOFT -> Math.min(share, SOFT_MOST);
			case OFF -> 0.0F;
			default -> share;
		};
	}

	/** The same for an alpha of 0-255. */
	public static int flashAlpha(int alpha) {
		return Math.round(flash(alpha / 255.0F) * 255.0F);
	}

	/** Kingdoms' way in (by reflection, so it needs no Powers on its build path): {@link #flash} of {@code share}. */
	public static float flashShare(float share) {
		return flash(share);
	}

	/**
	 * How many ticks each half of a blink that wants {@code halfTicks} gets: as asked at Full; at Soft and Off at least
	 * {@link #SOFT_HALF_TICKS}.
	 */
	public static int blinkHalf(int halfTicks) {
		return tamed() ? Math.max(halfTicks, SOFT_HALF_TICKS) : halfTicks;
	}

	/** Whether a blink with halves of {@code halfTicks} (softened by {@link #blinkHalf}) is in its lit half at {@code ticks}. */
	public static boolean blinkLit(long ticks, int halfTicks) {
		return Math.floorDiv(ticks, blinkHalf(halfTicks)) % 2 == 0;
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
			mode = Math.clamp(Integer.parseInt(props.getProperty(KEY, "0").trim()), FULL, OFF);
		} catch (IOException | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the flashes setting; using Full", e);
			mode = FULL;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty(KEY, Integer.toString(mode));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: flashes (0 full, 1 soft, 2 off)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the flashes setting", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
