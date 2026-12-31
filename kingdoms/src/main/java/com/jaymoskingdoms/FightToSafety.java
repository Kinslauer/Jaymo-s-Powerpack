package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FighterPosture;
import com.jaymoskingdoms.fight.tactics.Grapples;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fighting their way to safety. Andy (2026-12-23), the Unlit's acolytes stabbed in the back the whole way down a crypt hall by
 * the Stray they ran from: "These acolytes seem to be running scared when they should be fighting, anyone who decides to run
 * should fight to safety if in a situation like this." His picks on the fight-to-safety page:
 * <ul>
 * <li><b>Who</b> (a1): every grown one who runs (townsfolk in a fright or MCA's panic, one running for help, a guard whose band
 * broke, one a brutal kill scared off ({@link Dread}), and fighters falling back ({@link BreakOff})). Children never turn: they
 * run on, and beg if caught.</li>
 * <li><b>From whom</b> (a2): a monster or beast, or a person out to kill (armed: a blade, an axe, a spear, a mace, a bow; or one who struck them and
 * drew blood). One
 * only roughing them up with bare fists, or a guard come to arrest them, is still begged ({@link SelfPreservation}). Never a
 * creeper: that one they only run from.</li>
 * <li><b>When</b> (w1): the foe is on them ({@link #PRESS}, after them or it struck them lately) and either their way out is shut
 * (nowhere left to run, or the foe stands across the way, {@link #shut}) or it struck them again since they started running.</li>
 * <li><b>How</b> (w2): they strike it with what's in hand (fists if nothing, the blows {@link MobCombat} gives every fighter),
 * each blow that lands shoves it back ({@link #SHOVE}), and they run on the moment there's room: the foe {@link #ROOM} off,
 * reeling after a blow, or down. Their brain (MCA's panic, the frights) then picks the way again.</li>
 * <li><b>Words</b> (w3): one short line as they turn ({@code speech.jaymoskingdoms.fight_free.*}), at most once a fight.</li>
 * </ul>
 * MCA's own quarter-health panic for guards is gone ({@code McaGuardPanicMixin}, f1): fighters fall back only by
 * {@link BreakOff}, and one pressed while falling back fights on ({@link #pressed}). The Unlit hold their own ground to the last
 * ({@link Unlit#holdsGround}, f2).
 */
public final class FightToSafety {
	/** A foe this near (blocks) is on them; at this far it has left them room to run on. */
	static final double PRESS = 3.0, ROOM = 4.5;
	/** A blow within this (ticks) counts as the foe being at them; one this long into the run counts as struck while running. */
	static final int STRUCK_RECENT = 60, CAUGHT_AFTER = 10;
	/** The foe stands across their way when it's within this of the way's bearing (cosine: 60 degrees either side). */
	static final double ACROSS = 0.5;
	/** Their way's end this near (blocks): it's run as far as it can. */
	static final double THERE = 1.5;
	/** How often a runner looks to turn (ticks); the longest one turn lasts before it's looked at afresh (ticks). */
	static final int LOOK = 5;
	static final long LONGEST = 20L * 20;
	/** Without Better Combat: a blow this often (ticks). Each blow that lands shoves the foe back this hard. */
	static final int BLOW_GAP = 16;
	static final double SHOVE = 0.45;
	/** A line at most this often each (ticks), heard this far (blocks). */
	static final long SAY_GAP = 20L * 30;
	static final int LINES = 4;
	static final double SAY_RANGE = 16.0;

	private static final class Turn {
		final LivingEntity foe;
		final long since;
		boolean landed;

		Turn(LivingEntity foe, long since) {
			this.foe = foe;
			this.since = since;
		}
	}

	private static final Map<Mob, Turn> TURNED = new WeakHashMap<>();
	/** When (its tickCount) each runner started running: a blow after that caught them on the run. */
	private static final Map<Mob, Integer> RAN_SINCE = new WeakHashMap<>();
	private static final Map<Mob, Long> NEXT_BLOW = new WeakHashMap<>();
	private static final Map<Mob, Long> SAID = new WeakHashMap<>();

	private FightToSafety() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && source.getEntity() instanceof Mob m) {
				Turn t = TURNED.get(m);
				if (t != null && t.foe == entity) {
					// (w2) the blow that lands shoves it back, to make room to run
					t.landed = true;
					entity.knockback(SHOVE, m.getX() - entity.getX(), m.getZ() - entity.getZ(), source, 0.0F);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TURNED.clear();
			RAN_SINCE.clear();
			NEXT_BLOW.clear();
			SAID.clear();
		});
	}

	/** {@code e} has turned on whoever was on it, fighting its way out. */
	public static boolean turned(@Nullable Entity e) {
		return e instanceof Mob m && TURNED.containsKey(m);
	}

	// ---- villagers (Workers.step) --------------------------------------------------------------------------------------

	/** One tick of a villager's ({@code Workers.step}): true while it's fighting its way out, its brain waiting meanwhile. */
	public static boolean brainStep(Mob mob) {
		if (!(mob instanceof Villager v) || !(v.level() instanceof ServerLevel level)) {
			return false;
		}
		Turn t = TURNED.get(v);
		if (t != null) {
			if (fight(level, v, t, true)) {
				return true;
			}
			release(v);
			return false;
		}
		if (!able(v) || !running(v)) {
			RAN_SINCE.remove(v);
			return false;
		}
		int since = RAN_SINCE.computeIfAbsent(v, k -> v.tickCount);
		if ((v.tickCount + v.getId()) % LOOK != 0) {
			return false;
		}
		LivingEntity foe = presser(v, since, way(v));
		if (foe == null) {
			return false;
		}
		turn(level, v, foe);
		return true;
	}

	/** Running: in MCA's panic or a fright of ours, off for help, or scared off by a brutal kill. */
	private static boolean running(Villager v) {
		return McaCompat.panicking(v) || v.getBrain().isActive(Activity.PANIC) || Frights.scared(v.getUUID()) || Dread.frightened(v)
			|| RunForHelp.running(v);
	}

	/** Where a villager is running to: its walk target, else where its feet are taking it; null if nowhere. */
	private static @Nullable BlockPos way(Villager v) {
		WalkTarget walk = v.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null);
		if (walk != null) {
			return walk.getTarget().currentBlockPosition();
		}
		return v.getNavigation().getTargetPos();
	}

	// ---- any mob running by our hand (Dread) ---------------------------------------------------------------------------

	/**
	 * One look at {@code m} (every few ticks), running in fright ({@link Dread}): true while it's fighting its way out, set on
	 * the foe so its own fight goals strike (its run waits meanwhile).
	 */
	public static boolean mobStep(ServerLevel level, PathfinderMob m) {
		if (m instanceof Villager) {
			// (a villager turns in its own step, brainStep)
			return TURNED.containsKey(m);
		}
		Turn t = TURNED.get(m);
		if (t != null) {
			if (fight(level, m, t, false)) {
				return true;
			}
			release(m);
			m.setTarget(null);
			return false;
		}
		if (!able(m)) {
			return false;
		}
		int since = RAN_SINCE.computeIfAbsent(m, k -> m.tickCount);
		LivingEntity foe = presser(m, since, m.getNavigation().getTargetPos());
		if (foe == null) {
			return false;
		}
		turn(level, m, foe);
		m.setTarget(foe);
		return true;
	}

	/** {@code m}'s run (from {@link Dread}) is over. */
	public static void ranOut(Mob m) {
		RAN_SINCE.remove(m);
		if (TURNED.remove(m) != null) {
			m.getNavigation().stop();
		}
	}

	// ---- one falling back (BreakOff) -----------------------------------------------------------------------------------

	/**
	 * (f1) {@code m}, falling back from a fight toward {@code to}, is pressed: the foe on it now, if it's caught or its way is
	 * shut ({@link BreakOff} then has it fight on); else null.
	 */
	public static @Nullable LivingEntity pressed(Mob m, int since, @Nullable BlockPos to) {
		return able(m) ? presser(m, since, to) : null;
	}

	// ---- the turn ------------------------------------------------------------------------------------------------------

	/** Grown, on its feet and free: one this is for (a1: children run on). */
	private static boolean able(Mob m) {
		if (!m.isAlive() || m.isRemoved() || m.isBaby() || m.isNoAi() || m.isPassenger() || m.isSleeping() || Downed.isDowned(m)
			|| !Temperaments.humanoid(m)) {
			return false;
		}
		if (Captives.bound(m) || Arrests.held(m) || Grapples.held(m)) {
			return false;
		}
		// (running from a blast: no stopping for anything)
		return !(m instanceof PathfinderMob pm && CreeperFlight.fleeing(pm));
	}

	/**
	 * (w1) The foe pressing {@code m} that it should turn on: on it ({@link #PRESS}: after it, or it struck it lately), one it
	 * turns on (a2), and either it struck {@code m} again since it started running ({@code since}, its tickCount) or it stands
	 * across the way to {@code to} ({@link #shut}). The nearest such; null if none.
	 */
	private static @Nullable LivingEntity presser(Mob m, int since, @Nullable BlockPos to) {
		LivingEntity best = null;
		double bestD = PRESS * PRESS;
		String mine = Comrades.side(m);
		LivingEntity struck = m.getLastHurtByMob();
		int struckAt = m.getLastHurtByMobTimestamp();
		for (LivingEntity e : m.level().getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(PRESS), e -> e != m && valid(e))) {
			boolean hit = e == struck && m.tickCount - struckAt <= STRUCK_RECENT;
			boolean after = e instanceof Mob em && after(em, m);
			if (!hit && !after) {
				continue;
			}
			double d = e.distanceToSqr(m);
			if (d >= bestD || e instanceof Creeper || Comrades.side(e).equals(mine) || !turnsOn(m, e)) {
				continue;
			}
			boolean caught = hit && struckAt >= since + CAUGHT_AFTER;
			if (!caught && !shut(m, e, to)) {
				continue;
			}
			best = e;
			bestD = d;
		}
		return best;
	}

	/** {@code e} is set on {@code m} (its goal target or its brain's; unchecked, so no {@code canAttack} runs here). */
	private static boolean after(Mob e, Mob m) {
		// (as Rulers.target: a brain without the memory, a zombie's say, throws on getMemory)
		return e.getTargetUnchecked() == m || e.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
			&& e.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == m;
	}

	/** On its feet and in the fight: alive, here, not downed, not a creative or spectating player. */
	private static boolean valid(@Nullable LivingEntity e) {
		return e != null && e.isAlive() && !e.isRemoved() && !Downed.isDowned(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	/**
	 * (a2) {@code foe} is one {@code runner} fights free of: a monster or a beast, or a person out to kill (armed, or the one
	 * who struck them and they're bleeding). One roughing them up with bare fists, or a guard making an arrest, is begged
	 * instead ({@link SelfPreservation}).
	 */
	static boolean turnsOn(LivingEntity runner, LivingEntity foe) {
		if (foe instanceof Enemy || !Temperaments.humanoid(foe) && !(foe instanceof Player)) {
			return true;
		}
		if (Arrests.busy(foe)) {
			return false;
		}
		ItemStack hand = foe.getMainHandItem();
		if (Blows.weapon(hand) || hand.getItem() instanceof BowItem || hand.getItem() instanceof CrossbowItem) {
			return true;
		}
		// (already drew their blood: Jaymo's Powers' cuts)
		return runner.getLastHurtByMob() == foe && PowersCompat.cuts(runner) > 0;
	}

	/**
	 * Its way out is shut: nowhere to run ({@code to} null, or there already, or its feet have given up the way), or {@code foe}
	 * stands across the way (within {@link #ACROSS} of its bearing and nearer than its end).
	 */
	private static boolean shut(Mob m, LivingEntity foe, @Nullable BlockPos to) {
		if (to == null) {
			return true;
		}
		Vec3 here = m.position();
		Vec3 toWay = Vec3.atBottomCenterOf(to).subtract(here).multiply(1.0, 0.0, 1.0);
		double wayLength = toWay.length();
		if (wayLength < THERE || m.getNavigation().isDone()) {
			return true;
		}
		Vec3 toFoe = foe.position().subtract(here).multiply(1.0, 0.0, 1.0);
		double foeLength = toFoe.length();
		if (foeLength < 1.0E-3) {
			return true;
		}
		return foeLength < wayLength && toWay.dot(toFoe) / (wayLength * foeLength) >= ACROSS;
	}

	/** {@code m} turns on {@code foe}: its run waits, and it says so (w3). */
	private static void turn(ServerLevel level, Mob m, LivingEntity foe) {
		TURNED.put(m, new Turn(foe, level.getGameTime()));
		m.getNavigation().stop();
		if (m instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		// (a run's no-blows tag, Dread's: off while it fights)
		m.removeTag(MobCombat.WAITING_TAG);
		say(level, m);
	}

	/**
	 * One step of a turn: false once it has room to run on (w2), or the foe is down or gone. {@code own}: a villager, whose
	 * brain waits, so it steps in and strikes here; else it's kept set on the foe and its own goals fight.
	 */
	private static boolean fight(ServerLevel level, Mob m, Turn t, boolean own) {
		LivingEntity foe = t.foe;
		long now = level.getGameTime();
		if (!able(m) || !valid(foe) || foe.level() != m.level() || now - t.since > LONGEST) {
			return false;
		}
		if (m.distanceTo(foe) >= ROOM || t.landed && foe instanceof Mob fm && FighterPosture.reeling(fm)) {
			// room to run on: the foe shoved off, or reeling from a blow
			return false;
		}
		if (!own) {
			if (m.getTargetUnchecked() != foe) {
				m.setTarget(foe);
			}
			return true;
		}
		m.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (m.isWithinMeleeAttackRange(foe)) {
			m.getNavigation().stop();
		} else if (m.getNavigation().isDone() || now % 10L == 0L) {
			// (in its way, just out of reach: a step in)
			m.getNavigation().moveTo(foe, 1.0);
		}
		strike(level, m, foe, now);
		return true;
	}

	/** A blow at {@code foe}: the one every NPC fighter swings ({@link MobCombat}), else a plain one. */
	private static void strike(ServerLevel level, Mob m, LivingEntity foe, long now) {
		if (com.jaymoskingdoms.BetterCombatBridge.fight(m, foe, true)) {
			return;
		}
		if (MobCombat.ENABLED && MobCombat.humanoid(m)) {
			if (MobCombat.handles(m)) {
				MobCombat.attackTick(m, foe);
			} else {
				MobCombat.plainBlow(m, foe);
			}
			return;
		}
		if (now < NEXT_BLOW.getOrDefault(m, 0L) || !m.isWithinMeleeAttackRange(foe) || !m.getSensing().hasLineOfSight(foe)) {
			return;
		}
		NEXT_BLOW.put(m, now + BLOW_GAP);
		m.swingForAttack(InteractionHand.MAIN_HAND);
		if (m.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
			m.doHurtTarget(level, foe);
		} else {
			foe.hurtServer(level, level.damageSources().mobAttack(m), 1.0F);
		}
	}

	/** It runs on: its brain (or its run) takes it again, and picks the way afresh. */
	private static void release(Mob m) {
		TURNED.remove(m);
		m.getNavigation().stop();
		if (m instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	/** (w3) One short line as it turns, at most once a fight. */
	public static void say(ServerLevel level, Mob m) {
		long now = level.getGameTime();
		Long said = SAID.get(m);
		if (said != null && now - said < SAY_GAP) {
			return;
		}
		SAID.put(m, now);
		Speech.say(level, m, Component.translatable("speech.jaymoskingdoms.fight_free." + level.getRandom().nextInt(LINES)), Speech.RED, SAY_RANGE);
	}
}
