package com.jaymospowers.power.arsenal;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.OldGuns;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.AirFight;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Guns in the air: firing a firearm, flintlock, bow or crossbow mid-air holds an Arsenal user suspended as long as they
 * keep shooting, and keeps struck airborne foes juggled via {@link AirFight#shotJuggle}.
 */
public final class ArsenalAirGuns {
	/** Upward hold velocity when firing mid-air (blocks per tick). */
	static final double LIFT = 0.22;

	/** Shots in flight that were loosed mid-air. */
	private static final Map<Entity, Boolean> AIR_SHOTS = new WeakHashMap<>();

	private ArsenalAirGuns() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer player) {
				fired(player, projectile);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getDirectEntity() instanceof Projectile projectile && AIR_SHOTS.remove(projectile) != null
				&& projectile.getOwner() instanceof ServerPlayer player && entity != player && entity.isAlive()) {
				AirFight.shotJuggle(player, entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> AIR_SHOTS.clear());
	}

	/** Whether {@code stack} is a ranged weapon that shoots (not a thrown blade or a power's own). */
	public static boolean gun(ItemStack stack) {
		return ArsenalFar.heldShot(stack) || OldGuns.is(stack) || BodyWeapons.kind(stack) == BodyWeapons.Kind.PISTOL;
	}

	/** Holds {@code player} suspended in mid-air for a shot. */
	public static void suspend(ServerPlayer player) {
		if (!Powers.has(player, ArsenalPower.INSTANCE) || player.onGround() || player.isInWater() || player.isPassenger()) {
			return;
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.85, Math.max(v.y, LIFT), v.z * 0.85);
		player.resetFallDistance();
		player.syncVelocity = true;
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
	}

	private static void fired(ServerPlayer player, Projectile projectile) {
		if (!Powers.has(player, ArsenalPower.INSTANCE) || player.onGround() || player.isInWater() || player.isPassenger()
			|| !gun(player.getMainHandItem()) && !gun(player.getOffhandItem())) {
			return;
		}
		AIR_SHOTS.put(projectile, true);
		suspend(player);
	}
}
