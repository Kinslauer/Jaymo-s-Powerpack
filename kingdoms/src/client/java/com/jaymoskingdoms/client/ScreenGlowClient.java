package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ScreenGlow;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** What the server outlined on this screen alone ({@link ScreenGlow}): each creature glows through walls till its time is up. */
public final class ScreenGlowClient {
	/** Entity id to the game time its glow ends. */
	private static final Map<Integer, Long> UNTIL = new HashMap<>();

	private ScreenGlowClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ScreenGlow.Show.TYPE, (payload, context) -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) {
				return;
			}
			long until = level.getGameTime() + payload.ticks();
			for (int id : payload.ids()) {
				UNTIL.merge(id, until, Math::max);
			}
			if (UNTIL.size() > 512) {
				long now = level.getGameTime();
				UNTIL.values().removeIf(t -> t <= now);
			}
		});
	}

	/** Whether {@code entity} glows on this screen now. */
	public static boolean glows(Entity entity) {
		Long until = UNTIL.get(entity.getId());
		return until != null && entity.level().getGameTime() <= until;
	}
}
