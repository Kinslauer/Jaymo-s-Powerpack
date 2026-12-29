package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How the villains use their wreaths ({@link WreathKeepers}): two powers each, one for a foe close by and one for a foe further off, the same
 * as a player's and as strong. Every one of them is seen coming: a ring in the wreath's colour draws in where it will land, and it lands there
 * whether or not the foe has moved, or needs to see them when it does.
 */
final class VillainWreaths {
	// ---- tuning ----
	/** Between one power and the next (ticks), and how much of a player's each does. */
	static final int EVERY = 130;
	private static final float STRENGTH = 1.0F;
	/** A foe within this has the close power used on them, and nobody past the second has any (blocks). */
	static final double CLOSE = 6.0, FAR = 24.0;
	/** What Avarice's plunder gives its wearer back, for each point it took. */
	private static final float DRINKS = 2.0F;

	/** One of the powers: how long it's seen coming (ticks), and how wide it lands ({@code 0}: on the one foe it's for). */
	enum Power {
		ERUPTION(22, WrathWreath.ERUPTION_RADIUS), BURST(20, WrathWreath.BURST_RADIUS), SPIKES(20, DreadWreath.SPIKES_RADIUS), SEAR(18, 0.0),
		PLUNDER(16, 0.0), GRASP(16, 0.0);

		final int warns;
		final double radius;

		Power(int warns, double radius) {
			this.warns = warns;
			this.radius = radius;
		}
	}

	/** One on its way: for whom, where it lands (its wearer's own feet for an eruption), and when (server ticks). */
	record Coming(Power power, LivingEntity foe, Vec3 at, int lands) {
	}

	private VillainWreaths() {
	}

	/** {@code mob} starts on one of {@code wreath}'s powers against {@code foe}; null if it can't reach them. */
	static @Nullable Coming begins(ServerLevel level, PathfinderMob mob, SigilWreath wreath, LivingEntity foe, int now) {
		double far = mob.distanceTo(foe);
		if (far > FAR || !mob.hasLineOfSight(foe)) {
			return null;
		}
		boolean close = far <= CLOSE;
		Power power = switch (wreath) {
			case WRATH -> close ? Power.ERUPTION : Power.BURST;
			case DREAD -> close ? Power.SPIKES : Power.SEAR;
			case AVARICE -> close ? Power.PLUNDER : Power.GRASP;
			default -> null;
		};
		if (power == null) {
			return null;
		}
		Vec3 at = power == Power.ERUPTION ? mob.position() : power == Power.BURST ? foe.getBoundingBox().getCenter() : WreathWork.ground(level, foe.position());
		if (power.radius > 0.0) {
			// (as wide as it'll be, on the ground)
			MagicFx.sigil(level, WreathWork.ground(level, at).add(0.0, 0.06, 0.0), (float) power.radius, wreath.color, power.warns);
		} else {
			MagicFx.ring(level, foe.getBoundingBox().getCenter(), null, 1.4F, wreath.color, power.warns);
		}
		MagicFx.orb(level, WreathWork.chest(mob), 0.35F, wreath.color, power.warns);
		WreathWork.sound(level, mob.position(), SoundEvents.BEACON_POWER_SELECT, 0.9F, 0.6F);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		return new Coming(power, foe, at, now + power.warns);
	}

	/** It lands; false if whoever it was for got out of its way. */
	static boolean lands(ServerLevel level, PathfinderMob mob, Coming coming) {
		LivingEntity foe = coming.foe;
		if (coming.power.radius > 0.0) {
			Vec3 at = coming.power == Power.ERUPTION ? mob.position() : coming.at;
			boolean any = false;
			for (LivingEntity body : struck(level, mob, foe, at, coming.power.radius)) {
				any |= hits(level, mob, coming.power, body, at);
			}
			switch (coming.power) {
				case ERUPTION -> WrathWreath.erupts(level, at);
				case BURST -> WrathWreath.bursts(level, WreathWork.chest(mob), at);
				default -> DreadWreath.risen(level, at);
			}
			return any;
		}
		if (!foe.isAlive() || foe.isRemoved() || foe.level() != level || Downed.isDowned(foe) || mob.distanceTo(foe) > FAR * 1.25 || !mob.hasLineOfSight(foe)) {
			return false;
		}
		return hits(level, mob, coming.power, foe, foe.position());
	}

	private static boolean hits(ServerLevel level, PathfinderMob mob, Power power, LivingEntity body, Vec3 at) {
		Vec3 chest = WreathWork.chest(mob), to = body.getBoundingBox().getCenter();
		switch (power) {
			case ERUPTION, BURST -> {
				boolean eruption = power == Power.ERUPTION;
				if (!body.hurtServer(level, from(mob, DamageTypes.IN_FIRE), (eruption ? WrathWreath.ERUPTION_DAMAGE : WrathWreath.BURST_DAMAGE) * STRENGTH)) {
					return false;
				}
				body.igniteForSeconds(WrathWreath.BURN_SECONDS);
				WreathWork.push(body, WreathWork.away(at, body, mob.getLookAngle()).scale(eruption ? 0.7 : 0.4).add(0.0, 0.3, 0.0));
			}
			case SPIKES -> {
				if (!body.hurtServer(level, from(mob, DamageTypes.LIGHTNING_BOLT), DreadWreath.SPIKES_DAMAGE * STRENGTH)) {
					return false;
				}
				WreathWork.push(body, new Vec3(0.0, 0.7, 0.0));
			}
			case SEAR -> {
				DreadWreath.seared(level, chest, body);
				if (!body.hurtServer(level, from(mob, DamageTypes.LIGHTNING_BOLT), DreadWreath.SEAR_DAMAGE * STRENGTH)) {
					return false;
				}
				body.igniteForSeconds(4.0F);
				body.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, DreadWreath.SEAR_TICKS * 2, 0, true, false, true), mob);
			}
			case PLUNDER -> {
				AvariceWreath.plundered(level, chest, body);
				float had = body.getHealth();
				if (!body.hurtServer(level, mob.damageSources().indirectMagic(mob, mob), AvariceWreath.PLUNDER_DAMAGE * STRENGTH)) {
					return false;
				}
				body.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 0, true, false, true), mob);
				mob.heal(Math.max(0.0F, had - body.getHealth()) * DRINKS);
			}
			case GRASP -> {
				if (WreathWork.boss(body)) {
					return false;
				}
				AvariceWreath.haul(level, chest, mob.position(), body, STRENGTH);
			}
		}
		WreathWork.motes(level, body, SigilWreath.values()[mob.getAttachedOrElse(WreathKeepers.WEARS, 0)].color, 6);
		return true;
	}

	private static DamageSource from(PathfinderMob mob, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> how) {
		return mob.damageSources().source(how, mob);
	}

	/**
	 * Everybody a power of {@code mob}'s lands on: whoever it's for and those on their side, and whoever is going for {@code mob}; any player at
	 * all for a monster's (a tyrant's). Never a bystander.
	 */
	static List<LivingEntity> struck(ServerLevel level, PathfinderMob mob, LivingEntity foe, Vec3 at, double radius) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), e -> e != mob && e.isAlive() && !e.isSpectator()
			&& !(e instanceof ArmorStand) && !(e instanceof Player player && player.isCreative()) && !Downed.isDowned(e)
			&& e.getBoundingBox().distanceToSqr(at) <= radius * radius
			&& (e == foe || e instanceof Mob other && other.getTarget() == mob || foe instanceof ServerPlayer player && WreathWork.friend(player, e)
				|| mob instanceof Enemy && e instanceof Player));
	}
}
