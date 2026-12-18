package com.jaymospowers.power.chrono.future;

import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * What the future's MCA fighters share, the troopers ({@link FutureTroopers}) and the androids ({@link FutureAndroids}):
 * Kingdoms stops their villager brains and these drive them. Each side passes its own reach and who is on it.
 */
final class FutureFolk {
	private FutureFolk() {
	}

	/** MCA's infection kept at nothing: the bite of the dead never takes on them. */
	static void clean(Mob man) {
		Mca.clean(man);
	}

	/** MCA's side; only touched while MCA is here (these are MCA's people only then). */
	private static final class Mca {
		static void clean(Mob man) {
			if (man instanceof net.conczin.mca.entity.VillagerEntityMCA v && v.getInfectionProgress() > 0.0F) {
				v.setInfectionProgress(0.0F);
			}
		}
	}

	/** With nothing to fight: now and then (one step in {@code chance}) a walk to somewhere within {@code range}. */
	static void wander(ServerLevel level, Mob man, int chance, double range, double speed) {
		if (man.hasHome()) {
			// (an outpost's) kept to its post: back to it when strayed, and wandering only round it
			net.minecraft.core.BlockPos home = man.getHomePosition();
			double r = Math.min(range, man.getHomeRadius());
			if (man.distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5) > Mth.square(r + 2.0)) {
				man.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, speed);
				return;
			}
			if (man.getNavigation().isDone() && man.getRandom().nextInt(chance) == 0) {
				double x = home.getX() + 0.5 + (man.getRandom().nextDouble() * 2.0 - 1.0) * r;
				double z = home.getZ() + 0.5 + (man.getRandom().nextDouble() * 2.0 - 1.0) * r;
				man.getNavigation().moveTo(x, home.getY(), z, speed);
			}
			return;
		}
		if (man.getNavigation().isDone() && man.getRandom().nextInt(chance) == 0) {
			double x = man.getX() + (man.getRandom().nextDouble() * 2.0 - 1.0) * range;
			double z = man.getZ() + (man.getRandom().nextDouble() * 2.0 - 1.0) * range;
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
			man.getNavigation().moveTo(x, y, z, speed);
		}
	}

	/** {@code target} is still worth fighting: alive, here, within {@code follow}, not on {@code own} side, and not a player out of the fight. */
	static boolean fair(Mob man, @Nullable LivingEntity target, double follow, Predicate<Entity> own) {
		if (target == null || !target.isAlive() || target.level() != man.level() || man.distanceTo(target) > follow || own.test(target)) {
			return false;
		}
		if (man.hasHome() && target.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(man.getHomePosition())) > Mth.square(FutureSurvivors.LEASH)) {
			// (an outpost's) never drawn off far from its post
			return false;
		}
		return !(target instanceof Player p) || !p.isCreative() && !p.isSpectator();
	}

	/** The nearest {@code foe} it can see within {@code follow}. */
	static @Nullable LivingEntity nearest(ServerLevel level, Mob man, double follow, Predicate<LivingEntity> foe, Predicate<Entity> own) {
		LivingEntity best = null;
		double bestD = follow * follow;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, man.getBoundingBox().inflate(follow),
			e -> e != man && foe.test(e) && fair(man, e, follow, own))) {
			double d = man.distanceToSqr(e);
			if (d < bestD && man.hasLineOfSight(e)) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** {@code hurt}, one of {@code own} side, was hurt by {@code by}: every one of them near turns on it (one of their own turns no one). */
	static void alert(ServerLevel level, LivingEntity hurt, LivingEntity by, double range, double height, Predicate<Entity> own) {
		if (own.test(by) || !by.isAlive() || by instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, hurt.getBoundingBox().inflate(range, height, range), m -> m.isAlive() && own.test(m))) {
			m.setTarget(by);
		}
	}

	/** A stray the world doesn't keep: not kept for good (a guard, a strike team's), and no player within {@code far}. */
	static boolean stray(ServerLevel level, Mob man, double far) {
		return !man.isPersistenceRequired() && level.getNearestPlayer(man, far) == null;
	}
}
