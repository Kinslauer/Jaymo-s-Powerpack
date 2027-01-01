package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.blossomland.Unburied;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Everything around an active {@link Unburied} chooses between fight or flight — no standing around in a truce with it.
 * <ul>
 * <li><b>Fighters</b> (bosses, warlords, captains, golems, ravagers, big brutes, guards, the brave, and bold illagers,
 * monsters or predators that hold their nerve) turn and attack it directly.</li>
 * <li><b>Fleeing creatures</b> (non-fighting villagers, traders, passive animals, babies, and timid or shaken illagers,
 * gnawers, monsters and beasts) break off any truce or fight and run away from it.</li>
 * <li><b>Breaking under pressure</b>: a non-fearless fighter badly hurt by the fight ({@link #BREAK_HEALTH_SHARE}) can
 * still break and switch to flight.</li>
 * </ul>
 * Each creature's choice is kept per Unburied encounter so nobody jitters between fighting and fleeing.
 */
public final class UnburiedReactions {
	// ---- tuning ----
	/** How often an active Unburied sweeps its surroundings (ticks). */
	public static final int EVERY = 10;
	/** How far creatures react on sight (blocks), and how close they feel the giant even without a clear line. */
	static final double REACT_RANGE = 32.0, CLOSE_FEEL = 12.0;
	/** Within this distance (blocks), a fighter pulls onto the Unburied even if it was eyeing someone farther off. */
	static final double CLOSE_ENGAGE = 10.0;
	/** How long fleeing pathfinder mobs keep running from each refresh (ticks), and how often villagers refresh their run. */
	static final int FLEE_TICKS = 160, VILLAGER_REFRESH = 30;
	/** Health from which a monster or brute always stands and fights; health for a larger predator. */
	static final float BIG_HEALTH = 60.0F, PREDATOR_BIG = 25.0F;
	/** A non-fearless fighter that falls to this health share breaks into flight. */
	static final float BREAK_HEALTH_SHARE = 0.3F;
	/** Fight odds for humanoids with a temperament (guards add {@link #GUARD_BONUS}). */
	static final float FIGHT_BRAVE = 1.0F, FIGHT_HOTHEADED = 0.85F, FIGHT_PROUD = 0.75F, FIGHT_DUTIFUL = 0.65F,
		FIGHT_OTHER = 0.5F, FIGHT_GLOOMY = 0.25F, FIGHT_TIMID = 0.1F, GUARD_BONUS = 0.25F;
	/** Fight odds for monsters: gnawers, spined leaders, undead fighters, other monsters. */
	static final float FIGHT_GNAWER = 0.3F, FIGHT_GNAWER_LEADER = 0.65F, FIGHT_UNDEAD = 0.8F, FIGHT_MONSTER = 0.55F;
	/** Fight odds for predatory/neutral animals (big and small). */
	static final float FIGHT_BIG_PREDATOR = 0.45F, FIGHT_SMALL_PREDATOR = 0.2F;

	private static final class Decision {
		final UUID giant;
		boolean fight;
		long lastVillagerFlee;
		long nextPunch;

		Decision(UUID giant, boolean fight) {
			this.giant = giant;
			this.fight = fight;
		}
	}

	private static final Map<Mob, Decision> DECISIONS = new WeakHashMap<>();

	private UnburiedReactions() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DECISIONS.clear());
	}

	/** Makes every creature near {@code giant} (in sight or close enough to feel it) choose fight or flight. */
	public static void around(ServerLevel level, Unburied giant) {
		if (!giant.isAlive() || giant.gathering() > 0 || giant.apart() > 0) {
			return;
		}
		long now = level.getGameTime();
		UUID giantId = giant.getUUID();
		double closeSqr = CLOSE_FEEL * CLOSE_FEEL;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, giant.getBoundingBox().inflate(REACT_RANGE),
			m -> m != giant && !(m instanceof Unburied) && reacts(m))) {
			if (mob.distanceToSqr(giant) > closeSqr && !mob.hasLineOfSight(giant)) {
				continue;
			}
			if (mob.isSleeping()) {
				mob.stopSleeping();
			}
			Decision decision = DECISIONS.get(mob);
			if (decision == null || !decision.giant.equals(giantId)) {
				decision = new Decision(giantId, chooseFight(mob));
				DECISIONS.put(mob, decision);
			} else if (decision.fight && breaks(mob)) {
				decision.fight = false;
			}
			if (decision.fight) {
				fight(level, mob, giant, decision, now);
			} else {
				flee(level, mob, giant, decision, now);
			}
		}
	}

	/** Whether {@code m} is free and awake enough to choose fight or flight. */
	private static boolean reacts(Mob m) {
		if (!m.isAlive() || m.isNoAi() || m.isPassenger() || Downed.isDowned(m) || Captives.bound(m) || Overcome.out(m)) {
			return false;
		}
		if (m instanceof TamableAnimal pet && pet.isTame() && pet.isOrderedToSit()) {
			return false;
		}
		return !(m instanceof AbstractHorse horse && horse.isVehicle());
	}

	/** Whether {@code m} can fight at all (rather than being a passive civilian, trader or prey animal). */
	private static boolean canFight(Mob m) {
		if (m instanceof WanderingTrader) {
			return false;
		}
		if (m instanceof Villager v) {
			if (v.isBaby()) {
				return false;
			}
			return isGuard(v) || (Temperaments.fearless(v) && !NobleTyrants.shelters(v));
		}
		if (m instanceof Animal && m.isBaby()) {
			return false;
		}
		return m instanceof Enemy || m instanceof AbstractGolem || m instanceof NeutralMob
			|| Downed.isGuard(m) || m instanceof Folk f && f.combatant()
			|| m.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE);
	}

	/** Never breaks into flight: bosses, warlords, captains, golems, ravagers, huge brutes, and the Brave. */
	private static boolean fearless(Mob m) {
		return BossBars.boss(m) || Legendary.boss(m) || Senses.boss(m)
			|| Illagers.warlord(m) || Captains.is(m)
			|| m instanceof AbstractGolem || m instanceof Ravager
			|| m.getMaxHealth() >= BIG_HEALTH
			|| Temperaments.of(m) == Temperament.BRAVE;
	}

	/** Whether a fighting {@code m} has lost its nerve (routed or badly wounded). */
	private static boolean breaks(Mob m) {
		if (Bloodshed.routed(m) || Dread.frightened(m)) {
			return true;
		}
		if (fearless(m) || m.is(EntityTypeTags.UNDEAD)) {
			return false;
		}
		return m.getHealth() <= m.getMaxHealth() * BREAK_HEALTH_SHARE;
	}

	/** Rolls a sticky fight-or-flight choice for {@code m} when it first encounters an Unburied. */
	private static boolean chooseFight(Mob m) {
		if (!canFight(m) || Bloodshed.routed(m) || Dread.frightened(m)) {
			return false;
		}
		if (fearless(m)) {
			return true;
		}
		float odds;
		if (m instanceof GraveGnawer g) {
			odds = g.leader() ? FIGHT_GNAWER_LEADER : FIGHT_GNAWER;
		} else if (Temperaments.humanoid(m)) {
			Temperament t = Temperaments.of(m);
			odds = t == null ? FIGHT_OTHER : switch (t) {
				case BRAVE -> FIGHT_BRAVE;
				case HOTHEADED -> FIGHT_HOTHEADED;
				case PROUD -> FIGHT_PROUD;
				case DUTIFUL, DEVOUT -> FIGHT_DUTIFUL;
				case GLOOMY -> FIGHT_GLOOMY;
				case TIMID -> FIGHT_TIMID;
				default -> FIGHT_OTHER;
			};
			if (m instanceof Villager v && isGuard(v) || Downed.isGuard(m)) {
				odds = Math.min(0.95F, odds + GUARD_BONUS);
			}
		} else if (m instanceof Enemy) {
			odds = m.is(EntityTypeTags.UNDEAD) ? FIGHT_UNDEAD : FIGHT_MONSTER;
		} else if (m instanceof Animal) {
			odds = m.getMaxHealth() >= PREDATOR_BIG ? FIGHT_BIG_PREDATOR : FIGHT_SMALL_PREDATOR;
		} else {
			odds = FIGHT_MONSTER;
		}
		return m.getRandom().nextFloat() < odds;
	}

	private static boolean isGuard(Villager v) {
		return Downed.isGuard(v) || McaCompat.isGuard(v) || v instanceof Worker w && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER || WarParties.isSoldier(w));
	}

	/** Sends {@code m} into the fight against {@code giant}. */
	private static void fight(ServerLevel level, Mob m, Unburied giant, Decision decision, long now) {
		if (m instanceof Villager v) {
			if (isGuard(v)) {
				LivingEntity cur = Comrades.target(v);
				if (cur == null || !cur.isAlive() || cur != giant && shouldSwitch(v, cur, giant)) {
					AlarmBells.turnOn(v, giant);
				}
			} else if (Temperaments.fearless(v) && !v.isBaby() && !NobleTyrants.shelters(v)) {
				double reach = giant.getBbWidth() * 0.5 + 2.0;
				if (v.distanceTo(giant) > reach) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(giant, false), TakeCover.SPEED, 1);
				} else if (now >= decision.nextPunch) {
					decision.nextPunch = now + TakeCover.PUNCH_TICKS;
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					giant.hurtServer(level, level.damageSources().mobAttack(v), TakeCover.PUNCH);
				}
			}
			return;
		}
		LivingEntity cur = Comrades.target(m);
		if ((cur == null || !cur.isAlive() || cur != giant && shouldSwitch(m, cur, giant)) && m.canAttack(giant)) {
			Comrades.aim(m, giant);
		}
	}

	/** Whether a fighter already on {@code current} should turn onto the towering {@code giant} instead. */
	private static boolean shouldSwitch(Mob m, LivingEntity current, Unburied giant) {
		if (m.distanceToSqr(giant) <= CLOSE_ENGAGE * CLOSE_ENGAGE) {
			return true;
		}
		boolean hurtByCurrent = m.getLastHurtByMob() == current && m.tickCount - m.getLastHurtByMobTimestamp() <= 60;
		return !hurtByCurrent && m.distanceToSqr(giant) < m.distanceToSqr(current);
	}

	/** Drives {@code m} away from {@code giant}. */
	private static void flee(ServerLevel level, Mob m, Unburied giant, Decision decision, long now) {
		Comrades.stand(m);
		if (m instanceof Villager v) {
			if (!Frights.scared(v.getUUID()) || now - decision.lastVillagerFlee >= VILLAGER_REFRESH) {
				decision.lastVillagerFlee = now;
				if (isGuard(v)) {
					Bloodshed.rout(level, v, giant);
				} else {
					Frights.scare(level, v, giant.position());
				}
			}
			return;
		}
		if (m instanceof Animal animal && animal.getBrain().checkMemory(MemoryModuleType.IS_PANICKING, MemoryStatus.REGISTERED)) {
			animal.getBrain().setMemoryWithExpiry(MemoryModuleType.IS_PANICKING, true, FLEE_TICKS);
		}
		if (m instanceof PathfinderMob pm) {
			Dread.keepFleeing(pm, giant, FLEE_TICKS);
			return;
		}
		// non-pathfinder mobs (slimes, phantoms, bats, ghasts): steer away directly
		Vec3 away = m.position().subtract(giant.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 0.01) {
			double angle = m.getRandom().nextDouble() * Math.PI * 2.0;
			away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
		}
		Vec3 to = m.position().add(away.normalize().scale(12.0));
		m.getMoveControl().setWantedPosition(to.x, m.getY(), to.z, 1.3);
	}
}
