package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Wrestle;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.Map;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;

/** Both goal and brain fighters keep vanilla pursuit, sight and cooldown. */
public final class ArmedHumanoids {
	static @org.jspecify.annotations.Nullable Boolean testEnabled, testArmed;
	private static final double PLAYER_RANGE = 32, SWORD_START = 2.8, GUARD_EXTRA = 1.5;
	/** The share of {@link #reach} a stroke covers from any side: a piglin walks in to here. */
	private static final double SURE = 0.6;
	private static final int WITHER_TICKS = 200;
	static final int REST = 8;
	private static final Map<Mob, Integer> NEXT = new com.google.common.collect.MapMaker().weakKeys().makeMap();

	private record Order(java.lang.ref.WeakReference<LivingEntity> foe, java.util.function.BiPredicate<Mob, LivingEntity> permitted,
		boolean targeted, int tick) {
		boolean allows(Mob mob, LivingEntity target) {
			return foe.get() == target && (!targeted || mob.getTarget() == target) && target.isAlive()
				&& target.level() == mob.level() && !target.isRemoved()
				&& !Downed.isDowned(target) && permitted.test(mob, target);
		}
	}

	private static final Map<Mob, Order> ORDERS = new com.google.common.collect.MapMaker().weakKeys().makeMap();
	static boolean testPeople;

	/** The caller owns pursuit and cadence. A scripted bout may deliberately clear the vanilla target. */
	public static boolean person(Mob mob, LivingEntity target, boolean ready, java.util.function.BiPredicate<Mob, LivingEntity> permitted) {
		if (!peopleNearby(mob)) {
			return Swing.busy(mob) && ORDERS.containsKey(mob);
		}
		Order old = ORDERS.get(mob);
		if (Swing.busy(mob)) {
			if (old != null && old.foe.get() == target && old.allows(mob, target)) {
				fight(mob, target, false);
			}
			return true;
		}
		Order order = new Order(new java.lang.ref.WeakReference<>(target), permitted, mob.getTarget() == target, mob.tickCount);
		ORDERS.put(mob, order);
		if (order.allows(mob, target)) {
			fight(mob, target, ready);
		} else {
			release(mob);
		}
		return true;
	}

	public static boolean peopleNearby(Mob mob) {
		return (FightModules.ARMED_PEOPLE || testPeople) && !mob.isBaby() && Style.of(mob.getMainHandItem()) != null
			&& mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_RANGE);
	}

	static boolean ordered(Mob mob) {
		return (FightModules.ARMED_PEOPLE || testPeople) && ORDERS.containsKey(mob);
	}

	static boolean permitted(Mob mob, LivingEntity target) {
		Order order = ORDERS.get(mob);
		return order != null && order.allows(mob, target) && !disabled(mob);
	}

	static boolean interrupted(Mob mob, boolean guarding) {
		Order order = ORDERS.get(mob);
		LivingEntity target = order == null ? null : order.foe.get();
		return target == null || !permitted(mob, target) || guarding && (mob.tickCount - order.tick > REST || !close(mob, target) || !peopleNearby(mob));
	}

	static boolean supported(Mob mob) {
		var type = mob.getType();
		return type == EntityTypes.ZOMBIE || type == EntityTypes.HUSK || type == EntityTypes.DROWNED
			|| type == EntityTypes.ZOMBIE_VILLAGER || type == EntityTypes.ZOMBIFIED_PIGLIN
			|| type == EntityTypes.SKELETON || type == EntityTypes.STRAY || type == EntityTypes.BOGGED
			|| type == EntityTypes.PARCHED || type == EntityTypes.WITHER_SKELETON
			|| type == EntityTypes.VINDICATOR || type == EntityTypes.PIGLIN || type == EntityTypes.PIGLIN_BRUTE;
	}

	/** One of these mobs, whose weapon doesn't wear and whose own target is always fair game. */
	static boolean fighter(LivingEntity body) {
		return body instanceof Mob mob && supported(mob);
	}

	/** Whether {@code mob} has a stroke under way (Kingdoms keeps its shield down till it's over). */
	public static boolean striking(Mob mob) {
		return supported(mob) && Swing.busy(mob);
	}

	/** What a landed blow of {@code owner}'s does besides its damage, as its own attack in the game would. */
	static void onHit(LivingEntity owner, LivingEntity target) {
		if (owner instanceof WitherSkeleton) {
			target.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS), owner);
		}
	}

	public static boolean nearby(Mob mob) {
		boolean all = testArmed != null ? testArmed : FightModules.ARMED_HUMANOIDS;
		boolean legacy = testEnabled != null ? testEnabled : FightModules.ZOMBIE_SWORDS;
		if (!(all && supported(mob) || legacy && mob.getType() == EntityTypes.ZOMBIE) || mob.isBaby()) {
			return false;
		}
		Style style = Style.of(mob.getMainHandItem());
		return style != null && (all || style == Style.SWORD)
			&& mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_RANGE);
	}

	public static boolean disabled(Mob mob) {
		return !mob.isAlive() || mob.isNoAi() || mob.isSleeping() || Downed.isDowned(mob) || Tripped.tripped(mob)
			|| DarktideStatus.stunned(mob) || ChronoFlow.stunned(mob) || KitchenCompat.limpMob(mob)
			|| (mob.level().isClientSide() ? KingdomsCompat.bound(mob) : Wrestle.stunned(mob) || KingdomsCompat.cannotFight(mob));
	}

	static double reach(Mob mob) {
		Style style = Style.of(mob.getMainHandItem());
		return style == null || style == Style.SWORD ? SWORD_START
			: SWORD_START + style.edgeTo(mob.getMainHandItem()) - Style.SWORD.length - Style.REACH;
	}

	static boolean close(Mob mob, LivingEntity target) {
		double range = reach(mob) + GUARD_EXTRA;
		return target.isAlive() && mob.distanceToSqr(target) <= range * range;
	}

	static void recovered(Mob mob) {
		NEXT.put(mob, mob.tickCount + REST);
	}

	public static boolean fight(Mob mob, boolean ready) {
		return fight(mob, mob.getTarget(), ready);
	}

	private static boolean fight(Mob mob, LivingEntity target, boolean ready) {
		if (target == null || !close(mob, target) || disabled(mob) || mob.isUsingItem()) {
			release(mob);
			return false;
		}
		double start = reach(mob);
		if (!ready || Swing.busy(mob) || mob.tickCount < NEXT.getOrDefault(mob, 0)
			|| mob.distanceToSqr(target) > start * start || !mob.getSensing().hasLineOfSight(target)) {
			Guard.hold(mob, true, GuardStance.MIDDLE);
			return false;
		}
		release(mob);
		Swing.mobStroke(mob, null);
		return Swing.busy(mob);
	}

	public static void release(Mob mob) {
		Guard.hold(mob, false, GuardStance.MIDDLE);
		Guard.drop(mob);
	}

	/** The game stops a piglin at its own melee range, further than a blade covers from most sides: it walks on in. */
	private static void walkIn(Mob mob, LivingEntity target) {
		double sure = reach(mob) * SURE;
		if (target != null && !disabled(mob) && mob.isWithinMeleeAttackRange(target) && mob.distanceToSqr(target) > sure * sure
			&& mob.getSensing().hasLineOfSight(target)) {
			mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(target, false), 1.0F, 0));
		}
	}

	/** Replace only the melee action in the piglins' fight activity. */
	public static OneShot<Mob> brain(OneShot<Mob> vanilla, int cooldown) {
		if (!FightModules.ARMED_HUMANOIDS && !Boolean.TRUE.equals(testArmed)) {
			return vanilla;
		}
		return new OneShot<>() {
			@Override
			public java.util.Set<MemoryModuleType<?>> getRequiredMemories() {
				return vanilla.getRequiredMemories();
			}

			@Override
			public boolean trigger(net.minecraft.server.level.ServerLevel level, Mob mob, long time) {
				if (!nearby(mob) || mob.isHolding(net.minecraft.world.item.Items.CROSSBOW)) {
					if (Guard.guards(mob)) {
						release(mob);
					}
					return !Swing.busy(mob) && vanilla.trigger(level, mob, time);
				}
				var brain = mob.getBrain();
				var target = mob.getTarget();
				boolean ready = target != null && !brain.hasMemoryValue(MemoryModuleType.ATTACK_COOLING_DOWN)
					&& brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).filter(seen -> seen.contains(target)).isPresent();
				boolean struck = fight(mob, ready);
				walkIn(mob, target);
				if (!struck) {
					return false;
				}
				brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));
				brain.setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, true, cooldown);
				return true;
			}
		};
	}
}
