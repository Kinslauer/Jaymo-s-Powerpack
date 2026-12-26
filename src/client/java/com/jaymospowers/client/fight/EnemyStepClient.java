package com.jaymospowers.client.fight;

import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.FightModules;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Enemy step on the new fight core ({@link AirFight}): a fresh Jump press in mid-air by anyone with flight or a double
 * jump ({@link AirFight#canFollow}), within {@link AirFight#STEP_REACH} of a {@link AirFight#STEPPABLE} foe in a combo,
 * kicks off it ({@link AirFight#STEP_LIFT}) and tells the server to reset its juggles. {@link #takes} lets the double
 * jump and steam jet leave that press alone so they remain available for the next press.
 */
public final class EnemyStepClient {
	private static final int AIR_TICKS = 3;

	private static boolean wasJump, decided;
	private static int air, decidedTick = Integer.MIN_VALUE;

	private EnemyStepClient() {
	}

	static void init() {
		if (!FightModules.ENEMY_STEP) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) {
				wasJump = false;
				air = 0;
				decidedTick = Integer.MIN_VALUE;
			} else {
				takes(client.player);
			}
		});
	}

	/** True if this tick's Jump press was claimed by an enemy step. Idempotent within one tick. */
	public static boolean takes(LocalPlayer player) {
		if (!FightModules.enemyStepOn()) {
			return false;
		}
		if (player.tickCount == decidedTick) {
			return decided;
		}
		decidedTick = player.tickCount;
		decided = false;
		Minecraft client = Minecraft.getInstance();
		boolean down = client.gui.screen() == null && client.options.keyJump.isDown();
		boolean pressed = down && !wasJump;
		wasJump = down;
		if (player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying
			|| player.isPassenger() || player.onClimbable()) {
			air = 0;
			return false;
		}
		air++;
		if (!pressed || air < AIR_TICKS || !AirFight.canFollow(player) || !ClientPlayNetworking.canSend(AirFight.Step.TYPE)) {
			return false;
		}
		LivingEntity foe = nearestSteppable(player);
		if (foe == null) {
			return false;
		}
		Vec3 cur = player.getDeltaMovement();
		player.setDeltaMovement(cur.x * 0.85, Math.max(cur.y, AirFight.STEP_LIFT), cur.z * 0.85);
		player.resetFallDistance();
		ClientPlayNetworking.send(new AirFight.Step(foe.getId()));
		decided = true;
		return true;
	}

	private static @Nullable LivingEntity nearestSteppable(LocalPlayer player) {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity foe : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AirFight.STEP_REACH),
			e -> e != player && e.isAlive() && Boolean.TRUE.equals(e.getAttached(AirFight.STEPPABLE)))) {
			double d = foe.distanceToSqr(player);
			if (d < bestDist) {
				bestDist = d;
				best = foe;
			}
		}
		return best;
	}
}
