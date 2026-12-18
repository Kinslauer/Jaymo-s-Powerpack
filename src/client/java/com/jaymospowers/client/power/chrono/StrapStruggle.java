package com.jaymospowers.client.power.chrono;

import com.jaymospowers.client.StruggleKeys;
import com.jaymospowers.power.chrono.future.FutureWakeups;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Strapped down in the Frostborn lab ({@link FutureWakeups#STRAPPED}): each struggle key press is a heave against the straps. */
public final class StrapStruggle {
	private StrapStruggle() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.player != null && minecraft.player.hasAttached(FutureWakeups.STRAPPED) && StruggleKeys.pressed()) {
				ClientPlayNetworking.send(new FutureWakeups.Heave());
			}
		});
	}
}
