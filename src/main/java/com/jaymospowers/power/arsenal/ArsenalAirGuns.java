package com.jaymospowers.power.arsenal;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.OldGuns;
import com.jaymospowers.core.Powers;
import com.jaymospowers.mortal.AirCombo;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

/**
 * Guns in the air (stylish combat, Andy's pick {@code ar-air-guns}): "Firing a pistol, flintlock or bow mid air combo
 * holds you up briefly and keeps the foe juggled. Each shot during an air combo counts as a juggle hit and slows your
 * fall, up to 4 shots; then you drop."
 * <ul>
 * <li>An Arsenal in the air with a foe up in their combo ({@link AirCombo#inCombo}) who looses a shot from a ranged weapon
 * in hand (a bow, crossbow, trident, flintlock or other gun) is held up a moment ({@link #LIFT}), up to {@link #MOST_SHOTS}
 * shots till they touch ground again; after that they fall as ever.</li>
 * <li>Such a shot that strikes a foe up in their combo juggles it as a blow would ({@link AirCombo#shotJuggle}).</li>
 * </ul>
 */
public final class ArsenalAirGuns {
	// ===== the knobs ================================================================================================
	/** Shots that hold you up in one air time, and how hard each one lifts (blocks per tick upward). */
	static final int MOST_SHOTS = 4;
	static final double LIFT = 0.3;
	// ================================================================================================================

	/** Shots loosed in this air time. */
	private static final Map<UUID, Integer> SHOTS = new HashMap<>();
	/** Shots in flight that were loosed in an air combo. */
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
				AirCombo.shotJuggle(player, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.onGround() || player.isInWater() || player.isPassenger()) {
					SHOTS.remove(player.getUUID());
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SHOTS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOTS.clear();
			AIR_SHOTS.clear();
		});
	}

	/** Whether {@code stack} is a ranged weapon that shoots (not a thrown blade or a power's own). */
	static boolean gun(ItemStack stack) {
		return ArsenalFar.heldShot(stack) || OldGuns.is(stack) || BodyWeapons.kind(stack) == BodyWeapons.Kind.PISTOL;
	}

	private static void fired(ServerPlayer player, Projectile projectile) {
		if (!Powers.has(player, ArsenalPower.INSTANCE) || player.onGround() || player.isInWater() || player.isPassenger()
			|| !gun(player.getMainHandItem()) && !gun(player.getOffhandItem()) || !AirCombo.inCombo(player)) {
			return;
		}
		AIR_SHOTS.put(projectile, true);
		if (SHOTS.merge(player.getUUID(), 1, Integer::sum) <= MOST_SHOTS) {
			AirCombo.hover(player, LIFT);
		}
	}
}
