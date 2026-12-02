package com.jaymoskingdoms.storm;

import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The nearest other foe to jump to: alive, open to attack, not the caster, not the one jumped from, and passing
 * {@code foe}. Ported from Stormcaller's NearestTarget (MIT, Drehverschluss), which picked the target of its Forked Spark
 * passive through Spell Engine's area lookup; here it is a plain search, so the lightning Sorcerer's Forked Spark works with
 * or without Spell Engine ({@link StormShock#forkedSpark}).
 */
public final class NearestTarget {
	private NearestTarget() {
	}

	/** The nearest body within {@code range} of {@code origin} that may be jumped to, or null. */
	public static @Nullable LivingEntity nearest(ServerLevel level, LivingEntity caster, @Nullable Entity from, Vec3 origin, double range,
		Predicate<LivingEntity> foe) {
		LivingEntity best = null;
		double bestDistance = range * range;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(range))) {
			if (e == from || e == caster || !e.isAlive() || !e.isAttackable() || e.isSpectator() || !foe.test(e)) {
				continue;
			}
			double distance = e.distanceToSqr(origin);
			if (distance <= bestDistance) {
				best = e;
				bestDistance = distance;
			}
		}
		return best;
	}
}
