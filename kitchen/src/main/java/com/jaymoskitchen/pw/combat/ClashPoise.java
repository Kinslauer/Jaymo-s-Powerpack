package com.jaymoskitchen.pw.combat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;

/** Andy's hidden mob poise now uses the shared armour-backed {@link Poise} meter, with no HUD or separate hit counter.
 * This compatibility class keeps the species exceptions and an armed foe's passive-block ordering. Skeletons and baby
 * zombies still have no poise; every blow breaks through them. */
public final class ClashPoise {
	/** Hits a mob stands through before the next one staggers it: anyone, the undead, Mutant Monsters' mutants, mechs and golems. */
	public static final int HITS = 3, UNDEAD = 5, MUTANT = 10, MACHINE = 30;
	/** Mutant Monsters' namespace, and Butterfingers' machines' (its mechs: the Cradles, the Spider Quads, the Field Hand, the Nightjar). */
	static final String MUTANTS = "mutantmonsters", MECHS = "vectorbots";

	private ClashPoise() {
	}

	/**
	 * A blow of {@code attacker}'s landed on {@code target}. The shared armour-backed {@link Poise} meter replaces this
	 * class's old per-hit bars; true when the blow is absorbed without a stagger, false when it breaks through.
	 */
	public static boolean absorbs(LivingEntity target, LivingEntity attacker, boolean heavy) {
		return absorbs(target, attacker, heavy, 1.0F);
	}

	/** {@link #absorbs(LivingEntity, LivingEntity, boolean)}, the blow counting {@code share} times against the poise (a body shot: 2). */
	public static boolean absorbs(LivingEntity target, LivingEntity attacker, boolean heavy, float share) {
		if (!(target instanceof Mob) || target.level().isClientSide()) {
			return false;
		}
		// An armed foe's passive block still absorbs a light blow before its own poise is spent.
		if (PassiveBlocks.foeCaught((Mob) target)) {
			if (!heavy) {
				return true;
			}
			PassiveBlocks.foeParried(target);
		}
		return !Poise.hit(target, attacker, false, heavy || Poise.heavy(attacker), share);
	}

	/** How many hits {@code target} stands through against {@code attacker} (see the class note). */
	public static int of(LivingEntity target, LivingEntity attacker) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType());
		String space = id.getNamespace(), path = id.getPath();
		int poise;
		if (target instanceof AbstractGolem || path.contains("golem") || space.equals(MECHS)) {
			poise = MACHINE;
		} else if (space.equals(MUTANTS) && path.startsWith("mutant_")) {
			poise = MUTANT;
		} else if (target instanceof AbstractSkeleton || target instanceof Zombie && target.isBaby()) {
			// (Andy, 2026-11-30: "baby zombies have no poise, neither do skeletons")
			return 0;
		} else if (target.is(EntityTypeTags.UNDEAD)) {
			poise = UNDEAD;
		} else {
			poise = HITS;
		}
		// standing against standing: a crouch doesn't make the foe bigger than you
		if (target.getDimensions(Pose.STANDING).height() < attacker.getDimensions(Pose.STANDING).height()) {
			poise--;
		}
		return Math.max(0, poise);
	}
}
