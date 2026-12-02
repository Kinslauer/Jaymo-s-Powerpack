package com.jaymospowers.client.aether;

import com.jaymospowers.client.LowEndMode;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;

/**
 * (Evenfall picks, patch 3; Andy: "the visual of endless clouds while looking down from the aether is what im after") The
 * Cloud Sea's overcast is blocks, so seen from an Aether island it stops at the render distance and the sky shows past it.
 * While the camera is up through the overcast, the game's own cloud layer is moved down into it ({@code CloudFloorMixin}):
 * near you it sits hidden inside the solid overcast, and past the overcast's edge it carries the floor of heaped cloud on
 * out to the cloud distance, lit as the game lights its clouds (white at noon, gold at sunset, grey-blue at night).
 * <p>
 * It follows the cloud setting (off: no floor), is off in low-end mode, and leaves shader packs their own clouds (it only
 * moves the game's layer; a pack that draws its own isn't touched). Kingdoms' layered decks stand in for the game's clouds
 * elsewhere; while the floor is up they let the game's layer through ({@link #PROPERTY}).
 */
public final class CloudFloor {
	// ---- tuning ----
	/** How far under the overcast's top the cloud layer's own top sits (blocks; the game's clouds are 4 thick). */
	static final double SINK = 2.0, THICKNESS = 4.0;
	/** Tells Kingdoms' cloud decks to let the game's cloud layer draw ("on") or not. */
	public static final String PROPERTY = "jaymos.cloudFloor";

	private static boolean active;

	private CloudFloor() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(CloudFloor::tick);
	}

	/** Whether the floor is up this frame. */
	public static boolean active() {
		return active;
	}

	/** The cloud layer's height (its bottom) for the game's cloud renderer: the floor's while it's up, else the game's own. */
	public static float height(float own) {
		return active ? (float) (AetherVeil.overcastTop() - SINK - THICKNESS) : own;
	}

	private static void tick(Minecraft minecraft) {
		boolean now = minecraft.level != null && AetherVeil.overOvercast() && minecraft.options.getCloudStatus() != CloudStatus.OFF && !LowEndMode.on();
		if (now != active) {
			active = now;
			System.setProperty(PROPERTY, now ? "on" : "off");
			// the game rebuilds its cloud mesh when the camera crosses the layer; a jump of the layer itself needs telling
			minecraft.levelRenderer.cloudRenderer().markForRebuild();
		}
	}
}
