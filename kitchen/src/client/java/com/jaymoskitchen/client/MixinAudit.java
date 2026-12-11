package com.jaymoskitchen.client;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.spongepowered.asm.mixin.MixinEnvironment;

/**
 * A start check for the client, off unless the game is launched with {@code -Djaymoskitchen.mixinAudit=true}. Once the
 * client is up it loads every class a mixin targets, so a mixin aimed at a method the game version lacks fails now, not
 * when a player first opens that screen. A server boot can't catch these: client mixins never load there. The game
 * closes after the check; the log says {@code Kitchen mixin audit passed} or {@code failed} with the cause.
 */
public final class MixinAudit {
	private MixinAudit() {
	}

	public static void init() {
		if (!Boolean.getBoolean("jaymoskitchen.mixinAudit")) {
			return;
		}
		ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> {
			try {
				MixinEnvironment.getCurrentEnvironment().audit();
				JaymosKitchen.LOGGER.info("Kitchen mixin audit passed");
			} catch (Throwable e) {
				JaymosKitchen.LOGGER.error("Kitchen mixin audit failed", e);
			}
			minecraft.stop();
		});
	}
}
