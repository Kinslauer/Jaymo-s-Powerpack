package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Wrestle;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.item.ItemStack;

/** Both goal and brain fighters keep vanilla pursuit, sight and cooldown. */
public final class ArmedHumanoids {
	static @org.jspecify.annotations.Nullable Boolean testEnabled, testArmed, testPeople;
	private static final double PLAYER_RANGE = 32, SWORD_START = 2.8, GUARD_EXTRA = 1.5;
	/** The share of {@link #reach} a stroke covers from any side: a brain fighter walks in to here. */
	private static final double SURE = 0.6;
	private static final int WITHER_TICKS = 200;
	/** How far a person turns to their foe in a tick of a stroke's wind-up (degrees). */
	private static final float TURN = 20.0F;
	/** How fast a person steps in, as MCA's guards walk at a foe. */
	private static final float PERSON_WALK = 0.75F;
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

	public static boolean peopleEnabled() {
		return testPeople != null ? testPeople : FightModules.ARMED_PEOPLE;
	}

	/** The mark on one who fights on the core whatever the people's switch says (a lord of outlaws, whose fight is made for it). */
	public static final String ALWAYS = "jaymospowers.core_fighter";

	static boolean always(Mob mob) {
		return FightModules.SWINGS && (mob.entityTags().contains(ALWAYS) || Drill.on(mob));
	}

	/** Whether {@code mob} is one of the people the core fights for. */
	public static boolean peopleEnabled(Mob mob) {
		return peopleEnabled() || always(mob);
	}

	/** The caller owns pursuit and cadence. A scripted bout may deliberately clear the vanilla target. */
	public static boolean person(Mob mob, LivingEntity target, boolean ready, java.util.function.BiPredicate<Mob, LivingEntity> permitted) {
		if (!peopleNearby(mob)) {
			return Swing.busy(mob) && ORDERS.containsKey(mob);
		}
		Order old = ORDERS.get(mob);
		if (Swing.busy(mob)) {
			if (old != null && old.foe.get() == target && old.allows(mob, target)) {
				ORDERS.put(mob, new Order(old.foe, permitted, old.targeted, mob.tickCount));
				fight(mob, target, false);
				walkIn(mob, target);
			} else if (old != null) {
				release(mob);
			}
			return true;
		}
		Order order = new Order(new java.lang.ref.WeakReference<>(target), permitted, mob.getTarget() == target, mob.tickCount);
		ORDERS.put(mob, order);
		if (order.allows(mob, target)) {
			fight(mob, target, ready);
			walkIn(mob, target);
		} else {
			release(mob);
		}
		return true;
	}

	public static boolean peopleNearby(Mob mob) {
		return peopleEnabled(mob) && !mob.isBaby() && Style.of(mob.getMainHandItem()) != null
			&& mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_RANGE);
	}

	static boolean ordered(Mob mob) {
		return ORDERS.containsKey(mob) && peopleEnabled(mob);
	}

	/** Whether a string may run on at {@code foe}: a real foe still near, not one stroke of a bout asked for at a time. */
	static boolean runsOn(Mob mob, LivingEntity foe) {
		Order order = ORDERS.get(mob);
		return order != null && permitted(mob, foe) && close(mob, foe)
			&& !Boolean.TRUE.equals(KingdomsCompat.call("EasternSchools", "bout", new Class<?>[] {Mob.class, LivingEntity.class}, false, mob, foe));
	}

	/** Whom {@code mob} is fighting on the core: the one it's told to, or its own target. */
	static LivingEntity foe(Mob mob) {
		Order order = ORDERS.get(mob);
		return order != null && peopleEnabled(mob) ? order.foe.get() : mob.getTarget();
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

	/** One of these mobs or ordered people, whose weapon doesn't wear and whose own target is always fair game. */
	static boolean fighter(LivingEntity body) {
		return body instanceof Mob mob && (supported(mob) || ordered(mob));
	}

	/** Whether {@code mob} has a stroke under way (Kingdoms keeps its shield down till it's over). */
	public static boolean striking(Mob mob) {
		return (supported(mob) || ordered(mob)) && Swing.busy(mob);
	}

	/** Weapon facts from the shared combat core for optional callers (such as Kingdoms). */
	public static boolean weaponStyled(ItemStack stack) {
		return Style.of(stack) != null;
	}

	public static boolean weaponTwoHanded(ItemStack stack) {
		Style style = Style.of(stack);
		return style != null && style.grip != BodyRig.Grip.ONE;
	}

	public static boolean weaponHeavy(ItemStack stack) {
		Style style = Style.of(stack);
		return style == Style.AXE || style == Style.MACE || style == Style.HAMMER || style == Style.GREATSWORD || style == Style.POLEARM;
	}

	public static double weaponReach(ItemStack stack) {
		Style style = Style.of(stack);
		return style == null ? 0.0 : reach(style, stack);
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

	/** How near {@code mob}'s blade covers its foe from any side (blocks). */
	static double sure(Mob mob) {
		return reach(mob) * SURE;
	}

	static double reach(Mob mob) {
		ItemStack held = mob.getMainHandItem();
		Style style = Style.of(held);
		return style != null && School.arm(mob) != null ? SWORD_START + School.edgeTo(mob, style, held) - Style.SWORD.length - Style.REACH : reach(style, held);
	}

	private static double reach(Style style, ItemStack held) {
		return style == null || style == Style.SWORD ? SWORD_START
			: SWORD_START + style.edgeTo(held) - Style.SWORD.length - Style.REACH;
	}

	static boolean close(Mob mob, LivingEntity target) {
		double range = reach(mob) + GUARD_EXTRA;
		return target.isAlive() && mob.distanceToSqr(target) <= range * range;
	}

	/** A person winding up squares to their foe, whatever their brain has them look at: the blade follows the body. */
	static void face(Mob mob) {
		Order order = ORDERS.get(mob);
		LivingEntity target = order == null ? null : order.foe.get();
		if (target == null || !peopleEnabled(mob)) {
			return;
		}
		double x = target.getX() - mob.getX(), z = target.getZ() - mob.getZ();
		if (x * x + z * z < 1.0E-4) {
			return;
		}
		float yaw = Mth.approachDegrees(mob.yBodyRot, (float) (Mth.atan2(z, x) * Mth.RAD_TO_DEG) - 90.0F, TURN);
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
	}

	/** Whether {@code mob} has no stroke under way and has rested from its last. */
	public static boolean rested(Mob mob) {
		return !Swing.busy(mob) && mob.tickCount >= NEXT.getOrDefault(mob, 0);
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
		if (!Swing.busy(mob)) {
			Fencer.grip(mob);
		}
		double start = reach(mob);
		// (a parry's opening is answered at once, whatever pace the caller keeps)
		boolean answers = Fencer.answers(mob);
		if (!(ready || answers) || Drill.passive(mob) || Drill.replying(mob) || Swing.busy(mob) || mob.tickCount < NEXT.getOrDefault(mob, 0) && !answers
			|| mob.distanceToSqr(target) > start * start || !mob.getSensing().hasLineOfSight(target)) {
			GuardStance stance = Fencer.guard(mob, target);
			Guard.hold(mob, !Drill.unguarded(mob), stance);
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

	/** Brain fighters stop at vanilla attack range, further than a blade covers from most sides: walk on in. */
	private static void walkIn(Mob mob, LivingEntity target) {
		if (target == null || disabled(mob) || mob.isPassenger()
			|| !mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			return;
		}
		double sure = reach(mob) * SURE;
		if ((mob.isWithinMeleeAttackRange(target) || ordered(mob) && close(mob, target))
			&& mob.distanceToSqr(target) > sure * sure && mob.getSensing().hasLineOfSight(target)) {
			// (a person stops a step off: one who walks right onto the foe swings past them)
			boolean person = ordered(mob);
			mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(target, false), person ? PERSON_WALK : 1.0F, person ? 1 : 0));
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
