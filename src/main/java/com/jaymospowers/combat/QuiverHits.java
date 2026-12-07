package com.jaymospowers.combat;

import com.jaymospowers.core.LimbBoxes;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Direct hits to the quiver hitbox on a skeleton's or player's back ({@link LimbBoxes#quiverBox}):
 * damages the quiver specifically, breaking it if durability runs out, spilling its arrows and stopping them from firing.
 * Dispatches to Kitchen (players) and Kingdoms (skeletons) via Fabric Loader's object share so Powers keeps no compile dependency on either.
 */
public final class QuiverHits {
	private static final String SHARE_PLAYER_DAMAGE = "jaymos:damage_player_quiver";
	private static final String SHARE_SKELETON_DAMAGE = "jaymos:damage_skeleton_quiver";
	/** Margin (ray fraction) so a blow skimming the quiver's edge against the back still counts as hitting the quiver. */
	private static final double FIRST_MARGIN = 0.03;
	/** Max distance (blocks) from a projectile's impact point to the quiver box when approaching from behind. */
	private static final double PROJECTILE_DIST = 0.25;

	private QuiverHits() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(QuiverHits::afterDamage);
	}

	@SuppressWarnings("unchecked")
	private static void afterDamage(LivingEntity target, DamageSource source, float baseDamage, float damage, boolean blocked) {
		if (blocked || damage <= 0.0F || !target.isAlive() || !(target.level() instanceof ServerLevel)) {
			return;
		}
		Entity direct = source.getDirectEntity();
		Entity by = source.getEntity();
		if (direct == null && by == null) {
			return;
		}
		LimbBoxes.Box qBox = LimbBoxes.quiverBox(target);
		if (qBox == null || !hitQuiver(target, qBox, direct, by)) {
			return;
		}
		String key = target instanceof Player ? SHARE_PLAYER_DAMAGE : SHARE_SKELETON_DAMAGE;
		Object fn = FabricLoader.getInstance().getObjectShare().get(key);
		if (fn instanceof BiConsumer<?, ?> consumer) {
			((BiConsumer<LivingEntity, Object[]>) consumer).accept(target, new Object[] {damage, qBox.center()});
		}
	}

	/** Whether this attack specifically struck {@code qBox} on {@code target}'s back before striking the front/other body parts. */
	private static boolean hitQuiver(LivingEntity target, LimbBoxes.Box qBox, Entity direct, Entity by) {
		if (by instanceof Player attacker && direct == by) {
			Vec3 eye = attacker.getEyePosition();
			Vec3 end = eye.add(attacker.getLookAngle().scale(16.0));
			return rayHitsQuiverFirst(target, qBox, eye, end);
		}
		if (direct != null && !(direct instanceof LivingEntity)) {
			Vec3 pos = direct.position();
			Vec3 vel = direct.getDeltaMovement();
			if (vel.lengthSqr() > 1.0E-6) {
				Vec3 dir = vel.normalize();
				if (rayHitsQuiverFirst(target, qBox, pos.subtract(dir.scale(1.5)), pos.add(dir.scale(1.5)))) {
					return true;
				}
			}
			Vec3 forward = Vec3.directionFromRotation(0.0F, target.yBodyRot);
			return pos.subtract(target.position()).dot(forward) < 0.05 && qBox.distance(pos) <= PROJECTILE_DIST;
		}
		if (by instanceof LivingEntity attacker && direct == by) {
			Vec3 forward = Vec3.directionFromRotation(0.0F, target.yBodyRot);
			if (attacker.position().subtract(target.position()).dot(forward) > -0.15) {
				return false;
			}
			Vec3 eye = attacker.getEyePosition();
			Vec3 end = qBox.center().add(qBox.center().subtract(eye).normalize().scale(2.0));
			return rayHitsQuiverFirst(target, qBox, eye, end);
		}
		return false;
	}

	private static boolean rayHitsQuiverFirst(LivingEntity target, LimbBoxes.Box qBox, Vec3 from, Vec3 to) {
		double qAt = qBox.clip(from, to);
		if (qAt < 0.0) {
			return false;
		}
		for (LimbBoxes.Box body : LimbBoxes.of(target)) {
			double at = body.clip(from, to);
			if (at >= 0.0 && at + FIRST_MARGIN < qAt) {
				return false;
			}
		}
		return true;
	}
}
