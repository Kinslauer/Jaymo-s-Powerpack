package com.jaymospowers.core.finisher;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Presses the takedown for {@code test/SceneShots}, as the client's packet would. */
public final class AmbushShots {
	private AmbushShots() {
	}

	public static void press(ServerPlayer player, LivingEntity body, boolean spare) {
		Ambushes.begin(player.level(), player, body, spare);
	}
}
