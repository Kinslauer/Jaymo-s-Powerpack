package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LifeMarks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The client half of {@link LifeMarks}: the life the server says the player is on goes to Ember's Atlas's map
 * ({@link EmbersLives}) when it's loaded; without it there is no map of the player's own to wipe.
 */
final class LifeMarksClient {
	private static final boolean EMBERS = FabricLoader.getInstance().isModLoaded("embersatlas");
	private static boolean broken;

	private LifeMarksClient() {
	}

	static void register() {
		if (!EMBERS) {
			return;
		}
		ClientPlayNetworking.registerGlobalReceiver(LifeMarks.Life.TYPE, (payload, context) -> EmbersLives.life(payload.id()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> EmbersLives.left());
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (broken) {
				return;
			}
			try {
				EmbersLives.tick(minecraft);
			} catch (Throwable t) {
				broken = true;
				JaymosKingdoms.LOGGER.warn("Ember's Atlas life markers turned off", t);
			}
		});
	}
}
