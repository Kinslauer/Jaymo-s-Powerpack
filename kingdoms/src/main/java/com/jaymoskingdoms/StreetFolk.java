package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.fight.stealth.Footsteps;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.world.woodland.LogCarry;
import com.jaymoskingdoms.world.woodland.LogHauls;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the street-life systems share (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior ... rival the
 * AAA interactions seen in games like GTA6", working with what's there): who counts as a townsperson free to take notice of
 * something ({@link StreetSense}, {@link WeatherLife}, {@link StreetScenes}, {@link InnerLives}, {@link FestivalGames}), the
 * voice a line of theirs is said in (a child's, or soft, plain or hard by their temper, as {@link SharedHistory} sorts
 * them), how often one of them does a thing again, and the hold that keeps the routines off one who is in the middle of
 * something ({@link Routines#idle} asks {@link #held}).
 * <p>
 * Costs nothing by itself: no tick of its own. The holds are weak-keyed and the cooldowns are pruned as they are read.
 */
public final class StreetFolk {
	/** Lines each voice has for one happening, unless its own count says otherwise. */
	static final int LINES = 2;
	/** How far words said in the street carry (blocks). */
	static final double SAY_RANGE = 14.0;
	/** A soft colour for words between townsfolk about nothing much. */
	static final int MILD = 0xE8DCC0;

	/** Who is in the middle of one of the street-life happenings, and until when (game time). */
	private static final Map<Villager, Long> HELD = new WeakHashMap<>();
	/** "what/who[/whom]" → the game time it may happen again. */
	private static final Map<String, Long> AGAIN = new HashMap<>();

	private StreetFolk() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			AGAIN.clear();
		});
	}

	// ---- who ----------------------------------------------------------------------------------------------------------

	/**
	 * A townsperson who can take notice of something in the street: a villager awake and on their feet, not a foe of
	 * {@code player}'s (when there is one), not downed, bound, fighting, fleeing, in a talk or carrying a log.
	 */
	static boolean aware(Villager v, @Nullable ServerPlayer player) {
		if (!v.isAlive() || v.isNoAi() || v.isSleeping() || v.isPassenger() || Downed.isDowned(v) || Captives.bound(v) || HeldFast.locked(v)
			|| Frights.afraid(v.getUUID()) || McaCompat.panicking(v) || Comrades.target(v) != null || Conversations.busy(v)
			// (hands full of a log, their own or a neighbour's: they've no eyes for the street)
			|| LogHauls.busy(v) || LogCarry.holds(v)) {
			return false;
		}
		return player == null || !Hails.foe(v, player) && !Conversations.busy(player);
	}

	/** {@link #aware}, and with nothing else to do just now: the routines, a meal, a talk, a job have no hold on them. */
	static boolean free(Villager v, @Nullable ServerPlayer player) {
		return aware(v, player) && !held(v) && CoinToss.free(v) && Routines.idle(v) && !TalkThreads.busy(v) && !GroundSeats.sitting(v)
			// (a realm's worker in the middle of a task isn't called off it)
			&& !(v instanceof Worker w && w.role() >= 0 && !Workers.IDLE.contains(w.task()));
	}

	/** The aware townsfolk within {@code range} of {@code at} that {@code also} lets through, in no order. */
	static List<Villager> near(ServerLevel level, Vec3 at, double range, @Nullable ServerPlayer player, Predicate<Villager> also) {
		return level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(range, 6.0, range),
			v -> v.distanceToSqr(at) <= range * range && aware(v, player) && also.test(v));
	}

	/** Whether {@code v} is one of a town's guards or archers (they answer for the peace, and say so). */
	static boolean guard(Villager v) {
		return Downed.isGuard(v) || Footsteps.guard(v);
	}

	/** The town whose land {@code at} is, or null out in the wild. */
	static @Nullable Faction town(ServerLevel level, BlockPos at) {
		return Factions.at(level.getServer(), level, at);
	}

	/** Whether {@code who} can see {@code at}: in front of them or near enough to hear, with a clear line to it. */
	static boolean sees(LivingEntity who, Entity at) {
		return who.hasLineOfSight(at);
	}

	// ---- holds --------------------------------------------------------------------------------------------------------

	/** {@code v} is in the middle of something of ours until {@code ticks} from now: the routines leave them be. */
	static void hold(Villager v, int ticks) {
		HELD.put(v, v.level().getGameTime() + ticks);
	}

	static void release(Villager v) {
		HELD.remove(v);
	}

	/** ({@link Routines#idle}) Whether one of the street-life happenings has {@code v} just now. */
	static boolean held(Villager v) {
		Long until = HELD.get(v);
		if (until == null) {
			return false;
		}
		if (v.level().getGameTime() >= until) {
			HELD.remove(v);
			return false;
		}
		return true;
	}

	// ---- how often ----------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code what} may happen now for {@code who} (and {@code whom}, when it's between two), and if so not again for
	 * {@code gap} ticks.
	 */
	static boolean due(String what, UUID who, @Nullable UUID whom, long now, long gap) {
		String key = whom == null ? what + "/" + who : what + "/" + who + "/" + whom;
		Long at = AGAIN.get(key);
		if (at != null && now < at) {
			return false;
		}
		if (AGAIN.size() > 4096) {
			AGAIN.values().removeIf(t -> t <= now);
		}
		AGAIN.put(key, now + gap);
		return true;
	}

	/** Whether {@code what} is still waiting out its gap for {@code who} (nothing is marked). */
	static boolean waiting(String what, UUID who, @Nullable UUID whom, long now) {
		Long at = AGAIN.get(whom == null ? what + "/" + who : what + "/" + who + "/" + whom);
		return at != null && now < at;
	}

	// ---- words --------------------------------------------------------------------------------------------------------

	/** The voice {@code who} speaks in: a child's, or soft, plain or hard by their temper. */
	static String voice(LivingEntity who) {
		return who.isBaby() ? "child" : SharedHistory.toneNoGreed(who).key();
	}

	/** One of {@code who}'s lines for {@code key} ({@code <key>.<voice>.<n>}), with {@code args}. */
	static Component line(String key, LivingEntity who, Object... args) {
		return line(key, who, LINES, args);
	}

	static Component line(String key, LivingEntity who, int lines, Object... args) {
		return Component.translatable(key + "." + voice(who) + "." + who.getRandom().nextInt(lines), args);
	}

	/** {@code who} says one of their lines for {@code key} to {@code player} (answerable from the hail wheel's Reply). */
	static void tell(ServerLevel level, Villager who, ServerPlayer player, String key, int colour, Object... args) {
		face(who, player, 60);
		Speech.sayTo(level, who, player, line(key, who, args), colour);
	}

	/** {@code who} says one of their lines for {@code key} aloud, to no one in particular. */
	static void aloud(ServerLevel level, Villager who, String key, int colour, Object... args) {
		Speech.say(level, who, line(key, who, args), colour, SAY_RANGE);
	}

	// ---- moving -------------------------------------------------------------------------------------------------------

	static void face(Villager v, Entity at, int ticks) {
		v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(at, true), ticks);
	}

	static void face(Villager v, BlockPos at, int ticks) {
		v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(at), ticks);
	}

	static void stop(Villager v) {
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
	}

	static void walk(Villager v, BlockPos to, float speed, int close) {
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, speed, close));
	}

	/** A step or two straight away from {@code from}, for one who shies off. */
	static void backOff(Villager v, Entity from, double blocks, float speed) {
		Vec3 away = v.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			away = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 to = v.position().add(away.normalize().scale(blocks));
		walk(v, BlockPos.containing(to), speed, 0);
	}
}
