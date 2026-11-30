package com.jaymospowers.combat;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;

/**
 * Andy (2026-11-29): "the enemies should have a hidden poise, that absorbs a set amount of hits, so the attacker still has
 * to worry about defense". Every mob struck by Combo Clash's blows ({@code ComboClashCompat#staggers}, from
 * {@code CombatManagerMixin}) stands through its first few hits ({@link #of}): no flinch, no stun, so it goes on fighting.
 * The next one breaks its poise: it's staggered as before, and its poise is whole again. A heavy (held) blow breaks it at
 * once. Left alone {@link #REFILL_TICKS} ticks, it's whole again. Nothing shows it. Players have none (they guard and dodge).
 * <p>
 * How much (Andy, the same day: "anyone smaller than you gets 1 less poise, zombies and undead should get more, as they
 * dont feel pain, starting with 5 and up to 10 for the mutants. mechs and golems have much higher, like 30"): mechs and
 * golems {@link #MACHINE}, Mutant Monsters' mutants {@link #MUTANT}, the rest of the undead {@link #UNDEAD}, anyone else
 * {@link #HITS}; one less for anything shorter than whoever strikes it. Skeletons and baby zombies have none (Andy,
 * 2026-11-30): every blow staggers them. An armed foe's blocks (Kingdoms' {@code MobBlocks}) are hits on top of that.
 */
public final class ClashPoise {
	/** Hits a mob stands through before the next one staggers it: anyone, the undead, Mutant Monsters' mutants, mechs and golems. */
	public static final int HITS = 3, UNDEAD = 5, MUTANT = 10, MACHINE = 30;
	/** Ticks without a hit before a mob's poise is whole again. */
	public static final int REFILL_TICKS = 60;
	/** Mutant Monsters' namespace, and Butterfingers' machines' (its mechs: the Cradles, the Spider Quads, the Field Hand, the Nightjar). */
	static final String MUTANTS = "mutantmonsters", MECHS = "vectorbots";

	private static final class Bar {
		int left = -1;
		long last;
	}

	private static final Map<LivingEntity, Bar> BARS = new WeakHashMap<>();

	private ClashPoise() {
	}

	/**
	 * A blow of {@code attacker}'s landed on {@code target} ({@code heavy}: a held one). True when its poise takes it (no
	 * stagger); false when the blow staggers it (no poise, or this blow broke it, and it's whole again).
	 */
	public static boolean absorbs(LivingEntity target, LivingEntity attacker, boolean heavy) {
		if (!(target instanceof Mob) || target.level().isClientSide()) {
			return false;
		}
		int whole = of(target, attacker);
		long now = target.level().getGameTime();
		Bar bar = BARS.computeIfAbsent(target, t -> new Bar());
		if (bar.left < 0 || now - bar.last > REFILL_TICKS) {
			bar.left = whole;
		}
		bar.left = Math.min(bar.left, whole);
		bar.last = now;
		// (an armed foe's blocks are poise on top: a blow its weapon or shield just caught costs it none of its own)
		if (PassiveBlocks.foeCaught((Mob)target)) {
			if (!heavy) {
				return true;
			}
			PassiveBlocks.foeParried(target);
		}
		if (heavy || bar.left <= 0) {
			bar.left = whole;
			return false;
		}
		bar.left--;
		return true;
	}

	/** How many hits {@code target} stands through against {@code attacker} (see the class note). */
	public static int of(LivingEntity target, LivingEntity attacker) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType());
		String space = id.getNamespace(), path = id.getPath();
		int poise;
		if (target instanceof AbstractGolem || path.contains("golem") || space.equals(MECHS)
			|| target instanceof com.jaymospowers.power.chrono.future.FutureMech || target instanceof com.jaymospowers.power.chrono.future.FutureOmen) {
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
