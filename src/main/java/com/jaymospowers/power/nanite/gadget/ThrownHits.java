package com.jaymospowers.power.nanite.gadget;

import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * Thrown gadgets: the game finds what a thrown thing hits by where its path goes into a creature, so one that's already
 * inside a creature when a tick starts (it got there between two ticks, in the little allowance around the creature)
 * flies straight through it. A dart thrown from about nine blocks did that every time. This finds the creature it's in.
 */
final class ThrownHits {
	private ThrownHits() {
	}

	/** How far around a creature still counts as hitting it (the most the game allows a thrown thing). */
	private static final double MARGIN = 0.3;

	/** The creature (or player) the projectile is already inside, nearest the middle first; null if none. */
	static Entity inside(final Projectile projectile, final Predicate<Entity> canHit) {
		final Vec3 at = projectile.position();
		Entity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Entity entity : projectile.level().getEntities(projectile, projectile.getBoundingBox().inflate(MARGIN + 0.5), canHit)) {
			if (entity.getBoundingBox().inflate(MARGIN).contains(at)) {
				final double distance = entity.getBoundingBox().getCenter().distanceToSqr(at);
				if (distance < bestDistance) {
					best = entity;
					bestDistance = distance;
				}
			}
		}
		return best;
	}
}
