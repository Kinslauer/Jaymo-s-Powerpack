package com.jaymoskingdoms.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashSet;
import java.util.Map;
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
 * Kingdoms' held wheels (the shape wheel, the horse wheel) follow Jaymo's Powers' Wheels setting ({@code WheelMode.tap},
 * Andy's accessibility picks, 2026-12-19): with Tap to open, a tap opens a wheel and it stays open, and a second tap of its
 * key does what letting go does. Letting go of the press that opened it never reaches the wheel; a press of its key made
 * while it's open lets that release through, and {@link #letGo}, polled in place of {@link HeldKeys#up}, says yes only for
 * that second release. Without Powers: held, as before.
 */
public final class WheelTap {
	private static final MethodHandle TAP;
	private static final Map<Screen, Set<InputConstants.Key>> PRESSED = new WeakHashMap<>();

	static {
		MethodHandle tap = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				tap = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.WheelMode"), "tap",
					MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				tap = null;
			}
		}
		TAP = tap;
	}

	/** A screen held open by a key: which key, or null when it wasn't opened by holding one. */
	public interface Wheel {
		InputConstants.@Nullable Key wheelKey();
	}

	private WheelTap() {
	}

	/** Whether the player has wheels open on a tap. */
	public static boolean tap() {
		if (TAP == null) {
			return false;
		}
		try {
			return (boolean)TAP.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/** Polled by a wheel open on {@code key}: whether to act as if its key was let go now. */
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

	private static boolean passes(Screen screen, InputConstants.Key key) {
		if (!tap() || !key.equals(((Wheel)screen).wheelKey())) {
			return true;
		}
		Set<InputConstants.Key> pressed = PRESSED.get(screen);
		return pressed != null && pressed.remove(key);
	}
}
