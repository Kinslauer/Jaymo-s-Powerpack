package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Javelins;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a gunman of the realms aims (a guard's handgonne, arquebus or musket, {@link EarlyGuns}; a folk musketeer's, {@link Muskets}),
 * after TaCZ Simple Enemy's soldiers (Dege, 2026-12-13; its ideas only, our own code):
 * <ul>
 * <li><b>Aim</b> ({@link #spread}): his ball strays less up close and more at the far end of his gun's reach, less the longer he
 * has held his foe in sight ({@link #STEADY_TICKS}), more while he walks and just after he was hurt.</li>
 * <li><b>Friends downrange</b> ({@link #friendInLine}): he won't fire while one his shot would spare ({@link Javelins#harms}: his own
 * side, the villagers and golems he keeps, a creative player) stands between him and his foe; he waits for a clear line.</li>
 * </ul>
 * Bows and crossbows keep their own (vanilla's and MCA's) aim.
 */
final class ShotSense {
	/** Spread at point blank and at the gun's furthest (a share of its own), held steady, walking, and hurt (shares again). */
	static final float NEAR = 0.6F, FAR = 1.4F, STEADY = 0.75F, MOVING = 1.35F, SHAKEN = 1.4F;
	/** Held in sight this long (ticks) is steady; seen again within {@link #GAP} ticks counts as held all along; hurt this recently shakes. */
	static final int STEADY_TICKS = 40, GAP = 15, SHAKEN_TICKS = 40;
	static final double MOVING_SPEED_SQR = 0.0025, LINE_WIDTH = 0.4;

	private static final class Held {
		@Nullable LivingEntity foe;
		long since, last;
	}

	private static final Map<Mob, Held> HELD = new WeakHashMap<>();

	private ShotSense() {
	}

	/** {@code shooter} has {@code foe} in sight now. */
	static void see(Mob shooter, LivingEntity foe, long now) {
		Held h = HELD.computeIfAbsent(shooter, m -> new Held());
		if (h.foe != foe || now - h.last > GAP) {
			h.foe = foe;
			h.since = now;
		}
		h.last = now;
	}

	/** The share of his gun's own stray {@code shooter}'s next shot at {@code foe} has, his gun reaching {@code furthest} blocks. */
	static float spread(Mob shooter, LivingEntity foe, double furthest) {
		long now = shooter.level().getGameTime();
		see(shooter, foe, now);
		double d = shooter.distanceTo(foe);
		float share = (float) Mth.lerp(Mth.clamp(d / Math.max(1.0, furthest), 0.0, 1.0), NEAR, FAR);
		Held h = HELD.get(shooter);
		if (h != null) {
			share *= Mth.lerp(Mth.clamp((now - h.since) / (float) STEADY_TICKS, 0.0F, 1.0F), 1.0F, STEADY);
		}
		if (shooter.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQR) {
			share *= MOVING;
		}
		if (shooter.getLastHurtByMobTimestamp() > 0 && shooter.tickCount - shooter.getLastHurtByMobTimestamp() < SHAKEN_TICKS) {
			share *= SHAKEN;
		}
		return share;
	}

	/** Whether one his shot would spare stands between {@code shooter} and {@code foe}. */
	static boolean friendInLine(ServerLevel level, Mob shooter, LivingEntity foe) {
		Vec3 eye = shooter.getEyePosition(), at = foe.getBoundingBox().getCenter();
		double reach = eye.distanceToSqr(at);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, at).inflate(1.0),
			c -> c != shooter && c != foe && c.isAlive() && !c.isSpectator() && !Javelins.harms(shooter, c))) {
			Vec3 hit = e.getBoundingBox().inflate(LINE_WIDTH).clip(eye, at).orElse(null);
			if (hit != null && eye.distanceToSqr(hit) < reach) {
				return true;
			}
		}
		return false;
	}
}
