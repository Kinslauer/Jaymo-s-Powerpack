package com.jaymospowers.power.nanite.wild;

import com.jaymospowers.power.web.WebSymbioteStrains;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Wild nanites and symbiotes are rivals (Andy's nanite mob pick s8): a wild swarm, a mob or player wild nanites are in, and
 * a symbiote of any kind (roaming, in a host, bonded) go for each other within {@link #RANGE}, and a rival's blows hurt
 * either (WebSymbioteStrains.rivals counts wild nanites as rivals of every symbiote). The winner takes in the loser: a
 * symbiote that kills wild nanites heals by what they had (WebAbsorb does the same for a symbiote the nanites kill),
 * the nanites streaming into it. A silver swarm never goes first.
 */
public final class WildRivals {
	private WildRivals() {
	}

	/** How near (blocks) a rival has to be to be gone for: the symbiotes' own. */
	public static final double RANGE = WebSymbioteStrains.RIVAL_RANGE;
	/** The winner heals this share of the loser's health (its max), at most this much. */
	public static final float HEAL_SHARE = 0.5F, HEAL_MAX = 10.0F;

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			final WildStrain strain = WildNanites.strain(dead);
			if (strain == null || !(dead.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity winner)
				|| !winner.isAlive() || !WebSymbioteStrains.symbiotic(winner)) {
				return;
			}
			winner.heal(Math.min(HEAL_MAX, dead.getMaxHealth() * HEAL_SHARE));
			stream(level, dead.getBoundingBox().getCenter(), winner.getBoundingBox().getCenter(), strain);
		});
	}

	/** Are {@code a} and {@code b} rivals: one wild nanites, the other a symbiote? */
	public static boolean rivals(final @Nullable Entity a, final @Nullable Entity b) {
		return a != null && b != null && a != b
			&& (WildNanites.wild(a) && WebSymbioteStrains.symbiotic(b) || WildNanites.wild(b) && WebSymbioteStrains.symbiotic(a));
	}

	/** The nearest symbiote within {@link #RANGE} that a wild swarm (not a silver one) goes for, or null. */
	public static @Nullable LivingEntity rival(final ServerLevel level, final LivingEntity wild) {
		if (WildNanites.strain(wild) == WildStrain.SILVER) {
			return null;
		}
		LivingEntity best = null;
		double nearest = RANGE * RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, wild.getBoundingBox().inflate(RANGE),
			e -> e != wild && e.isAlive() && !(e instanceof Player player && (player.isSpectator() || player.isCreative())) && rivals(wild, e))) {
			final double distance = e.distanceToSqr(wild);
			if (distance < nearest) {
				best = e;
				nearest = distance;
			}
		}
		return best;
	}

	/** The loser's nanites streaming into the winner. */
	private static void stream(final ServerLevel level, final Vec3 from, final Vec3 to, final WildStrain strain) {
		final DustParticleOptions dust = new DustParticleOptions(strain.color, 0.8F);
		for (int i = 0; i <= 10; i++) {
			final Vec3 at = from.lerp(to, i / 10.0);
			level.sendParticles(dust, at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.0);
		}
	}
}
