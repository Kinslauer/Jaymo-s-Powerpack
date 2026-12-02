package com.jaymoskingdoms.client;

import com.jaymoskingdoms.TaleBeats;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * A tale's hum ({@link TaleBeats.Hum}): on a still night by the stone the screen hums faintly (a fine tremor, under the
 * quake's rumble: {@code CalamitiesClient}) and the stars look closer ({@code StarsHumMixin}), for a while.
 */
public final class TaleBeatsClient {
	/** The tremor at full hum, in degrees: below what starts a quake's rumble. */
	private static final float TREMOR = 0.07F;
	private static int left;
	/** How far into the hum we are, 0 to 1, eased in and out. */
	public static float hum;

	private TaleBeatsClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TaleBeats.Hum.TYPE, (payload, context) -> left = Math.max(left, payload.ticks()));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level == null) {
				left = 0;
				hum = 0.0F;
				return;
			}
			if (minecraft.isPaused()) {
				return;
			}
			if (left > 0) {
				left--;
			}
			hum += ((left > 0 ? 1.0F : 0.0F) - hum) * 0.02F;
			if (hum < 0.002F) {
				hum = 0.0F;
			}
		});
	}

	/** The tremor the hum puts in the view now. */
	public static float tremor() {
		return hum * TREMOR;
	}
}
