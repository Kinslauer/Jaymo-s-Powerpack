package com.jaymospowers.client.finisher;

import com.jaymospowers.core.finisher.Finishers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * The walk in before a finisher (Dege's pick: "walk in over a few ticks, then the move begins"): the server picks the
 * spot ({@link Finishers#APPROACH}) and this client walks its own player there at a walk, facing the one it's for, so
 * the legs, the camera and everyone watching see a walk. Their keys do nothing meanwhile (rooted). The server begins
 * the move once they're there, or puts them there if they never get there.
 */
public final class FinisherApproach {
	private FinisherApproach() {
	}

	public static void register() {
		// before the player moves this tick, so the step is this tick's own (and its legs walk)
		ClientTickEvents.START_CLIENT_TICK.register(FinisherApproach::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return;
		}
		Finishers.Approach approach = player.getAttached(Finishers.APPROACH);
		if (approach == null) {
			return;
		}
		Entity body = minecraft.level.getEntity(approach.target());
		if (body != null) {
			float yaw = (float) (Mth.atan2(body.getZ() - player.getZ(), body.getX() - player.getX()) * Mth.RAD_TO_DEG) - 90.0F;
			player.setYRot(yaw);
			player.setYHeadRot(yaw);
		}
		player.setSprinting(false);
		double dx = approach.x() - player.getX(), dz = approach.z() - player.getZ();
		double off = Math.sqrt(dx * dx + dz * dz);
		double step = Math.min(Finishers.WALK_SPEED, off);
		// (rooted, so this is all that moves them; the ground's grip takes it off again after the move)
		player.setDeltaMovement(off < 1.0E-3 ? 0.0 : dx / off * step, player.getDeltaMovement().y, off < 1.0E-3 ? 0.0 : dz / off * step);
	}
}
