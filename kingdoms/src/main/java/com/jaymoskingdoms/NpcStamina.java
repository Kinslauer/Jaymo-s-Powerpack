package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * NPCs sprint, and tire. Andy (2026-12-04): "i like the slow movement on npcs, but they should also be able to sprint and should
 * have to also manage their stamina." The people of the world keep their slow pace ({@link NpcPace}); a sprint is a burst on top of
 * it ({@link #SPRINT_SHARE}, the game's own sprint), paid for out of a pool that works the way a player's stamina row does in Jaymo's
 * Powers ({@code stamina.Feathers}), with the same numbers.
 * <ul>
 * <li><b>Who</b>: every humanoid NPC that has the slow pace ({@link NpcPace#humanoid}).</li>
 * <li><b>When</b> ({@link #wantsToRun}): running for their life (scared, panicking, a flee or keep-away goal running), hurrying to
 * or from a fire or with a child ({@link Emergencies#hurry}), and chasing a foe more than {@link #CHASE_FROM} away; once in reach
 * they drop back to their fighting walk. Never riding, swimming, asleep, down, bound, drawing a bow or holding a bow to shoot.</li>
 * <li><b>The pool</b>: {@link #MAX} (twenty seconds of sprinting at {@link #SPRINT_COST} a tick), and a point more for each
 * {@link Stats#STAMINA_EVERY} of the NPC's Endurance ({@link #endurance}), at most {@link #ENDURANCE_MAX}, as a player's row.</li>
 * <li><b>Regrowth</b>: {@link #REGEN} a tick once it has stopped spending ({@link #PAUSE} after a sprint, {@link #ROLL_PAUSE} after
 * a roll). Out of a fight that's {@link #CALM_REGEN} times as fast and the pause is {@link #CALM_PAUSE} as long; in one, it's faster
 * by the NPC's Endurance ({@link Stats#fightRegen}: today's speed at none, the out-of-fight speed at 100).</li>
 * <li><b>Run dry</b>: the sprint stops, slowed for {@link #WINDED_TICKS} with a gasp and puffs of breath, and no sprinting again
 * until the pool is {@link #RECOVER_SHARE} full.</li>
 * <li><b>Rolls</b>: a bandit's or an assassin's roll out of a blow ({@link NpcDodge}) costs {@link #ROLL_COST}, a player's dodge;
 * there's no roll while winded or with less than that left.</li>
 * </ul>
 * An NPC is looked at every {@link #STEP} ticks while its AI runs (so only near players), and kept here only while it's sprinting
 * or its pool isn't full: a rested NPC costs a single check. The pool isn't saved: an NPC loads rested.
 */
public final class NpcStamina {
	// ===== the knobs (the same as a player's row in Jaymo's Powers) ==================================================
	/** A full pool, before Endurance. */
	public static final float MAX = 20.0F;
	/** The most Endurance adds to it. */
	static final int ENDURANCE_MAX = 10;
	/** Spent a tick sprinting: a full pool lasts twenty seconds. */
	static final float SPRINT_COST = 0.05F;
	/** How much faster a sprint is than the walk it's on (the game's sprint gives 0.3; anything else is made up for). */
	static final double SPRINT_SHARE = 0.3;
	/** Regrown a tick in a fight with no Endurance (a player's 1 every 10 ticks); out of a fight this many times as fast. */
	static final float REGEN = 0.1F, CALM_REGEN = 2.0F;
	/** No regrowth for this long (ticks) after a sprint, or after a roll; out of a fight the pause is this share as long. */
	static final int PAUSE = 20, ROLL_PAUSE = 20;
	static final float CALM_PAUSE = 0.5F;
	/** A roll out of a blow costs this (a player's dodge). */
	public static final float ROLL_COST = 6.0F;
	/** Run dry: slowed this long (ticks), and no sprint until the pool is this share full again. */
	static final int WINDED_TICKS = 60;
	static final float RECOVER_SHARE = 0.3F;
	/** It sprints to a foe further off than this (blocks), and walks the rest. */
	static final double CHASE_FROM = 6.0;
	/** Hit or hurt within this long (ticks): in a fight (a player's rule in Jaymo's Powers). */
	static final int FIGHT_TICKS = 200;
	/** Looked at every this many ticks. */
	static final int STEP = 5;
	/** Endurance by who they are; each NPC is this much either side of theirs (by its id, so always the same). */
	static final int ENDURANCE_RULER = 60, ENDURANCE_GUARD = 55, ENDURANCE_RAIDER = 50, ENDURANCE_WORKER = 45, ENDURANCE_VILLAGER = 30,
		ENDURANCE_CHILD = 25, ENDURANCE_ELDER = 10, ENDURANCE_SPREAD = 10;
	// ================================================================================================================

	/** What tops the game's sprint up to {@link #SPRINT_SHARE}, if it isn't 0.3 (multiplies the total, as the game's does). */
	private static final double TOP_UP = (1.0 + SPRINT_SHARE) / 1.3 - 1.0;
	private static final Identifier TOP_UP_ID = JaymosKingdoms.id("npc_sprint");

	private static final class State {
		float left, max;
		int endurance;
		boolean winded, running;
		long pausedUntil, windedUntil;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private NpcStamina() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	// ---- reading ---------------------------------------------------------------------------------------------------------

	/** {@code mob}'s pool now (full if it isn't kept), and its whole. */
	public static float left(Mob mob) {
		State s = STATES.get(mob);
		return s != null ? s.left : whole(mob);
	}

	/** Whether {@code mob} has run dry and not yet got its breath back. */
	public static boolean winded(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.winded;
	}

	/** Whether {@code mob} has {@code cost} to spend: not winded, and that much left. */
	public static boolean canSpend(Mob mob, float cost) {
		if (!NpcPace.humanoid(mob)) {
			return true;
		}
		State s = STATES.get(mob);
		return s == null || !s.winded && s.left >= cost;
	}

	/** {@code mob} spends {@code cost} on a move (a roll): the regrowth pauses. */
	public static void spend(Mob mob, float cost) {
		if (!NpcPace.humanoid(mob)) {
			return;
		}
		State s = state(mob);
		long now = mob.level().getGameTime();
		s.left = Math.max(0.0F, s.left - cost);
		s.pausedUntil = Math.max(s.pausedUntil, now + pause(mob, ROLL_PAUSE));
		if (s.left <= 0.0F) {
			windOut(mob, s, now);
		}
	}

	/** The Endurance an NPC has (0 to 100): by who it is, and a little either way. */
	public static int endurance(Mob mob) {
		int base;
		if (mob instanceof Folk folk) {
			int role = folk.role();
			Folk.Role spec = Folk.role(role);
			base = role == Folk.KING || role == Folk.LORD || role == Folk.CHIEF ? ENDURANCE_RULER
				: role == Folk.BARBARIAN ? ENDURANCE_RAIDER
				: spec != null && spec.combatant() ? ENDURANCE_GUARD
				: ENDURANCE_WORKER;
		} else if (mob instanceof CordonFolk) {
			base = ENDURANCE_RULER;
		} else if (mob instanceof AbstractIllager) {
			base = ENDURANCE_RAIDER;
		} else if (mob instanceof Witch) {
			base = ENDURANCE_VILLAGER;
		} else if (mob.isBaby()) {
			base = ENDURANCE_CHILD;
		} else if (OldAge.elder(mob)) {
			base = ENDURANCE_ELDER;
		} else if (mob instanceof Villager v && McaCompat.isGuard(v)) {
			base = ENDURANCE_GUARD;
		} else if (NpcDodge.bandit(mob)) {
			base = ENDURANCE_RAIDER;
		} else {
			base = ENDURANCE_VILLAGER;
		}
		int spread = Math.floorMod(mob.getUUID().hashCode() * 31 + 7, ENDURANCE_SPREAD * 2 + 1) - ENDURANCE_SPREAD;
		return Math.clamp(base + spread, 0, Stats.MAX);
	}

	/** A whole pool for {@code mob}: {@link #MAX} and what its Endurance adds. */
	private static float whole(Mob mob) {
		return MAX + Math.min(ENDURANCE_MAX, endurance(mob) / Stats.STAMINA_EVERY);
	}

	private static State state(Mob mob) {
		return STATES.computeIfAbsent(mob, m -> {
			State s = new State();
			s.endurance = endurance(m);
			s.max = MAX + Math.min(ENDURANCE_MAX, s.endurance / Stats.STAMINA_EVERY);
			s.left = s.max;
			return s;
		});
	}

	// ---- the tick (NpcStaminaMixin: the end of every NPC's AI step) -------------------------------------------------------

	/** Every tick of {@code mob}'s AI; it's looked at every {@link #STEP}. */
	public static void aiStep(Mob mob) {
		if ((mob.tickCount + mob.getId()) % STEP != 0 || !(mob.level() instanceof ServerLevel level) || !NpcPace.humanoid(mob)) {
			return;
		}
		State s = STATES.get(mob);
		boolean wants = wantsToRun(mob);
		if (s == null && !wants) {
			// (rested and walking: nothing to keep)
			if (mob.isSprinting()) {
				run(mob, false);
			}
			return;
		}
		if (s == null) {
			s = state(mob);
		}
		long now = level.getGameTime();
		if (s.winded && now >= s.windedUntil && s.left >= s.max * RECOVER_SHARE) {
			s.winded = false;
		}
		boolean running = wants && !s.winded && s.left > 0.0F;
		if (running) {
			s.left -= SPRINT_COST * STEP;
			s.pausedUntil = now + pause(mob, PAUSE);
			if (s.left <= 0.0F) {
				windOut(mob, s, now);
				running = false;
			}
		} else if (now >= s.pausedUntil) {
			s.left = Math.min(s.max, s.left + regen(mob, s) * STEP);
		}
		if (running != mob.isSprinting()) {
			run(mob, running);
		}
		s.running = running;
		if (s.winded && now < s.windedUntil && (now / STEP) % 4 == 0) {
			breath(level, mob);
		}
		if (!running && !s.winded && s.left >= s.max) {
			STATES.remove(mob);
		}
	}

	/** Regrowth a tick: out of a fight {@link #CALM_REGEN} times; in one, by its Endurance. */
	private static float regen(Mob mob, State s) {
		return REGEN * (fighting(mob) ? 1.0F + Stats.fightRegen(s.endurance) : CALM_REGEN);
	}

	/** {@code ticks} of pause, shortened out of a fight. */
	private static int pause(Mob mob, int ticks) {
		return fighting(mob) ? ticks : Math.round(ticks * CALM_PAUSE);
	}

	/** In a fight: a foe in its sights, or it hit or was hit within {@link #FIGHT_TICKS}. */
	static boolean fighting(Mob mob) {
		if (target(mob) != null) {
			return true;
		}
		int now = mob.tickCount;
		int hit = mob.getLastHurtMobTimestamp();
		return hit > 0 && now - hit < FIGHT_TICKS || mob.getLastHurtByMob() != null && now - mob.getLastHurtByMobTimestamp() < FIGHT_TICKS;
	}

	/** Its foe: the goal-driven target, or (MCA's guards, villagers) the brain's. */
	private static @Nullable LivingEntity target(Mob mob) {
		LivingEntity target = mob.getTarget();
		if (target == null && mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			target = mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
		}
		return target != null && target.isAlive() ? target : null;
	}

	/** Whether {@code mob} has somewhere to be fast: running for its life, hurrying, or a foe some way off. */
	static boolean wantsToRun(Mob mob) {
		if (mob.isPassenger() || mob.isVehicle() || mob.isSleeping() || mob.isInWater() || mob.isInLava() || !mob.onGround() && mob.fallDistance > 1.0
			|| Downed.isDowned(mob) || Captives.bound(mob) || mob.isUsingItem() || mob.getNavigation().isDone()) {
			return false;
		}
		if (Emergencies.hurrying(mob) || Frights.scared(mob.getUUID()) || mob instanceof Villager v && McaCompat.panicking(v) || fleeing(mob)) {
			return true;
		}
		LivingEntity foe = target(mob);
		if (foe == null || mob.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem)) {
			return false;
		}
		return mob.distanceToSqr(foe) > CHASE_FROM * CHASE_FROM;
	}

	/** A flee or keep-away goal running (our folk's, the game's, anyone's). */
	private static boolean fleeing(Mob mob) {
		for (WrappedGoal goal : ((MobAccessor) mob).jaymoskingdoms$goals().getAvailableGoals()) {
			if (goal.isRunning() && (goal.getGoal() instanceof PanicGoal || goal.getGoal() instanceof AvoidEntityGoal<?>)) {
				return true;
			}
		}
		return false;
	}

	/** Starts or stops the sprint: the game's (its speed, its dust, its look), topped up to {@link #SPRINT_SHARE}. */
	private static void run(Mob mob, boolean on) {
		mob.setSprinting(on);
		if (Math.abs(TOP_UP) < 1.0E-6) {
			return;
		}
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (on) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(TOP_UP_ID, TOP_UP, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			speed.removeModifier(TOP_UP_ID);
		}
	}

	/** Run dry: the sprint stops, slowed, a gasp. */
	private static void windOut(Mob mob, State s, long now) {
		s.left = 0.0F;
		s.winded = true;
		s.windedUntil = now + WINDED_TICKS;
		s.running = false;
		if (mob.isSprinting()) {
			run(mob, false);
		}
		mob.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WINDED_TICKS, 0, false, false, false));
		mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_BREATH, mob.getSoundSource(), 0.8F,
			mob.isBaby() ? 1.4F : 0.85F + mob.getRandom().nextFloat() * 0.15F);
	}

	/** A puff of breath in front of its face. */
	private static void breath(ServerLevel level, Mob mob) {
		Vec3 look = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		level.sendParticles(ParticleTypes.POOF, mob.getX() + look.x * 0.4, mob.getEyeY() - 0.1, mob.getZ() + look.z * 0.4, 1, 0.03, 0.03, 0.03, 0.005);
	}
}
