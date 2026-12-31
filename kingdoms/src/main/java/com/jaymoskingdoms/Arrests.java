package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.BladeClash;
import com.jaymoskingdoms.fight.combat.Nets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.126) Andy (2026-10-21): "can you make guards attempt to arrest before killing criminals? either give them a visible
 * audience with the king or make a jail cell building that populates passively with criminals, and executions."
 *
 * <p>A crook seen at a crime ({@link Crooks}) where a realm keeps guards isn't cut down: the nearest free guard runs them
 * down and calls on them to halt. They come quietly ({@link #SUBMIT}, less the more notorious they are) or resist, and are
 * beaten down and hauled back up. The guard then marches them to the ruler (on his throne or on his rounds; with no
 * ruler about, to the seat) for an audience everyone near can watch: the guard names the crime, the ruler pronounces
 * sentence aloud, and it's carried out on the spot. The sentence ({@link Sentence}) follows the crook's notoriety and the
 * ruler's temper ({@link Tempers}: a tyrant hangs, a noble forgives): a pardon, a flogging, exile (they walk out of the
 * realm and are gone), or execution (beheaded where they stand; with Jaymo's Kitchen the body lies headless).
 *
 * <p>A village without folk guards still sets its golems on a crook, as before.
 *
 * <p>(0.7.132) Andy: "you can also drop a downed one in front of a guard for judgement (you'll later hear or see them
 * jailed or executed, or freed!)". A downed looter ({@link Looters}) set down before a guard is handed over
 * ({@link #handOver}): got up and marched to the same audience. A looter is never exiled: that sentence is the cells
 * ({@link Sentence#JAIL}), where the guard walks him off to the seat and he's taken below. Whoever brought him in sees it
 * if they're by, or hears of it later from the townsfolk ({@link Looters#news}).
 *
 * <p>Andy (2026-12-19), after a guard beat a monk in a street full of dead ("why is this guard attacking?"), with his picks:
 * <ul>
 * <li><b>b1</b>: every arrest is written to the server log (the guard, who, the charge, where; and how it ends), so a clip
 * can always be explained ({@link #log}).</li>
 * <li><b>b2</b>: the people come first. No arrest is started while there's danger in sight of the guard or the crook (a
 * monster loose, a fire the town is answering: {@link Emergencies#threatSeen}); one under way is let go for now
 * ({@link Stage#CHASE}, {@link Stage#WRESTLE}, {@link Stage#BEAT}, {@link Stage#LEAD}), and either is taken up again once it's
 * quiet ({@link #DEFERRED}, for {@link #DEFER_TICKS}).</li>
 * <li><b>b3</b>: someone who won't come quietly but has nothing in their hands is wrestled down and bound
 * ({@link Stage#WRESTLE}): held still, no blows, then roped to the guard (a lead to his hand) and walked off. Only if they
 * hit back or take up a weapon are they beaten down as before ({@link Stage#BEAT}).</li>
 * <li><b>b4</b>: the townsfolk give an arrest room ({@link #onlookers}): those close step back a few blocks and watch, the
 * timid go indoors, and the crook's own family plead with the guard.</li>
 * </ul>
 */
public final class Arrests {
	/** How far a guard is called from; how close he must come to call a halt; how close to the ruler the audience is held. */
	static final double CALL_RANGE = 32.0, HALT_RANGE = 2.5, AUDIENCE_RANGE = 4.5;
	/** The chance a crook comes quietly: this, less this per notoriety, never under this. */
	static final float SUBMIT = 0.55F, SUBMIT_PER_NOTORIETY = 0.06F, SUBMIT_MIN = 0.15F;
	/** How long the chase, the beating, and the march may take before the guard gives up (ticks). */
	static final int CHASE_TICKS = 20 * 90, BEAT_TICKS = 20 * 60, LEAD_TICKS = 20 * 300;
	/** The guard's pace, and the prisoner's (a villager's brain). */
	static final double GUARD_SPEED = 1.1;
	static final float PRISONER_SPEED = 0.75F;
	/** (0.7.138) An MCA guard beats a crook down by hand (their brain is set aside for the arrest): this hard, this often (ticks), this close. */
	static final float VILLAGER_BLOW = 3.0F;
	static final int BLOW_TICKS = 20;
	static final double BLOW_REACH = 2.5;
	/** At the audience: the guard speaks, then the ruler after this long, then the sentence is carried out after this (ticks). */
	static final int VERDICT_TICKS = 20 * 4, CARRY_OUT_TICKS = 20 * 3;
	/** How far words at an audience carry, and how near a player counts as having seen a sentence carried out. */
	static final double AUDIENCE_SPEECH = 24.0, ANNOUNCE_RANGE = 48.0;
	/**
	 * Sentencing: each notoriety counts this much, plus up to this at random; the ruler's lean by temper (TYRANT, NOBLE,
	 * WARLORD, PARANOID, REVELER, PURIST, NOBLE_TYRANT, none). A noble tyrant's law leaves nothing to chance ({@link #pronounce}).
	 */
	static final int PER_NOTORIETY = 10, CHANCE_SPREAD = 30;
	static final int[] TEMPER_LEAN = {30, -20, 15, 20, -10, 25, 20, 0};
	/** Sentence thresholds: a flogging from this, exile from this, execution from this. */
	static final int FLOG_FROM = 20, EXILE_FROM = 45, EXECUTE_FROM = 70;
	/** A flogging: blows, their sting, ticks between them; never below this health. */
	static final int FLOG_BLOWS = 3, FLOG_GAP = 15;
	static final float FLOG_DAMAGE = 2.0F, FLOG_SPARES = 4.0F;
	/** Exile: how far they walk, and how long before they're gone for good (ticks). */
	static final double EXILE_DISTANCE = 80.0;
	static final int EXILE_TICKS = 20 * 40;
	/** Lines each (lang {@code arrest.jaymoskingdoms.<key>.<n>}). */
	static final int LINES = 3;
	/** (Andy's pick b2) An arrest put off for danger is taken up again for this long at most (ticks), looked at this often. */
	static final int DEFER_TICKS = 20 * 60 * 5, DEFER_LOOK = 20;
	/** An arrest under way looks for danger about this often (ticks). */
	static final int DANGER_LOOK = 10;
	/** (Andy's pick b3) Wrestling: this many holds in reach, one each this often (ticks), before they're bound; this long at most. */
	static final int WRESTLE_HOLDS = 3, WRESTLE_GAP = 20, WRESTLE_TICKS = 20 * 30;
	/** A blow from the crook on the guard this recent (ticks) means they're fighting back. */
	static final int HIT_BACK_TICKS = 60;
	/** (Andy's pick b4) Onlookers: within this they step back to about this; family plead from this near; looked at this often. */
	static final double ONLOOK_CLOSE = 5.0, ONLOOK_BACK = 7.5, ONLOOK_RANGE = 16.0;
	static final int ONLOOK_EVERY = 20, ONLOOK_HIDE_TICKS = 20 * 60;
	/** Jaymo's Kitchen's tag for a body with no head (and Jaymo's Powers won't down a headless one). */
	static final String HEADLESS_TAG = "jaymoskitchen.missing.head";

	enum Sentence {
		PARDON, FLOG, EXILE, EXECUTE,
		/** (0.7.132) Locked in the cells (a looter's in place of exile). */
		JAIL;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Told of every sentence carried out on a crook (for the bounty board: brought in). */
	public interface Sentenced {
		void sentenced(LivingEntity crook, int faction, String sentence);
	}

	public static final List<Sentenced> SENTENCED = new ArrayList<>();

	private enum Stage {
		CHASE,
		/** (Andy's pick b3) Held still and bound, no blows: one who resisted with nothing in their hands. */
		WRESTLE,
		BEAT, LEAD, AUDIENCE, PUNISH, EXILE
	}

	/** (Andy's pick b2) An arrest put off while danger is about: who, for which realm and crime, until when it's looked for. */
	private record Deferred(Villager crook, int faction, String crime, long until) {
	}

	/** (0.7.132) A jailed looter is walked off to the cells this long at most (ticks). */
	static final int JAIL_TICKS = 20 * 30;

	private static final class Arrest {
		/** A villager crook ({@link Crooks}), or (0.7.132) a looter handed over. */
		final PathfinderMob crook;
		/** A folk guard, or (0.7.138) one of the realm's MCA guards. */
		final PathfinderMob guard;
		final int faction;
		final String crime;
		/** (0.7.132) How notorious: a crook's own, a looter's by the bodies he robbed. */
		int notoriety;
		/** (0.7.132) The player who brought him in (handed over), or null. */
		@Nullable UUID bringer;
		Stage stage = Stage.CHASE;
		long until, next;
		@Nullable Sentence sentence;
		/** A sentence decided before the audience (null: the ruler weighs it up). */
		@Nullable Sentence fixed;
		/** The court's circle of truth is up. */
		boolean truthSpoken;
		/** (Andy's pick h1) Heard after being held in the cells ({@link Hearings}); in the court room under the seat, not a village's green. */
		boolean fromHold, court;
		int blows;
		/** (Andy's pick b3) Holds got in so far while wrestling; roped to the guard. */
		int holds;
		boolean roped;
		/** (Andy's pick b4) Family who've pleaded already. */
		final java.util.Set<UUID> pleaded = new java.util.HashSet<>();
		Vec3 away = Vec3.ZERO;

		Arrest(PathfinderMob crook, PathfinderMob guard, int faction, String crime, long until) {
			this.crook = crook;
			this.guard = guard;
			this.faction = faction;
			this.crime = crime;
			this.until = until;
			this.notoriety = Crooks.notoriety(crook);
		}

		boolean looter() {
			return Looters.is(crook);
		}
	}

	/** Crook → their arrest. */
	private static final Map<UUID, Arrest> ARRESTS = new HashMap<>();
	/** (Andy's pick b2) Crook → an arrest put off for danger. */
	private static final Map<UUID, Deferred> DEFERRED = new HashMap<>();

	private Arrests() {
	}

	/** Whether a crook's court (heard in the court room under the seat) is under way in {@code realm} just now. */
	static boolean inCourt(int realm) {
		for (Arrest a : ARRESTS.values()) {
			if (a.court && a.faction == realm) {
				return true;
			}
		}
		return false;
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Arrests::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ARRESTS.clear();
			DEFERRED.clear();
		});
	}

	/** {@code e} is being chased down, held or judged by the guards. */
	public static boolean held(Entity e) {
		return ARRESTS.containsKey(e.getUUID());
	}

	/** {@code e} is before the ruler at an audience, or their sentence is being carried out there: not bloodshed to the town. */
	static boolean sentenced(Entity e) {
		Arrest a = ARRESTS.get(e.getUUID());
		return a != null && (a.stage == Stage.AUDIENCE || a.stage == Stage.PUNISH);
	}

	/**
	 * (Andy, 2026-11-15: navies spare the beaten and take prisoners) {@code crook}, brought ashore from a sunk ship, is taken
	 * by the nearest free guard of {@code f} before its ruler and to the cells. False if there's no guard to take them.
	 */
	static boolean jail(ServerLevel level, Villager crook, Faction f, String crime) {
		if (ARRESTS.containsKey(crook.getUUID()) || !arrest(level, crook, f, crime)) {
			return false;
		}
		ARRESTS.get(crook.getUUID()).fixed = Sentence.JAIL;
		return true;
	}

	/**
	 * (From {@link Crooks}) {@code crook} was seen at {@code crime} in {@code f}: the nearest free guard goes to arrest
	 * them. False if there's no guard to send (the golems deal with it, as before).
	 */
	static boolean arrest(ServerLevel level, Villager crook, Faction f, String crime) {
		if (ARRESTS.containsKey(crook.getUUID())) {
			return true;
		}
		if (Emergencies.threatSeen(crook) != null) {
			// (Andy's pick b2) the people come first: taken up once it's quiet
			defer(level, crook, f.id(), crime);
			return true;
		}
		PathfinderMob guard = null;
		double best = Double.MAX_VALUE;
		// (0.7.138) folk guards, and the realm's MCA guards not on their ruler's escort
		for (Worker w : Workers.near(level, crook.getBoundingBox().inflate(CALL_RANGE),
			g -> g.isAlive() && g.factionId() == f.id() && (g instanceof Folk folk ? folk.combatant() && !folk.leader() : g.role() == Folk.GUARD && Royals.escortOf(g) == null)
				&& Rulers.target(g.mob()) == null && !escorting(g.mob()))) {
			double d = w.mob().distanceToSqr(crook);
			if (d < best) {
				best = d;
				guard = w.mob();
			}
		}
		if (guard == null) {
			return false;
		}
		if (Emergencies.threatSeen(guard) != null) {
			defer(level, crook, f.id(), crime);
			return true;
		}
		long now = level.getGameTime();
		Arrest a = new Arrest(crook, guard, f.id(), crime, now + CHASE_TICKS);
		ARRESTS.put(crook.getUUID(), a);
		DEFERRED.remove(crook.getUUID());
		say(level, guard, "halt");
		log(a, "arrests");
		return true;
	}

	/** (Andy's pick b2) {@code crook}'s arrest is put off until there's no danger about (or {@link #DEFER_TICKS} pass). */
	private static void defer(ServerLevel level, Villager crook, int faction, String crime) {
		if (!DEFERRED.containsKey(crook.getUUID())) {
			JaymosKingdoms.LOGGER.info("[arrest] {} put off for danger: {} for {} at {}", Factions.get(level.getServer(), faction) instanceof Faction f ? f.name() : faction,
				crook.getName().getString(), crime, crook.blockPosition().toShortString());
		}
		DEFERRED.put(crook.getUUID(), new Deferred(crook, faction, crime, level.getGameTime() + DEFER_TICKS));
	}

	/** (Andy's pick b2) Arrests put off are taken up once it's quiet about the crook, or dropped once their time is up. */
	private static void deferred(ServerLevel level, long now) {
		if (DEFERRED.isEmpty() || now % DEFER_LOOK != 0) {
			return;
		}
		for (Deferred d : List.copyOf(DEFERRED.values())) {
			Villager crook = d.crook();
			if (!crook.isAlive() || crook.isRemoved() || now > d.until() || ARRESTS.containsKey(crook.getUUID())) {
				DEFERRED.remove(crook.getUUID());
				continue;
			}
			if (!(crook.level() instanceof ServerLevel at) || Downed.isDowned(crook) || Emergencies.threatSeen(crook) != null) {
				continue;
			}
			Faction f = Factions.get(level.getServer(), d.faction());
			DEFERRED.remove(crook.getUUID());
			if (f != null) {
				arrest(at, crook, f, d.crime());
			}
		}
	}

	/** (Andy's pick b1) The arrest to the server log: the realm, the guard, who, the charge, where, and {@code what} happened. */
	private static void log(Arrest a, String what) {
		if (!(a.crook.level() instanceof ServerLevel level)) {
			return;
		}
		Faction f = Factions.get(level.getServer(), a.faction);
		JaymosKingdoms.LOGGER.info("[arrest] {}: {} {} {} for {} at {}", f == null ? a.faction : f.name(), a.guard.getName().getString(), what,
			a.crook.getName().getString(), a.crime, a.crook.blockPosition().toShortString());
	}

	/**
	 * (0.7.132) A downed looter is set down before {@code guard}: the guard has him got up and marches him to the ruler for
	 * judgement. {@code bringer} brought him in.
	 */
	static void handOver(ServerLevel level, PathfinderMob looter, PathfinderMob guard, Faction f, String crime, int notoriety, ServerPlayer bringer) {
		if (ARRESTS.containsKey(looter.getUUID())) {
			return;
		}
		Arrest a = new Arrest(looter, guard, f.id(), crime, level.getGameTime() + LEAD_TICKS);
		a.notoriety = notoriety;
		a.bringer = bringer.getUUID();
		ARRESTS.put(looter.getUUID(), a);
		log(a, "is handed");
		guard.getLookControl().setLookAt(looter, 30.0F, 30.0F);
		haul(level, a, level.getGameTime());
	}

	/**
	 * (Andy's guard-search pick g4) {@code guard} found stolen goods on {@code crook} (a townsperson, or one of the realm's own
	 * guards) in a search: he has them by the arm already, so there's no chase; they're marched before the ruler and sentenced
	 * like any other crook, weighed {@code weight} notoriety heavier for what they carried. False if they're held already.
	 */
	static boolean caughtWith(ServerLevel level, PathfinderMob crook, PathfinderMob guard, Faction f, String crime, int weight) {
		if (ARRESTS.containsKey(crook.getUUID())) {
			return false;
		}
		long now = level.getGameTime();
		Arrest a = new Arrest(crook, guard, f.id(), crime, now + LEAD_TICKS);
		a.notoriety += Math.max(0, weight);
		ARRESTS.put(crook.getUUID(), a);
		log(a, "finds stolen goods on");
		guard.setTarget(null);
		guard.getLookControl().setLookAt(crook, 30.0F, 30.0F);
		if (Downed.isDowned(crook)) {
			crook.addTag(Downed.REVIVE_TAG);
		}
		if (crook instanceof Villager v) {
			Crooks.stopRunning(v);
		}
		lead(a, now);
		return true;
	}

	/**
	 * (From {@link Hearings}) {@code crook}, held in {@code f}'s cells for {@code crime}, is brought before the bench by
	 * {@code guard} (the jailer, in the court room under the seat when {@code court}; a guard at a village's seat) and heard
	 * as any audience is. {@code fixed}: a sentence decided already.
	 */
	static void hear(ServerLevel level, PathfinderMob crook, PathfinderMob guard, Faction f, String crime, int notoriety, @Nullable UUID bringer,
		@Nullable String fixed, boolean court) {
		if (ARRESTS.containsKey(crook.getUUID())) {
			return;
		}
		long now = level.getGameTime();
		Arrest a = new Arrest(crook, guard, f.id(), crime, now + LEAD_TICKS);
		a.notoriety = notoriety;
		a.bringer = bringer;
		for (Sentence s : Sentence.values()) {
			if (s.key().equals(fixed)) {
				a.fixed = s;
			}
		}
		a.fromHold = true;
		a.court = court;
		a.stage = Stage.AUDIENCE;
		a.next = now + VERDICT_TICKS;
		ARRESTS.put(crook.getUUID(), a);
		log(a, "brings to be heard");
		guard.setTarget(null);
		Speech.say(level, guard, Component.translatable("arrest.jaymoskingdoms.present." + level.getRandom().nextInt(LINES),
			Component.translatable("crime.jaymoskingdoms." + crime)), Speech.YELLOW, AUDIENCE_SPEECH);
	}

	/** {@code e} is in a guard's hands: run down and halted, being beaten down, marched or judged (not just chased). */
	static boolean caught(Entity e) {
		Arrest a = ARRESTS.get(e.getUUID());
		return a != null && a.stage != Stage.CHASE;
	}

	/** (0.7.132) {@code guard} is taking someone to judgement just now. */
	public static boolean busy(Entity guard) {
		return escorting(guard);
	}

	private static boolean escorting(Entity guard) {
		for (Arrest a : ARRESTS.values()) {
			if (a.guard == guard) {
				return true;
			}
		}
		return false;
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (ARRESTS.isEmpty() && DEFERRED.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Arrest> it = ARRESTS.values().iterator(); it.hasNext();) {
			Arrest a = it.next();
			if (!step(level, a, now)) {
				it.remove();
				unrope(a);
			} else if (now % ONLOOK_EVERY == 0) {
				onlookers(level, a, now);
			}
		}
		deferred(level, now);
	}

	/** (Andy's pick b3) The rope comes off (no lead left lying about). */
	private static void unrope(Arrest a) {
		if (a.roped) {
			a.roped = false;
			if (a.crook.isLeashed()) {
				a.crook.removeLeash();
			}
		}
	}

	/**
	 * (Andy's pick b4) Those about an arrest under way (the chase, the wrestle, the beating, the march) give it room: within
	 * {@link #ONLOOK_CLOSE} they step back to about {@link #ONLOOK_BACK} and watch; the timid go indoors; the crook's own
	 * family plead with the guard, once each.
	 */
	private static void onlookers(ServerLevel level, Arrest a, long now) {
		if (a.stage != Stage.CHASE && a.stage != Stage.WRESTLE && a.stage != Stage.BEAT && a.stage != Stage.LEAD || a.crook.level() != level) {
			return;
		}
		PathfinderMob crook = a.crook;
		for (Villager v : level.getEntitiesOfClass(Villager.class, crook.getBoundingBox().inflate(ONLOOK_RANGE, 4.0, ONLOOK_RANGE),
			v -> v != crook && v != a.guard && v.isAlive() && !v.isSleeping() && !v.isPassenger() && !Downed.isDowned(v) && !Captives.bound(v)
				&& !held(v) && !Downed.isGuard(v) && !McaCompat.isGuard(v) && !Frights.scared(v.getUUID()) && !McaCompat.panicking(v))) {
			double d = v.distanceTo(crook);
			boolean kin = crook instanceof Villager c && McaCompat.kin(v, c) != McaCompat.STRANGERS;
			if (kin && a.pleaded.add(v.getUUID())) {
				v.getLookControl().setLookAt(a.guard, 30.0F, 30.0F);
				Speech.say(level, v, Component.translatable("arrest.jaymoskingdoms.plead." + level.getRandom().nextInt(LINES)), Speech.WHITE, AUDIENCE_SPEECH);
			}
			if (!kin && Temperaments.of(v) == Temperaments.Temperament.TIMID) {
				var home = v.getBrain().getMemory(MemoryModuleType.HOME);
				if (home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerToCenterThan(v.position(), 48.0)) {
					Frights.cover(level, v, home.get().pos(), now + ONLOOK_HIDE_TICKS, false);
					continue;
				}
			}
			if (d < ONLOOK_CLOSE) {
				Vec3 off = new Vec3(v.getX() - crook.getX(), 0.0, v.getZ() - crook.getZ());
				Vec3 dir = off.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
				Vec3 back = crook.position().add(dir.scale(ONLOOK_BACK));
				BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(back), 0.6F, 1);
			} else {
				v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(crook, true));
			}
		}
	}

	/** (Andy's pick b2) Danger in sight of the guard or the crook: the arrest is let go for now, to be taken up once it's quiet. */
	private static boolean dangerAbout(Arrest a) {
		return Emergencies.threatSeen(a.guard) != null || Emergencies.threatSeen(a.crook) != null;
	}

	/** {@code crook} has a weapon in hand, or has just struck {@code guard}: no more wrestling. */
	private static boolean fightsBack(PathfinderMob crook, PathfinderMob guard) {
		boolean armed = BladeClash.armed(crook) || crook.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
		return armed || guard.getLastHurtByMob() == crook && guard.tickCount - guard.getLastHurtByMobTimestamp() < HIT_BACK_TICKS;
	}

	/** (0.7.138) {@code ruler} is hearing a case just now (a villager ruler stands still for it, {@link Rulers#step}). */
	static boolean judging(Entity ruler) {
		for (Arrest a : ARRESTS.values()) {
			if ((a.stage == Stage.AUDIENCE || a.stage == Stage.PUNISH) && Rulers.faction(ruler) == a.faction && Rulers.is(ruler)) {
				return true;
			}
		}
		// (on the bench under the seat for a player's hearing)
		return Hearings.judging(ruler);
	}

	/** One tick of an arrest; false when it's over. */
	private static boolean step(ServerLevel level, Arrest a, long now) {
		PathfinderMob crook = a.crook;
		PathfinderMob guard = a.guard;
		if (!crook.isAlive() || crook.isRemoved() || crook.level() != level) {
			return false;
		}
		if (a.stage == Stage.EXILE) {
			return exile(level, a, now);
		}
		if (!guard.isAlive() || guard.isRemoved() || guard.level() != level || Downed.isDowned(guard) || now > a.until
			|| (a.stage != Stage.BEAT && guard.getTarget() != null && guard.getTarget() != crook)) {
			// the guard's fallen, been called off, or given up: the crook takes their chance
			log(a, "loses hold of");
			if (guard.getTarget() == crook) {
				guard.setTarget(null);
			}
			if (!Downed.isDowned(crook)) {
				if (crook instanceof Villager v) {
					Crooks.flee(level, v, guard.position());
				} else {
					Looters.escaped(level, crook, guard.position());
				}
			}
			return false;
		}
		Faction f = Factions.get(level.getServer(), a.faction);
		if (f == null) {
			return false;
		}
		if ((a.stage == Stage.CHASE || a.stage == Stage.WRESTLE || a.stage == Stage.BEAT || a.stage == Stage.LEAD) && !a.fromHold
			&& crook instanceof Villager v && now % DANGER_LOOK == 0 && !Downed.isDowned(crook) && dangerAbout(a)) {
			// (Andy's pick b2) the people come first: the guard lets them go for now, and takes it up once it's quiet
			if (guard.getTarget() == crook) {
				guard.setTarget(null);
			}
			say(level, guard, "later");
			log(a, "lets go for danger:");
			Crooks.stopRunning(v);
			defer(level, v, a.faction, a.crime);
			return false;
		}
		switch (a.stage) {
			case CHASE -> {
				if (Downed.isDowned(crook)) {
					haul(level, a, now);
				} else if (guard.distanceTo(crook) <= HALT_RANGE) {
					RandomSource random = level.getRandom();
					float submit = Math.max(SUBMIT_MIN, SUBMIT - SUBMIT_PER_NOTORIETY * a.notoriety);
					if (random.nextFloat() < submit) {
						say(level, crook, "submit");
						if (crook instanceof Villager v) {
							Crooks.stopRunning(v);
						}
						lead(a, now);
					} else if (!fightsBack(crook, guard)) {
						// (Andy's pick b3) nothing in their hands: wrestled down and bound, no blows
						say(level, crook, "resist");
						say(level, guard, "wrestle");
						log(a, "wrestles");
						a.stage = Stage.WRESTLE;
						a.until = now + WRESTLE_TICKS;
						a.holds = 0;
					} else {
						say(level, crook, "resist");
						say(level, guard, "resisted");
						log(a, "beats down (they fought back)");
						guard.setTarget(crook);
						a.stage = Stage.BEAT;
						a.until = now + BEAT_TICKS;
					}
				} else if (now % 10 == 0) {
					// a crook running past arm's reach is netted if the guard has its net
					Nets.guardThrow(level, guard, crook);
					guard.getNavigation().moveTo(crook, GUARD_SPEED);
				}
			}
			case WRESTLE -> {
				if (Downed.isDowned(crook)) {
					haul(level, a, now);
				} else if (fightsBack(crook, guard)) {
					// they hit back, or took up a weapon: beaten down as before
					say(level, guard, "resisted");
					log(a, "beats down (they fought back)");
					guard.setTarget(crook);
					a.stage = Stage.BEAT;
					a.until = now + BEAT_TICKS;
				} else if (guard.distanceTo(crook) <= BLOW_REACH) {
					// held still: no walking off while the guard has hold of them
					crook.getNavigation().stop();
					if (crook instanceof Villager v) {
						v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					}
					crook.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WRESTLE_GAP + 10, 4, false, false));
					guard.getNavigation().stop();
					guard.getLookControl().setLookAt(crook, 30.0F, 30.0F);
					if (now % WRESTLE_GAP == 0) {
						guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						level.playSound(null, crook.getX(), crook.getY(), crook.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 0.8F);
						if (++a.holds >= WRESTLE_HOLDS) {
							bind(level, a, now);
						}
					}
				} else if (now % 10 == 0) {
					guard.getNavigation().moveTo(crook, GUARD_SPEED);
				}
			}
			case BEAT -> {
				if (Downed.isDowned(crook)) {
					haul(level, a, now);
				} else if (!(guard instanceof Folk) && now % BLOW_TICKS == 0) {
					// (0.7.138) an MCA guard: by hand
					if (guard.distanceTo(crook) <= BLOW_REACH) {
						guard.getLookControl().setLookAt(crook, 30.0F, 30.0F);
						guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						crook.hurtServer(level, level.damageSources().mobAttack(guard), VILLAGER_BLOW);
					} else {
						guard.getNavigation().moveTo(crook, GUARD_SPEED);
					}
				}
			}
			case LEAD -> {
				if (Downed.isDowned(crook)) {
					// (waiting for them to be got up)
					guard.getNavigation().stop();
					guard.getLookControl().setLookAt(crook, 30.0F, 30.0F);
					return true;
				}
				// (Andy's pick h1, 2026-12-17) held before the punishment: walked to the cells' trapdoor (a village's seat, for
				// its pit) and shut in for the next hearing (Hearings)
				Vec3 to = Vec3.atBottomCenterOf(Hearings.door(level, f));
				if (guard.position().distanceTo(to) <= AUDIENCE_RANGE && crook.distanceTo(guard) <= AUDIENCE_RANGE + 2.0) {
					guard.getNavigation().stop();
					say(level, guard, "held");
					Hearings.holdCrook(level, crook, f, a.crime, a.notoriety, a.bringer, a.fixed == null ? null : a.fixed.key());
					return false;
				}
				if (now % 10 == 0) {
					// the guard leads, a little slower when the prisoner lags
					double pace = crook.distanceTo(guard) > 6.0 ? GUARD_SPEED * 0.5 : GUARD_SPEED * 0.8;
					guard.getNavigation().moveTo(to.x, to.y, to.z, pace);
					follow(crook, guard);
				}
			}
			case AUDIENCE -> {
				hold(level, a, f);
				if (now >= a.next) {
					pronounce(level, a, f);
					a.stage = Stage.PUNISH;
					a.next = now + CARRY_OUT_TICKS;
				}
			}
			case PUNISH -> {
				hold(level, a, f);
				if (now >= a.next) {
					return punish(level, a, f, now);
				}
			}
			default -> {
			}
		}
		return true;
	}

	/** (Andy's pick b3) Wrestled still: their hands are roped and the rope's end is in the guard's hand, and they're walked off. */
	private static void bind(ServerLevel level, Arrest a, long now) {
		a.guard.setTarget(null);
		if (a.crook instanceof Villager v) {
			Crooks.stopRunning(v);
		}
		if (!a.crook.isLeashed()) {
			a.crook.setLeashedTo(a.guard, true);
			a.roped = true;
		}
		level.playSound(null, a.crook.getX(), a.crook.getY(), a.crook.getZ(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 1.0F, 0.8F);
		say(level, a.guard, "bound");
		log(a, "binds");
		lead(a, now);
	}

	/** The crook is down: the guard stops beating them, and has them got up (Jaymo's Powers revives them), to march them off. */
	private static void haul(ServerLevel level, Arrest a, long now) {
		a.guard.setTarget(null);
		a.crook.addTag(Downed.REVIVE_TAG);
		if (a.crook instanceof Villager v) {
			Crooks.stopRunning(v);
		}
		say(level, a.guard, "hauled");
		lead(a, now);
	}

	/** (0.7.132) The prisoner walks at the guard's back: a villager by its brain, a looter by his navigation. */
	private static void follow(PathfinderMob crook, PathfinderMob guard) {
		if (crook instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(guard, false), PRISONER_SPEED, 1);
		} else if (crook.distanceToSqr(guard) > 2.0 * 2.0) {
			crook.getNavigation().moveTo(guard, 1.0);
		}
	}

	private static void lead(Arrest a, long now) {
		a.stage = Stage.LEAD;
		a.until = now + LEAD_TICKS;
	}

	/** The ruler, if he's about (alive, loaded, not fighting); else null, and the audience is held at the seat. */
	private static @Nullable LivingEntity judge(ServerLevel level, Faction f) {
		// (0.7.138) a folk ruler, or a villager crowned
		PathfinderMob ruler = Rulers.of(level, f);
		return ruler != null && Rulers.target(ruler) == null ? ruler : null;
	}

	/** At the audience: everyone stands still and faces the ruler (or the guard, with none). */
	private static void hold(ServerLevel level, Arrest a, Faction f) {
		LivingEntity judge = judge(level, f);
		if (!a.truthSpoken) {
			a.truthSpoken = true;
			Truth.court(level, (judge != null ? judge : a.guard).position());
		}
		Entity facing = judge != null ? judge : a.guard;
		a.guard.getNavigation().stop();
		a.crook.getNavigation().stop();
		a.crook.getLookControl().setLookAt(facing, 30.0F, 30.0F);
		if (judge != null) {
			a.guard.getLookControl().setLookAt(judge, 30.0F, 30.0F);
			if (judge instanceof PathfinderMob ruler) {
				ruler.getNavigation().stop();
				ruler.getLookControl().setLookAt(a.crook, 30.0F, 30.0F);
			}
		}
	}

	/** The ruler (or, with none about, the guard in his name) weighs it up and says the sentence aloud; the crier cries it once it's done ({@link #done}). */
	private static void pronounce(ServerLevel level, Arrest a, Faction f) {
		RandomSource random = level.getRandom();
		// (Andy's noble tyrant, q3, q9) a village under him or allied to him keeps his law
		boolean noble = NobleTyrants.law(level.getServer(), f) != null;
		Tempers.Temper temper = noble ? Tempers.Temper.NOBLE_TYRANT : Tempers.of(f);
		int lean = TEMPER_LEAN[temper == null ? TEMPER_LEAN.length - 1 : temper.ordinal()];
		// in the circle of truth the record decides more than the dice; (q9) under a noble tyrant, only the record
		int spread = noble ? 0 : Liars.honest(a.crook) ? CHANCE_SPREAD / 3 : CHANCE_SPREAD;
		int score = a.notoriety * PER_NOTORIETY + lean + random.nextInt(spread + 1);
		a.sentence = a.fixed != null ? a.fixed : score >= EXECUTE_FROM ? Sentence.EXECUTE : score >= EXILE_FROM ? Sentence.EXILE : score >= FLOG_FROM ? Sentence.FLOG : Sentence.PARDON;
		if (noble && a.fixed == null && !proven(level, a)) {
			// (q9) nobody saw it and no witness speaks: he lets them go
			a.sentence = Sentence.PARDON;
			LivingEntity judge = judge(level, f);
			Speech.say(level, judge != null ? judge : a.guard, Component.translatable("arrest.jaymoskingdoms.verdict.unproven." + random.nextInt(LINES)),
				Speech.GOLD, AUDIENCE_SPEECH);
			return;
		}
		if (a.sentence == Sentence.EXILE && a.looter()) {
			// (0.7.132) no realm lets a looter go to rob the next field: the cells
			a.sentence = Sentence.JAIL;
		}
		LivingEntity judge = judge(level, f);
		LivingEntity speaker = judge != null ? judge : a.guard;
		Speech.say(level, speaker, Component.translatable("arrest.jaymoskingdoms.verdict." + a.sentence.key() + "." + random.nextInt(LINES)),
			a.sentence == Sentence.PARDON ? Speech.GOLD : Speech.RED, AUDIENCE_SPEECH);
	}

	/**
	 * (Andy's noble tyrant, q9) What a noble tyrant will judge: seen at it by his guard or his people (an arrest of their
	 * own), or brought in by a witness who stands by to speak to it, or one with a crime on record.
	 */
	private static boolean proven(ServerLevel level, Arrest a) {
		if (a.bringer == null || Crooks.isCriminal(a.crook)) {
			return true;
		}
		net.minecraft.world.entity.player.Player by = level.getPlayerByUUID(a.bringer);
		return by != null && by.distanceTo(a.crook) <= AUDIENCE_SPEECH;
	}

	/** The sentence is carried out; false when it's done (an exile goes on walking). */
	private static boolean punish(ServerLevel level, Arrest a, Faction f, long now) {
		PathfinderMob crook = a.crook;
		PathfinderMob guard = a.guard;
		RandomSource random = level.getRandom();
		switch (a.sentence) {
			case PARDON -> {
				say(level, crook, "thanks");
				if (a.court) {
					Hearings.upTheStair(level, crook, f);
				}
				done(a);
				return false;
			}
			case FLOG -> {
				// (Andy's pick w2) with a whip: the court's off its wall, else one from the realm's stores, put back after
				CourtWhips.take(level, guard, a.court ? Gaols.known(level.getServer(), f.id()) : null);
				CourtWhips.lash(level, guard, crook);
				if (crook.getHealth() > FLOG_SPARES) {
					crook.hurtServer(level, level.damageSources().mobAttack(guard), FLOG_DAMAGE);
				}
				CourtWhips.flinch(crook, guard);
				level.playSound(null, crook.getX(), crook.getY(), crook.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.0F);
				if (++a.blows < FLOG_BLOWS) {
					a.next = now + FLOG_GAP;
					return true;
				}
				CourtWhips.putBack(level, guard);
				say(level, crook, "flogged");
				if (a.court) {
					Hearings.upTheStair(level, crook, f);
				}
				done(a);
				return false;
			}
			case EXILE -> {
				say(level, crook, "exiled");
				if (a.court) {
					Hearings.upTheStair(level, crook, f);
				}
				Vec3 away = crook.position().subtract(Vec3.atBottomCenterOf(f.seat())).multiply(1.0, 0.0, 1.0);
				if (away.lengthSqr() < 1.0E-4) {
					away = new Vec3(random.nextDouble() - 0.5, 0.0, random.nextDouble() - 0.5);
				}
				a.away = crook.position().add(away.normalize().scale(EXILE_DISTANCE));
				a.stage = Stage.EXILE;
				a.until = now + EXILE_TICKS;
				// (not one of the town's any more)
				crook.setAttached(Crooks.CROOK, false);
				done(a);
				return true;
			}
			case JAIL -> {
				say(level, crook, "jailed");
				if (a.fromHold) {
					// (Andy's pick h1) back to a cell for the days, then let out up the stair (Hearings)
					Hearings.serveCrook(level, crook, f, a.crime);
					done(a);
					return false;
				}
				// walked off to the cells under the seat, the guard at his back
				a.away = Vec3.atBottomCenterOf(f.seat());
				a.stage = Stage.EXILE;
				a.until = now + JAIL_TICKS;
				done(a);
				return true;
			}
			case EXECUTE -> {
				// in the Crowned Sun's realms the blow is the headsman's, if he's near: he comes to it (Headsmen)
				PathfinderMob headsman = Headsmen.of(level, f, crook);
				if (headsman != null && Headsmen.coming(headsman, crook, a.blows)) {
					a.blows += Headsmen.CALL_STEP;
					a.next = now + Headsmen.CALL_STEP;
					return true;
				}
				if (headsman != null && headsman.distanceToSqr(crook) <= Headsmen.STRIKE_REACH * Headsmen.STRIKE_REACH) {
					guard = headsman;
					Headsmen.strike(level, headsman);
				}
				guard.getLookControl().setLookAt(crook, 30.0F, 30.0F);
				guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, crook.getX(), crook.getY(), crook.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 1.0F, 0.8F);
				done(a);
				// beheaded: nothing to get up from
				crook.addTag(HEADLESS_TAG);
				crook.kill(level);
				return false;
			}
		}
		return false;
	}

	/** The exile walks out of the realm, and is gone. */
	private static boolean exile(ServerLevel level, Arrest a, long now) {
		PathfinderMob crook = a.crook;
		if (now > a.until || crook.position().distanceToSqr(a.away) < 9.0) {
			if (a.sentence == Sentence.JAIL) {
				// taken below
				level.playSound(null, crook.getX(), crook.getY(), crook.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.8F);
			}
			crook.discard();
			return false;
		}
		if (now % 10 == 0) {
			if (crook instanceof Villager v) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(a.away), PRISONER_SPEED, 2);
			} else {
				crook.getNavigation().moveTo(a.away.x, a.away.y, a.away.z, 0.9);
			}
			if (a.sentence == Sentence.JAIL && a.guard.isAlive()) {
				a.guard.getNavigation().moveTo(crook, 1.0);
			}
		}
		return true;
	}

	private static void done(Arrest a) {
		log(a, "sees the sentence (" + a.sentence.key() + ") carried out on");
		if (a.court && a.crook.level() instanceof ServerLevel level) {
			Hearings.rulerFree(level, a.faction);
		}
		for (Sentenced s : SENTENCED) {
			s.sentenced(a.crook, a.faction, a.sentence.key());
		}
		// not to chat (Andy, 2026-11-26): the realm's crier cries it by the seat to whoever's in earshot (TownCrier)
		if (a.crook.level() instanceof ServerLevel level && Factions.get(level.getServer(), a.faction) instanceof Faction f) {
			TownCrier.verdict(level, f, a.crook, Component.translatable("crime.jaymoskingdoms." + a.crime), a.sentence.key());
		}
		if (a.bringer != null && a.crook.level() instanceof ServerLevel level) {
			Looters.judged(level, a.bringer, a.faction, a.crook, a.sentence.key());
		}
	}

	private static void say(ServerLevel level, Entity who, String key) {
		Speech.say(level, who, Component.translatable("arrest.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES)),
			key.equals("submit") || key.equals("thanks") ? Speech.WHITE : Speech.RED, AUDIENCE_SPEECH);
	}
}
