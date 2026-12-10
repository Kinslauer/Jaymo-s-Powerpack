package com.jaymoskitchen.pw.core;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The ] wheel's Stomp ({@link Emotes#STOMP}; Andy, 2026-12-03: "[scares chickens and small critters] and can also kill
 * spiders or any small bugs"):
 * <ul>
 * <li>Any small bug at your feet ({@link #UNDERFOOT} blocks round the spot just ahead of you) is squashed: anything
 * Bane of Arthropods hurts (spiders, cave spiders, silverfish, endermites, bees and modded bugs that carry the tag) no
 * wider than {@link #BUG_WIDTH} and no taller than {@link #BUG_HEIGHT}. A full-size spider is too big; a cave spider isn't.</li>
 * <li>Small wild animals within {@link #SCARE} blocks (chickens, rabbits, rats and the like: no wider than
 * {@link #CRITTER_WIDTH}, no taller than {@link #CRITTER_HEIGHT}) bolt away from you. Tamed or leashed ones don't.</li>
 * </ul>
 */
public final class Stomp {
	static final double UNDERFOOT = 0.9, AHEAD = 0.5;
	static final float BUG_WIDTH = 1.0F, BUG_HEIGHT = 0.8F;
	static final double SCARE = 6.0, BOLT_SPEED = 1.6;
	static final float CRITTER_WIDTH = 0.8F, CRITTER_HEIGHT = 0.9F;

	private Stomp() {
	}

	static void stomp(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || !player.onGround()) {
			return;
		}
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(AHEAD);
		Vec3 foot = player.position().add(flat);
		AABB under = new AABB(foot.x - UNDERFOOT, foot.y - 0.3, foot.z - UNDERFOOT, foot.x + UNDERFOOT, foot.y + 0.6, foot.z + UNDERFOOT);
		for (LivingEntity bug : level.getEntitiesOfClass(LivingEntity.class, under,
			e -> e != player && e.isAlive() && e.is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)
				&& e.getBbWidth() <= BUG_WIDTH && e.getBbHeight() <= BUG_HEIGHT)) {
			bug.hurtServer(level, player.damageSources().playerAttack(player), 1000.0F);
		}
		for (Animal critter : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(SCARE),
			a -> a.isAlive() && !a.isLeashed() && !a.isVehicle() && !(a instanceof TamableAnimal t && t.isTame())
				&& a.getBbWidth() <= CRITTER_WIDTH && a.getBbHeight() <= CRITTER_HEIGHT && a.distanceToSqr(player) <= SCARE * SCARE)) {
			Vec3 away = DefaultRandomPos.getPosAway(critter, 8, 4, player.position());
			if (away != null) {
				critter.getNavigation().moveTo(away.x, away.y, away.z, BOLT_SPEED);
			}
		}
	}
}
