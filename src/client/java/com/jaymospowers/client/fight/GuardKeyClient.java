package com.jaymospowers.client.fight;

import com.jaymospowers.client.JaymosPowersClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * The guard key (F): it alone holds up your shield or your weapon's guard ({@link GuardClient}); right click raises neither. And the powers' own guards
 * and counters read it ({@link #down}, {@link #pressed}): Time Flow's counter, the web shield, the Z Fighter's and the Darktide guard, the
 * Arsenal's stance button, the nanite wall. It acts in combat mode only ({@link FightModeClient#active}), where it
 * keeps F from swapping your hands; out of combat mode F is vanilla's swap-hands and nothing else.
 */
public final class GuardKeyClient {
	private static @Nullable KeyMapping key;
	/** Presses of the key this tick, taken once at the start of the tick so every reader sees the same ones. */
	private static int presses;
	/** Whether the key was down at the start of last tick (a held key's auto-repeat isn't a press). */
	private static boolean keyWasDown;

	private GuardKeyClient() {
	}

	public static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.guard", InputConstants.KEY_F, JaymosPowersClient.CATEGORY));
		// (before the clicks made with it are read: GrabKeyClient)
		ClientTickEvents.START_CLIENT_TICK.register(GrabKeyClient.FIRST, GuardKeyClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		KeyMapping k = key;
		presses = 0;
		if (k == null) {
			return;
		}
		boolean held = k.isDown();
		while (k.consumeClick()) {
			if (!keyWasDown) {
				presses++;
			}
		}
		keyWasDown = held;
		if (live() && k.same(minecraft.options.keySwapOffhand)) {
			// (in combat mode F is the guard's, not the swap's)
			while (minecraft.options.keySwapOffhand.consumeClick()) {
				// dropped
			}
		}
	}

	private static boolean live() {
		return Minecraft.getInstance().player != null && FightModeClient.active();
	}

	/** The key's mapping (hints name its binding), or null before {@link #init}. */
	public static @Nullable KeyMapping key() {
		return key;
	}

	/** Whether the guard key is held, where it acts. */
	public static boolean down() {
		KeyMapping k = key;
		return k != null && k.isDown() && live();
	}

	/** Whether the guard key went down this tick (for a counter: one press, one counter), where it acts. */
	public static boolean pressed() {
		return presses > 0 && live();
	}
}
