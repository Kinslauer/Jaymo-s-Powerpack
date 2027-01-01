package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.stealth.Hearing;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/**
 * The goblins' racket. Andy, 2026-12-23: "more of the goblins should call at a time, and they go as long as there is
 * conflict, as a type of auditory deterrent"; and of its sound, "add more clanging and other sounds, because it really is a
 * racket". While a goblin village has a foe on its ground, and for {@link #LINGER} after the last one leaves or dies
 * ({@link CampAlarm}), three or four of its goblins keep up a din of pots and pans, hand-drums, rattles, crooked horns and
 * yelling, each starting a fresh wave of it before the last has died so it never goes quiet. A goblin raiding band does the
 * same from when it is first seen until its raid ends ({@link Raids}).
 * <p>It works on the nervous: animals within {@link #SCARE} blocks of one making it bolt (not a tamed or ridden one, nor the
 * village's own), and the timid among other people's villagers, and hired hands who aren't brave, back away from it if they
 * can see who's making it ({@link Sightlines#sees}, {@link Frights#scare}).
 */
final class CampRacket {
	// ---- tuning ----
	/** How many keep it up at once. */
	static final int CALLERS_LEAST = 3, CALLERS_MOST = 4;
	/** It goes on this long after the last foe left the village's ground or died (ticks). */
	static final long LINGER = 20L * 10;
	/** One of them starts a fresh wave this often (ticks; a wave is 4 s long, so they overlap), give or take; the first waves start this far apart. */
	static final int WAVE_EVERY = 64, WAVE_SWAY = 12, STAGGER = 18;
	/** How far it carries, and how near it scares (blocks); the scared are looked for this often (ticks), and an animal bolts for this long. */
	static final double REACH = 96.0, SCARE = 20.0;
	static final long SCARE_EVERY = 40L;
	static final int BOLT_TICKS = 20 * 6;
	/** A racket nobody has kept up for this long starts afresh next time (ticks). */
	static final long FORGET = 40L;

	static final Identifier ID = JaymosKingdoms.id("camp_alarm.goblin_racket");
	static final Holder<SoundEvent> RACKET = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, ID, SoundEvent.createVariableRangeEvent(ID));

	/** A village's or a band's racket: how many are at it, when each next starts a wave, when it last went on and last scared. */
	private static final class Din {
		int callers;
		final long[] next = new long[CALLERS_MOST];
		long last, scared;
	}

	private static final Map<Integer, Din> DINS = new HashMap<>();

	private CampRacket() {
	}

	static void register() {
		java.util.Objects.requireNonNull(RACKET);
	}

	static void clear() {
		DINS.clear();
	}

	/**
	 * {@code camp}'s goblins ({@code people}) keep the racket up this step. Those making it are the ones farthest from the
	 * {@code foes} (the rest have their hands full).
	 */
	static void keep(ServerLevel level, int camp, List<Mob> people, List<? extends LivingEntity> foes, long now) {
		if (people.isEmpty()) {
			return;
		}
		Din din = DINS.computeIfAbsent(camp, k -> new Din());
		if (now - din.last > FORGET) {
			din.callers = CALLERS_LEAST + level.getRandom().nextInt(CALLERS_MOST - CALLERS_LEAST + 1);
			for (int i = 0; i < din.next.length; i++) {
				din.next[i] = now + (long)i * STAGGER;
			}
		}
		din.last = now;
		List<Mob> callers = new ArrayList<>(people);
		callers.removeIf(m -> !m.isAlive() || Downed.isDowned(m) || m.isSleeping());
		callers.sort(Comparator.comparingDouble((Mob m) -> -nearest(m, foes)).thenComparing(Mob::getUUID));
		boolean scare = now - din.scared >= SCARE_EVERY;
		for (int i = 0; i < din.callers && i < callers.size(); i++) {
			Mob m = callers.get(i);
			if (now >= din.next[i]) {
				din.next[i] = now + WAVE_EVERY + level.getRandom().nextInt(WAVE_SWAY);
				level.playSound(null, m.getX(), m.getY() + 1.0, m.getZ(), RACKET, SoundSource.HOSTILE, (float)(REACH / 16.0), 0.94F + level.getRandom().nextFloat() * 0.12F);
				m.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				Hearing.noise(level, m.position(), WarDrums.HEARD, null, Hearing.Kind.ACTION);
			}
			if (scare) {
				scare(level, camp, m);
			}
		}
		if (scare) {
			din.scared = now;
		}
	}

	private static double nearest(Mob m, List<? extends LivingEntity> foes) {
		double best = Double.MAX_VALUE;
		for (LivingEntity f : foes) {
			best = Math.min(best, f.distanceToSqr(m));
		}
		return best;
	}

	/** The nervous near {@code caller} get away from it: loose animals bolt, timid villagers and hired hands back off. */
	private static void scare(ServerLevel level, int camp, Mob caller) {
		Vec3 at = caller.position();
		for (Animal a : level.getEntitiesOfClass(Animal.class, caller.getBoundingBox().inflate(SCARE), a -> a.isAlive() && !a.isVehicle() && !a.isLeashed()
			&& !a.isPassenger() && !(a instanceof TamableAnimal t && t.isTame()) && !(a instanceof AbstractHorse h && h.isTamed())
			&& CampBeasts.hiredCamp(a) != camp)) {
			Dread.flee(a, caller, BOLT_TICKS);
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, caller.getBoundingBox().inflate(SCARE), v -> v.isAlive() && !v.isSleeping()
			&& !(v instanceof Worker w && w.factionId() == camp) && !Frights.scared(v.getUUID())
			&& (Temperaments.is(v, Temperaments.Temperament.TIMID) || Company.soldier(v) && !Temperaments.fearless(v)))) {
			if (!Sightlines.sees(level, v, caller, SCARE)) {
				// (Andy, 2026-12-25) only those who can see who's making the racket
				continue;
			}
			Frights.scare(level, v, at);
		}
	}
}
