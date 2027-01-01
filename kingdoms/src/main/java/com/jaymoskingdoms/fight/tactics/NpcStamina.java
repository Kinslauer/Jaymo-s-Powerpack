package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.player.faith.CordonFolk;
import com.jaymoskingdoms.CrimeWord;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Emergencies;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.OldAge;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.RunForHelp;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.fight.pathing.NpcPace;
import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * NPCs sprint, and tire. Andy (2026-12-04): "i like the slow movement on npcs, but they should also be able to sprint and should
 * have to also manage their stamina." The people of the world keep their slow pace ({@link NpcPace}); a sprint is a burst on top of
 * it (the game's own sprint, {@link #SPRINT_SHARE}), paid for out of a pool that works the way a player's stamina bar does in Jaymo's
 * Powers ({@code stamina.Feathers}), with the same numbers. Andy's picks (the NPC sprint pick page) are below.
 * <ul>
 * <li><b>Who</b> ({@link #runner}): every humanoid NPC that has the slow pace ({@link NpcPace#humanoid}), and the humanoid monsters
 * (grown zombies of every kind, skeletons of every kind, piglins), who keep their own pace and only gain the sprint.</li>
 * <li><b>When</b> ({@link #wantsToRun}): only when it's urgent. Andy (2026-12-15): "they should walk unless it is urgent", and his
 * picks on what is (s3): running for their life (scared, panicking, a flee or keep-away goal, on fire), hurrying to or from a
 * fire or with a child in danger ({@link Emergencies#hurry}), fetching help or a guard, or a guard on its way to who called
 * ({@link RunForHelp}, {@link CrimeWord}), chasing a foe more than {@link #CHASE_FROM} away (in reach they drop back to their
 * fighting walk, and a guard answering a cry has a foe), and (s2) a grown villager very late for work or home ({@link #late}:
 * on its way while still more than {@link #VERY_LATE} off; nearer than that it walks, and says it's late if asked:
 * {@link TalkBusy}). Never riding, swimming, asleep, down, bound, using an item or holding a bow or crossbow. Nothing else:
 * not a stroll, not an errand, not the weather (that sprint, from the day plans' "door to door in the rain", had a whole town
 * sprinting through a snowstorm in his clip).</li>
 * <li><b>A brisk walk</b> ({@link #brisk}, s1): a grown villager out in the rain (not snow) on its way in under a roof walks a
 * little quicker ({@link #BRISK}), no sprint and no stamina spent.</li>
 * <li><b>Fleet fighters</b>: "some guards can be just as fast as you, making you forced to stay and fight, unless you arent wearing
 * as much armor or you have more stamina". A fighting NPC (guards, archers, rulers, the Cordon, MCA's guards) with
 * {@link #FLEET_FROM} Endurance or more sprints {@link #FLEET_SHARE} faster: a chasing guard about as fast as a sprinting player.
 * Only a veteran or master ({@link FightSkill}) runs that fast (Andy's fast-NPC pick r4, 2026-12-18): a green or trained one with
 * the Endurance sprints as the rest.
 * Armour tires the player's sprint (Powers' {@code Exertion}), so the lighter or the longer-winded one gets away.</li>
 * <li><b>The pool</b>: {@link #MAX} (a minute of sprinting at {@link #SPRINT_COST} a tick), and a point more for each
 * {@link Stats#STAMINA_EVERY} of the NPC's Endurance ({@link #endurance}), at most {@link #ENDURANCE_MAX}, as a player's bar.</li>
 * <li><b>Regrowth</b>: {@link #REGEN} times {@link #CALM_REGEN} a tick once it has stopped spending ({@link #PAUSE} after a sprint,
 * {@link #ROLL_PAUSE} after a roll, each {@link #CALM_PAUSE} as long), in a fight or out of one; in one it's faster by the NPC's
 * Endurance ({@link Stats#fightRegen}: half as fast again at 100). Andy (2026-12-08, the player's rule, and "same rule for NPCs"):
 * in a fight it keeps coming back unless the NPC is swinging, drawing a bow, using something or casting ({@link #swinging}, {@link #acting}), and for
 * {@link #ACT_AFTER} after.</li>
 * <li><b>Run dry</b>: the sprint stops, slowed for {@link #WINDED_TICKS} with a gasp and puffs of breath (not the undead), and no
 * sprinting until the pool is {@link #RECOVER_SHARE} full. One time in {@link #STOOP_ONE_IN} it stops dead instead, doubled over
 * for {@link #STOOP_TICKS} (stunned, crouched), even mid-fight: an opening. Never a leader (a boss would spend a stun resistance).</li>
 * <li><b>Rolls</b>: a bandit's or an assassin's roll out of a blow ({@link NpcDodge}) costs {@link #ROLL_COST}, a player's dodge;
 * no roll while winded or with less than that left.</li>
 * <li><b>Parries</b>: a player's parry of its blow takes {@link #PARRIED_COST} from it, a perfect one
 * {@link #PERFECT_PARRIED_COST} (the player gets their own stamina back, as ever: Powers' {@code Guard}).</li>
 * <li><b>The fight wind</b> (Andy's KingdomCome pick n2, 2026-12-18: "a hidden fight wind for NPCs: blows, blocks and dodges
 * spend it, a tired foe perfect-parries less and its guard breaks. No standing executions"): each blow it throws
 * ({@link #BLOW_COST}, {@link #RED_BLOW_COST}), each it parries ({@link #PARRY_COST}) and each caught on its blade or
 * shield ({@link #block}) spends from the same pool; under {@link #TIRED_FROM} it parries less ({@link #parryShare}), and
 * run dry its guard breaks till it has its breath back. A tired foe still goes down as ever, never executed standing.</li>
 * </ul>
 * An NPC is looked at every {@link #STEP} ticks while its AI runs (so only near players), and kept here only while it's sprinting
 * or its pool isn't full: a rested NPC costs a single check. The pool isn't saved: an NPC loads rested.
 */
public final class NpcStamina {
	// ===== the knobs (the same as a player's bar in Jaymo's Powers) =================================================
	/** A full pool, before Endurance: three times the old 20 like a player's (Andy, 2026-12-17: "triple the amount of wind", and NPCs too). */
	public static final float MAX = 60.0F;
	/** The most Endurance adds to it. */
	static final int ENDURANCE_MAX = 10;
	/** Spent a tick sprinting: a full pool lasts a minute. */
	static final float SPRINT_COST = 0.05F;
	/** How much faster a sprint is than the walk it's on (the game's sprint gives 0.3; anything more is topped up). */
	static final double SPRINT_SHARE = 0.3;
	/** A fleet fighter's sprint (a chasing guard then runs about 5.6 blocks a second, a sprinting player's pace), and from what Endurance. */
	static final double FLEET_SHARE = 0.48;
	static final int FLEET_FROM = 60;
	/** Regrown a tick in a fight with no Endurance (a player's 3 every 10 ticks); out of a fight this many times as fast. */
	static final float REGEN = 0.3F, CALM_REGEN = 1.5F;
	/** No regrowth for this long (ticks) after a sprint, or after a roll; out of a fight the pause is this share as long. */
	static final int PAUSE = 20, ROLL_PAUSE = 20;
	static final float CALM_PAUSE = 0.5F;
	/** Swinging or casting in a fight holds regrowth back till this long (ticks) after. */
	static final int ACT_AFTER = 10;
	/**
	 * A roll out of a blow costs this (a player's dodge, Powers' {@code Dodge}: Andy's KingdomCome pick d6 made it theirs); a
	 * player's parry of its blow costs it this, a perfect one this (a player's own perfect-parried blow, Powers' {@code Guard}).
	 */
	public static final float ROLL_COST = 11.0F, PARRIED_COST = 5.0F, PERFECT_PARRIED_COST = 9.0F;
	/**
	 * (Andy's KingdomCome pick n2: a hidden fight wind) A blow it throws costs this, a red one this (0.4 of a player's: their
	 * mobs' share), and a blow it parries this. A blow caught on its blade or its raised shield costs this share of the blow's
	 * damage (at least {@link #BLOCK_LEAST}).
	 */
	public static final float BLOW_COST = 1.2F, RED_BLOW_COST = 1.6F, PARRY_COST = 3.0F, BLOCK_SHARE = 0.6F, BLOCK_LEAST = 1.0F;
	/** Under this share of its pool its parries come less often, down to {@link #TIRED_LEAST} times as often when empty. */
	static final float TIRED_FROM = 0.5F, TIRED_LEAST = 0.3F;
	/** Run dry: slowed this long (ticks), and no sprint until the pool is this share full again. */
	static final int WINDED_TICKS = 60;
	static final float RECOVER_SHARE = 0.3F;
	/** One time in this many, running dry doubles it over where it stands, for this long (ticks). */
	static final int STOOP_ONE_IN = 3, STOOP_TICKS = 40;
	/** It sprints to a foe further off than this (blocks), and walks the rest. */
	static final double CHASE_FROM = 6.0;
	/** A villager this far (blocks) from its work or its bed when it should be there is late; this far, it sprints (s2). */
	public static final double LATE_FROM = 16.0, VERY_LATE = 48.0;
	/** (s1) A brisk walk in the rain: this much on its speed (multiplies the total; the ground pace goes with its square, about a sixth quicker). */
	static final double BRISK = 0.08;
	/** Hit or hurt within this long (ticks): in a fight (a player's rule in Jaymo's Powers). */
	static final int FIGHT_TICKS = 200;
	/** Looked at every this many ticks. */
	static final int STEP = 5;
	/** Endurance by who they are; each one is this much either side of theirs (by its id, so always the same). */
	static final int ENDURANCE_RULER = 60, ENDURANCE_GUARD = 55, ENDURANCE_RAIDER = 50, ENDURANCE_WORKER = 45, ENDURANCE_VILLAGER = 30,
		ENDURANCE_CHILD = 25, ENDURANCE_ELDER = 10, ENDURANCE_SPREAD = 10;
	/** The humanoid monsters' Endurance: the walking dead and bones, a wither skeleton, a piglin, a brute. */
	static final int ENDURANCE_DEAD = 40, ENDURANCE_WITHER = 55, ENDURANCE_PIGLIN = 50, ENDURANCE_BRUTE = 60;
	// ================================================================================================================

	private static final Identifier TOP_UP_ID = JaymosKingdoms.id("npc_sprint");
	private static final Identifier BRISK_ID = JaymosKingdoms.id("npc_brisk");

	private static final class State {
		float left, max;
		int endurance;
		boolean fleet, undead, leader, winded, running;
		long pausedUntil, windedUntil, stoopUntil, actingUntil;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private NpcStamina() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
		PowersCompat.onParry((player, attacker, perfect) -> {
			if (attacker instanceof Mob mob && runner(mob)) {
				spend(mob, perfect ? PERFECT_PARRIED_COST : PARRIED_COST);
			}
		});
	}

	// ---- who ---------------------------------------------------------------------------------------------------------------

	/** Who sprints and tires here: the humanoid NPCs and the humanoid monsters. */
	public static boolean runner(Mob mob) {
		// (a baby zombie is quick enough already)
		return NpcPace.humanoid(mob) || mob instanceof Zombie && !mob.isBaby() || mob instanceof AbstractSkeleton || mob instanceof AbstractPiglin;
	}

	/** A fighting NPC, for {@link #FLEET_FROM}: realm folk who fight (not camps' raiders), the Cordon, MCA's guards. */
	private static boolean fighter(Mob mob) {
		if (mob instanceof Folk folk) {
			Folk.Role spec = Folk.role(folk.role());
			return folk.role() != Folk.BARBARIAN && folk.role() != Folk.CHIEF && spec != null && spec.combatant();
		}
		return mob instanceof CordonFolk || mob instanceof Villager v && McaCompat.isGuard(v);
	}

	/** A leader: a king, a lord, a camp's chief. */
	private static boolean leader(Mob mob) {
		return mob instanceof Folk folk && (folk.role() == Folk.KING || folk.role() == Folk.LORD || folk.role() == Folk.CHIEF);
	}

	/** The Endurance an NPC has (0 to 100): by who it is, and a little either way. */
	public static int endurance(Mob mob) {
		int base;
		if (mob instanceof Folk folk) {
			int role = folk.role();
			Folk.Role spec = Folk.role(role);
			base = leader(mob) ? ENDURANCE_RULER
				: role == Folk.BARBARIAN ? ENDURANCE_RAIDER
				: spec != null && spec.combatant() ? ENDURANCE_GUARD
				: ENDURANCE_WORKER;
		} else if (mob instanceof CordonFolk) {
			base = ENDURANCE_RULER;
		} else if (mob instanceof AbstractIllager) {
			base = ENDURANCE_RAIDER;
		} else if (mob instanceof Witch) {
			base = ENDURANCE_VILLAGER;
		} else if (mob instanceof PiglinBrute) {
			base = ENDURANCE_BRUTE;
		} else if (mob instanceof AbstractPiglin) {
			base = mob.isBaby() ? ENDURANCE_CHILD : ENDURANCE_PIGLIN;
		} else if (mob instanceof WitherSkeleton) {
			base = ENDURANCE_WITHER;
		} else if (mob instanceof Zombie || mob instanceof AbstractSkeleton) {
			base = ENDURANCE_DEAD;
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

	// ---- reading and spending ------------------------------------------------------------------------------------------

	/** {@code mob}'s pool now (full if it isn't kept). */
	public static float left(Mob mob) {
		State s = STATES.get(mob);
		return s != null ? s.left : MAX + Math.min(ENDURANCE_MAX, endurance(mob) / Stats.STAMINA_EVERY);
	}

	/** The share of its pool {@code mob} has left (0 to 1; full if it isn't kept). */
	public static float share(Mob mob) {
		State s = STATES.get(mob);
		return s == null || s.max <= 0.0F ? 1.0F : s.left / s.max;
	}

	/** Whether {@code mob} has run dry and not yet got its breath back. */
	public static boolean winded(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.winded;
	}

	/** Whether {@code mob} has {@code cost} to spend: not winded, and that much left. */
	public static boolean canSpend(Mob mob, float cost) {
		if (!runner(mob)) {
			return true;
		}
		State s = STATES.get(mob);
		return s == null || !s.winded && s.left >= cost;
	}

	/** {@code mob} spends {@code cost} (a roll, a parried blow): the regrowth pauses, and it may run dry. */
	public static void spend(Mob mob, float cost) {
		if (!runner(mob) || !(mob.level() instanceof ServerLevel level) || cost <= 0.0F) {
			return;
		}
		State s = state(mob);
		long now = level.getGameTime();
		s.left = Math.max(0.0F, s.left - cost);
		s.pausedUntil = Math.max(s.pausedUntil, now + pause(mob, ROLL_PAUSE));
		if (s.left <= 0.0F && !s.winded) {
			windOut(level, mob, s, now);
		}
	}

	/** (n2) A blow of {@code damage} caught on its blade or shield: {@link #BLOCK_SHARE} of it from its wind. */
	public static void block(Mob mob, float damage) {
		spend(mob, Math.max(BLOCK_LEAST, damage * BLOCK_SHARE));
	}

	/**
	 * (n2) How its wind holds its parries back: 1 with {@link #TIRED_FROM} or more left, falling to {@link #TIRED_LEAST} as it
	 * empties, none at all winded.
	 */
	public static float parryShare(Mob mob) {
		if (!runner(mob)) {
			return 1.0F;
		}
		State s = STATES.get(mob);
		if (s == null) {
			return 1.0F;
		}
		if (s.winded) {
			return 0.0F;
		}
		float share = s.max <= 0.0F ? 1.0F : s.left / s.max;
		return share >= TIRED_FROM ? 1.0F : TIRED_LEAST + (1.0F - TIRED_LEAST) * share / TIRED_FROM;
	}

	private static State state(Mob mob) {
		return STATES.computeIfAbsent(mob, m -> {
			State s = new State();
			s.endurance = endurance(m);
			s.max = MAX + Math.min(ENDURANCE_MAX, s.endurance / Stats.STAMINA_EVERY);
			s.left = s.max;
			s.fleet = s.endurance >= FLEET_FROM && fighter(m);
			s.undead = m.is(EntityTypeTags.UNDEAD);
			s.leader = leader(m);
			return s;
		});
	}

	// ---- the tick (NpcStaminaMixin: the end of every mob's AI step) -------------------------------------------------------

	/** Every tick of {@code mob}'s AI; it's looked at every {@link #STEP}. */
	public static void aiStep(Mob mob) {
		if ((mob.tickCount + mob.getId()) % STEP != 0 || !(mob.level() instanceof ServerLevel level) || !runner(mob)) {
			return;
		}
		State s = STATES.get(mob);
		boolean wants = wantsToRun(mob);
		brisk(mob, !wants && brisk(mob));
		if (s == null && !wants) {
			// (rested and walking: nothing to keep)
			if (mob.isSprinting()) {
				run(mob, false, false);
			}
			return;
		}
		if (s == null) {
			s = state(mob);
		}
		long now = level.getGameTime();
		if (s.stoopUntil > 0 && now >= s.stoopUntil) {
			s.stoopUntil = 0;
			if (mob.getPose() == Pose.CROUCHING) {
				mob.setPose(Pose.STANDING);
			}
		}
		if (s.winded && now >= s.windedUntil && s.left >= s.max * RECOVER_SHARE) {
			s.winded = false;
		}
		boolean running = wants && !s.winded && s.left > 0.0F;
		if (running) {
			s.left -= SPRINT_COST * STEP;
			s.pausedUntil = now + pause(mob, PAUSE);
			if (s.left <= 0.0F) {
				windOut(level, mob, s, now);
				running = false;
			}
		} else {
			boolean fighting = fighting(mob);
			if (fighting && swinging(mob)) {
				s.actingUntil = Math.max(s.actingUntil, now + ACT_AFTER);
			}
			if (now >= s.pausedUntil && !(fighting && now < s.actingUntil)) {
				s.left = Math.min(s.max, s.left + regen(fighting, s) * STEP);
			}
		}
		if (running != mob.isSprinting()) {
			// (Andy's fast-NPC pick r4, 2026-12-18) the full-speed run takes the Endurance and a veteran's skill or better: green
			// and trained fighters always run a little slower than a player's sprint
			run(mob, running, s.fleet && FightSkill.atLeast(mob, FightSkill.VETERAN));
		}
		s.running = running;
		if (s.winded && !s.undead && now < s.windedUntil && (now / STEP) % 4 == 0) {
			breath(level, mob);
		}
		if (!running && !s.winded && s.stoopUntil == 0 && s.left >= s.max) {
			STATES.remove(mob);
		}
	}

	/** Regrowth a tick: {@link #CALM_REGEN} times {@link #REGEN}, and in a fight faster still by its Endurance. */
	private static float regen(boolean fighting, State s) {
		return REGEN * CALM_REGEN * (fighting ? 1.0F + Stats.fightRegen(s.endurance) : 1.0F);
	}

	/** {@code ticks} of pause, {@link #CALM_PAUSE} as long, in a fight or out of one. */
	private static int pause(Mob mob, int ticks) {
		return Math.round(ticks * CALM_PAUSE);
	}

	/**
	 * Whether {@code mob} is acting just now: mid-swing or a blow landed a moment ago, or drawing, aiming or using something
	 * other than a raised shield (a guard held doesn't stop the regrowth, as for a player).
	 */
	private static boolean swinging(Mob mob) {
		int landed = mob.getLastHurtMobTimestamp();
		return mob.isSwinging() || landed > 0 && mob.tickCount - landed < STEP + 1
			|| mob.isUsingItem() && !mob.getUseItem().has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
	}

	/**
	 * {@code mob} acts for {@code ticks} (a spell thrown, {@link Casting}): in a fight its pool doesn't regrow till
	 * {@link #ACT_AFTER} after. Nothing for an NPC that keeps no pool, or one that's rested.
	 */
	public static void acting(Mob mob, int ticks) {
		State s = STATES.get(mob);
		if (s != null) {
			s.actingUntil = Math.max(s.actingUntil, mob.level().getGameTime() + Math.max(0, ticks) + ACT_AFTER);
		}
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

	/** Its foe: the goal-driven target, or (MCA's guards, piglins) the brain's. */
	private static @Nullable LivingEntity target(Mob mob) {
		LivingEntity target = mob.getTarget();
		if (target == null && mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			target = mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
		}
		return target != null && target.isAlive() ? target : null;
	}

	/** Whether {@code mob} has somewhere to be fast: running for its life, hurrying, late, or a foe some way off. */
	static boolean wantsToRun(Mob mob) {
		if (mob.isPassenger() || mob.isVehicle() || mob.isSleeping() || mob.isInWater() || mob.isInLava() || !mob.onGround() && mob.fallDistance > 1.0
			|| mob.getNavigation().isDone() || Downed.isDowned(mob) || Captives.bound(mob) || mob.isUsingItem()) {
			return false;
		}
		if (Emergencies.hurrying(mob) || Frights.scared(mob.getUUID()) || mob instanceof Villager v && McaCompat.panicking(v) || fleeing(mob)
			|| mob.isOnFire() || RunForHelp.running(mob) || CrimeWord.running(mob)) {
			return true;
		}
		LivingEntity foe = target(mob);
		if (foe == null) {
			// ((s2) very late for work or bed; nothing else out of a fight: Andy, 2026-12-15, "walk unless it is urgent")
			return mob instanceof Villager v && late(v, VERY_LATE);
		}
		if (mob.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem) || FightStances.breathing(mob)) {
			return false;
		}
		// (people run until the stance is taken, the reckless all the way into reach: FightStances; the rest past CHASE_FROM)
		return FightStances.person(mob) ? MobCombat.gap(mob, foe) > FightStances.runFrom(mob) : mob.distanceToSqr(foe) > CHASE_FROM * CHASE_FROM;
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

	/**
	 * A grown villager whose day says work (or bed) while its job site (or home) is still more than {@link #LATE_FROM} away, and
	 * on its way there (s2: it says so if asked, and keeps moving, {@link TalkBusy}). Children aren't late: they walk (s4).
	 */
	public static boolean late(Villager v) {
		return !v.getNavigation().isDone() && late(v, LATE_FROM);
	}

	/** {@link #late}, more than {@code from} away. */
	public static boolean late(Villager v, double from) {
		if (v.isBaby()) {
			return false;
		}
		Brain<?> brain = v.getBrain();
		MemoryModuleType<GlobalPos> where = brain.isActive(Activity.WORK) ? MemoryModuleType.JOB_SITE
			: brain.isActive(Activity.REST) ? MemoryModuleType.HOME : null;
		if (where == null || !brain.hasMemoryValue(where)) {
			return false;
		}
		Optional<GlobalPos> at = brain.getMemory(where);
		return at.isPresent() && at.get().dimension() == v.level().dimension()
			&& at.get().pos().distToCenterSqr(v.position()) > from * from;
	}

	/**
	 * (s1) A grown villager out in the rain (not snow: {@code isRainingAt} is rain only, under the open sky) on its way in under
	 * a roof (where its walk ends is roofed): a brisk walk, not a sprint.
	 */
	static boolean brisk(Mob mob) {
		if (!(mob instanceof Villager v) || v.isBaby() || !(mob.level() instanceof ServerLevel level) || !level.isRaining()
			|| mob.getNavigation().isDone() || !level.isRainingAt(mob.blockPosition().above())) {
			return false;
		}
		net.minecraft.core.BlockPos to = mob.getNavigation().getTargetPos();
		return to != null && Loaded.made(level, to) && !level.canSeeSky(to.above());
	}

	/** Puts the brisk walk on or takes it off. */
	private static void brisk(Mob mob, boolean on) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (on) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(BRISK_ID, BRISK, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (speed.hasModifier(BRISK_ID)) {
			speed.removeModifier(BRISK_ID);
		}
	}

	/** Starts or stops the sprint: the game's (its speed, its dust), topped up for a fleet fighter. */
	private static void run(Mob mob, boolean on, boolean fleet) {
		mob.setSprinting(on);
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		double share = fleet ? FLEET_SHARE : SPRINT_SHARE;
		// (the game's sprint multiplies the total by 1.3; this makes it 1 + share)
		double topUp = (1.0 + share) / 1.3 - 1.0;
		if (on && Math.abs(topUp) > 1.0E-6) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(TOP_UP_ID, topUp, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			speed.removeModifier(TOP_UP_ID);
		}
	}

	/** Run dry: the sprint stops, slowed, a gasp; now and then it doubles over where it stands. */
	private static void windOut(ServerLevel level, Mob mob, State s, long now) {
		s.left = 0.0F;
		s.winded = true;
		s.windedUntil = now + WINDED_TICKS;
		s.running = false;
		if (mob.isSprinting()) {
			run(mob, false, false);
		}
		mob.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WINDED_TICKS, 0, false, false, false));
		// (Andy's KingdomCome pick n2) out of wind, its guard breaks: a raised one knocked aside, its blade's catches gone, and
		// none raised again till it has its breath back (MobShields, MobBlocks, MobParry)
		if (!MobShields.disable(level, mob, WINDED_TICKS / 20.0F)) {
			MobBlocks.broken(mob);
		}
		if (!s.undead) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_BREATH, mob.getSoundSource(), 0.8F,
				mob.isBaby() ? 1.4F : 0.85F + mob.getRandom().nextFloat() * 0.15F);
		}
		if (!s.leader && mob.onGround() && mob.getRandom().nextInt(STOOP_ONE_IN) == 0 && PowersCompat.stun(mob, STOOP_TICKS)) {
			// (doubled over, hands to its knees: low, as a roll shows on every humanoid body)
			mob.getNavigation().stop();
			mob.setPose(Pose.CROUCHING);
			s.stoopUntil = now + STOOP_TICKS;
		}
	}

	/** A puff of breath in front of its face. */
	private static void breath(ServerLevel level, Mob mob) {
		Vec3 look = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		level.sendParticles(ParticleTypes.POOF, mob.getX() + look.x * 0.4, mob.getEyeY() - 0.1, mob.getZ() + look.z * 0.4, 1, 0.03, 0.03, 0.03, 0.005);
	}
}
