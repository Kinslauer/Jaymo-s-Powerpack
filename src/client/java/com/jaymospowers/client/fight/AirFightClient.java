package com.jaymospowers.client.fight;

import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.FightModules;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Local-player movement feel for the air game ({@link AirFight}): holds the plunge hang and dive smoothly on the
 * client, tempers air steering during aerial slashes, and holds the attacker up near a foe hanging at the top of a
 * launch or juggle.
 */
final class AirFightClient {
	private AirFightClient() {
	}

	static void init() {
		if (!FightModules.AIR_COMBAT) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(AirFightClient::tick);
	}

	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null || !player.isAlive() || player.onGround() || player.isInWater() || player.isPassenger()) {
			return;
		}
		if (FightModules.plungeOn()) {
			Long plungeStart = player.getAttached(AirFight.PLUNGE_START);
			if (plungeStart != null) {
				long age = client.level.getGameTime() - plungeStart;
				if (age >= 0 && age < AirFight.PLUNGE_HANG) {
					player.setDeltaMovement(Vec3.ZERO);
				} else if (age >= AirFight.PLUNGE_HANG) {
					double frac = Mth.clamp((age - AirFight.PLUNGE_HANG) / 8.0, 0.0, 1.0);
					double dy = Mth.lerp(frac, AirFight.PLUNGE_SPEED_MIN, AirFight.PLUNGE_SPEED_MAX);
					player.setDeltaMovement(0.0, dy, 0.0);
				}
				return;
			}
		}
		if (FightModules.airSlashOn()) {
			Long aerialUntil = player.getAttached(AirFight.AERIAL_UNTIL);
			if (aerialUntil != null && aerialUntil - client.level.getGameTime() > AirFight.AERIAL_EASE_TICKS) {
				Vec3 v = player.getDeltaMovement();
				if (v.y < -0.12) {
					player.setDeltaMovement(v.x, v.y * 0.82, v.z);
				}
			}
		}
		// Hold the attacker up near a launched/juggled foe hanging at the top of its arc.
		if (!player.getAbilities().flying && !player.onClimbable() && player.getDeltaMovement().y < -AirFight.HOLD_FALL) {
			Integer me = player.getId();
			if (!client.level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AirFight.HOLD_REACH),
				e -> e != player && e.isAlive() && me.equals(e.getAttached(AirFight.HANG_BY))).isEmpty()) {
				Vec3 v = player.getDeltaMovement();
				player.setDeltaMovement(v.x, -AirFight.HOLD_FALL, v.z);
				player.resetFallDistance();
			}
		}
	}
}
