package com.jaymospowers.client.wounds;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Knockout;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Spawns floating sleep Z particles ({@link Knockout#SLEEP_Z}) above unconscious knocked-out NPCs so players can
 * immediately tell they are knocked out rather than dead.
 */
public final class SleepZClient {
	/** Ticks between each floating Z per unconscious NPC, and max distance (blocks) to emit them. */
	private static final int EVERY_TICKS = 16;
	private static final double RANGE_SQ = 32.0 * 32.0;

	private SleepZClient() {
	}

	public static void init() {
		SleepZParticle.register();
		ClientTickEvents.END_CLIENT_TICK.register(SleepZClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		Player viewer = minecraft.player;
		if (level == null || viewer == null || minecraft.isPaused()) {
			return;
		}
		long now = level.getGameTime();
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || living instanceof Player) {
				continue;
			}
			if (!living.hasAttached(Downed.KNOCKED) || Carry.isCarried(living)) {
				continue;
			}
			if (living.distanceToSqr(viewer) > RANGE_SQ) {
				continue;
			}
			if (Math.floorMod(now + living.getId() * 7L, EVERY_TICKS) != 0L) {
				continue;
			}
			double ox = (level.getRandom().nextDouble() - 0.5) * 0.22;
			double oz = (level.getRandom().nextDouble() - 0.5) * 0.22;
			level.addParticle(Knockout.SLEEP_Z, living.getX() + ox, living.getY() + 0.55, living.getZ() + oz, 0.0, 0.02, 0.0);
		}
	}
}
