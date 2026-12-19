package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * How the wheels open (Andy's accessibility picks, 2026-12-19: "Wheels: Hold (as now) or Tap"). Hold: a wheel is open while
 * its key is held, and letting go opens or takes what's pointed at, as before. Tap: once a wheel opens it stays open after
 * the key is let go; point and click as always, and a second tap of the key does what letting go does in Hold (opens or
 * takes what's pointed at, or closes it), so nobody has to keep a key held down. A key whose tap does something of its own
 * (] repeats the last pick) still opens its wheel on a short press, as before.
 * <p>
 * Each held wheel is a {@link Wheel} and names the key it was opened with. Under Tap, letting go of the press that opened it
 * never reaches the wheel (it's swallowed here); a press of that key made while the wheel is open lets its release through,
 * and {@link #letGo}, which the wheels poll in place of {@link HeldKeys#up}, says yes only for that second release. Mouse
 * buttons count like keys. The ] wheel, the Rig's, the Z Fighter's two, Gravity's, the symbiote's, Web's, the nanites', and
 * Arsenal's two; Kingdoms' shape and horse wheels read {@link #tap} by reflection. The weapon wheel already stays open on a
 * tap. On the Settings page (Accessibility) and in Options, Accessibility; kept in
 * {@code config/jaymospowers-wheels.properties}.
 */
public final class WheelMode {
	private static final String FILE = "jaymospowers-wheels.properties", KEY = "tap";
	/** For each wheel open under Tap: the keys and buttons pressed since it opened and not yet let go. */
	private static final Map<Screen, Set<InputConstants.Key>> PRESSED = new WeakHashMap<>();
	private static boolean tap, loaded;

	/** A screen held open by a key: which key, or null when it wasn't opened by holding one (opened from another wheel). */
	public interface Wheel {
		InputConstants.@Nullable Key wheelKey();
	}

	private WheelMode() {
	}

	/** Whether wheels open on a tap and stay open. */
	public static boolean tap() {
		ensure();
		return tap;
	}

	public static void setTap(boolean on) {
		ensure();
		tap = on;
		save();
	}

	/**
	 * Polled by a wheel open on {@code key}: whether to act as if its key was let go now. In Hold, whenever the key is up. In
	 * Tap, only once the key has been pressed again with the wheel open and let go (once).
	 */
	public static boolean letGo(InputConstants.Key key) {
		if (!tap()) {
			return HeldKeys.up(key);
		}
		Screen screen = Minecraft.getInstance().gui.screen();
		Set<InputConstants.Key> pressed = screen == null ? null : PRESSED.get(screen);
		return pressed != null && HeldKeys.up(key) && pressed.remove(key);
	}

	/** Watches the keys and buttons on every held wheel (from the client's start). */
	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (!(screen instanceof Wheel)) {
				return;
			}
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
				pressed(s, InputConstants.getKey(event));
				return true;
			});
			ScreenKeyboardEvents.allowKeyRelease(screen).register((s, event) -> passes(s, InputConstants.getKey(event)));
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
				pressed(s, InputConstants.Type.MOUSE.getOrCreate(event.button()));
				return true;
			});
			ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> passes(s, InputConstants.Type.MOUSE.getOrCreate(event.button())));
		});
	}

	private static void pressed(Screen screen, InputConstants.Key key) {
		if (tap() && key.equals(((Wheel)screen).wheelKey())) {
			PRESSED.computeIfAbsent(screen, s -> new HashSet<>()).add(key);
		}
	}

	/** Whether a release reaches the wheel: under Tap, not the release of the press that opened it. */
	private static boolean passes(Screen screen, InputConstants.Key key) {
		if (!tap() || !key.equals(((Wheel)screen).wheelKey())) {
			return true;
		}
		Set<InputConstants.Key> pressed = PRESSED.get(screen);
		return pressed != null && pressed.remove(key);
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
			tap = Boolean.parseBoolean(props.getProperty(KEY, "false").trim());
		} catch (IOException | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the wheels setting; holding to open", e);
			tap = false;
		}
	}

	private static void save() {
		Properties props = new Properties();
		props.setProperty(KEY, Boolean.toString(tap));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: wheels open on a tap and stay open (true) or while held (false)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the wheels setting", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
