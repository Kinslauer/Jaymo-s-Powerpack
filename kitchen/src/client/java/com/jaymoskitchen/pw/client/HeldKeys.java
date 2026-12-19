package com.jaymoskitchen.pw.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import org.lwjgl.sdl.SDLMouse;

/**
 * Whether a key is physically held right now, read from the keyboard or the mouse itself, for code that can't trust a
 * mapping's own down state (a wheel let go of while a screen had the keys, a key two mappings share). Andy's accessibility
 * pick i2 (2026-12-19): these checks used to read keyboard keys only, so a hold bound to a mouse button (a side button, say)
 * never counted as held; now a mouse button counts like any key.
 */
public final class HeldKeys {
	private HeldKeys() {
	}

	/** Whether {@code key} is a keyboard key or a mouse button this can read (not unbound). */
	public static boolean readable(InputConstants.Key key) {
		return key.getType() == InputConstants.Type.KEYBOARD && key.getValue() > 0 || key.getType() == InputConstants.Type.MOUSE && key.getValue() > 0;
	}

	/** Whether {@code key} (a keyboard key or a mouse button) is held down right now; false when unbound. */
	public static boolean down(InputConstants.Key key) {
		if (key.getType() == InputConstants.Type.KEYBOARD) {
			return key.getValue() > 0 && InputConstants.isKeyDown(key.getValue());
		}
		if (key.getType() == InputConstants.Type.MOUSE && key.getValue() > 0 && key.getValue() <= 32) {
			// (the game reads its input through SDL: a mouse button's number is SDL's, 1 the left, and its bit in the state 1 lower)
			return (SDLMouse.SDL_GetMouseState((java.nio.FloatBuffer) null, (java.nio.FloatBuffer) null) & 1 << key.getValue() - 1) != 0;
		}
		return false;
	}

	/** Whether {@code mapping}'s own key or button, as bound now, is held down right now. */
	public static boolean down(KeyMapping mapping) {
		return down(KeyMappingHelper.getBoundKeyOf(mapping));
	}

	/** Whether {@code key} can be read and is up: a held wheel's key let go. */
	public static boolean up(InputConstants.Key key) {
		return readable(key) && !down(key);
	}
}
