package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.stealth.Footsteps;
import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.SoundRay;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Villagers who hear something go and look (Andy, 2026-12-03: "add a whistle, that would also have gameplay usage in
 * attracting npcs to your location. same with throwing rocks for attracting them to the place it came from, or at least
 * what they think is where it came from"). Monsters, outlaws and guards already hear through {@link Hearing}; this is the
 * ordinary townsfolk's half, by the same ears (walls take their share, {@link SoundRay}):
 * <ul>
 * <li><b>A thud</b> ({@link #landed}): a rock, or anything a player throws, landing. Everyone near enough turns to look;
 * the nearest few who are free ({@link CoinToss#free}) and not timid or gloomy walk over to where they <i>think</i> it
 * came from ({@link Hearing#guess}: off by more the farther they were and the more wall it came through), look about a
 * moment and go back to what they were doing. So a stone thrown past a shopkeeper draws them away from their counter.</li>
 * <li><b>A whistle</b> ({@link #whistled}, the ] wheel's Whistle): heads turn, and the nearest few free villagers
 * ({@link #CALLED_MOST}) come over to the whistler, unless they are proud, spiteful or gloomy (they only look). Your own
 * tamed animals that aren't sitting come too. Monsters, outlaws and guards hear it as a call ({@link Hearing.Kind#CALL})
 * and come for where it came from.</li>
 * <li><b>A clap</b> ({@link #clapped}): heads near turn to the clapper for a moment; nobody walks over.</li>
 * </ul>
 * Those who arrive may say something (one in {@link #SAY_ODDS}).
 */
public final class Curiosity {
	// ---- tuning ----
	/** How many villagers walk over to look at one thud, and to one whistle. */
	static final int THUD_MOST = 3, CALLED_MOST = 4;
	/** Walking speed (a walk target's: villagers stroll at 0.5). */
	static final float WALK = 0.55F;
	/** How near (blocks) counts as there; for a whistle, how near the whistler they stop. */
	static final int THERE = 1, BY_YOU = 2;
	/** How long (ticks) heads stay turned, how long they look about once there, and how long they try to get there at most. */
	static final int LOOK_TICKS = 60, LINGER = 60, GIVE_UP = 400;
	/** How often (ticks) the walkers are seen to (the brain drops a walk target now and then, as with {@link CoinToss}). */
	static final int EVERY = 10;
	/** Odds (1 in this) that one who arrives says something, and how many lines each kind has. */
	static final int SAY_ODDS = 3, THUD_LINES = 8, CALLED_LINES = 8;
	static final int SAY_COLOUR = 0xE8DCC0;
	static final double SAY_RANGE = 14.0;
	/** The most villagers traced through the walls for one noise. */
	static final int MOST_TRACED = 16;

	/** A villager gone to look: where (or whom), until when they try, and when they got there (0: not yet). */
	private static final class Visit {
		final Vec3 spot;
		final @Nullable UUID caller;
		final long until;
		final boolean thud;
		long arrived;

		Visit(Vec3 spot, @Nullable UUID caller, long until, boolean thud) {
			this.spot = spot;
			this.caller = caller;
			this.until = until;
			this.thud = thud;
		}
	}

	private static final Map<Villager, Visit> VISITS = new WeakHashMap<>();

	private Curiosity() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Curiosity::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> VISITS.clear());
	}

	// ---- what's heard --------------------------------------------------------------------------------------------------

	/** (From {@link Awareness#heard}) Something {@code who} threw landed at {@code at}, heard {@code reach} blocks off. */
	public static void landed(ServerLevel level, Vec3 at, double reach, @Nullable UUID who) {
		if (who == null || reach < Hearing.FAINTEST) {
			return;
		}
		List<Heard> heard = hear(level, at, reach);
		int sent = 0;
		for (Heard h : heard) {
			Villager v = h.villager;
			Vec3 guess = Hearing.guess(level, at, h.distance, h.through);
			lookAt(v, guess);
			if (sent < THUD_MOST && comes(v, true)) {
				go(v, new Visit(guess, null, level.getGameTime() + GIVE_UP, true));
				sent++;
			}
		}
	}

	/** {@code player} whistled: the villagers who hear it look, and the nearest few come over; their own pets come too. */
	public static void whistled(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 at = player.getEyePosition();
		int sent = 0;
		for (Heard h : hear(level, at, Hearing.WHISTLE)) {
			Villager v = h.villager;
			v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), LOOK_TICKS);
			if (sent < CALLED_MOST && comes(v, false)) {
				go(v, new Visit(player.position(), player.getUUID(), level.getGameTime() + GIVE_UP, false));
				sent++;
			}
		}
		for (TamableAnimal pet : level.getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(Hearing.WHISTLE),
			p -> p.isAlive() && p.isTame() && p.isOwnedBy(player) && !p.isOrderedToSit() && !p.isLeashed() && !p.isPassenger()
				&& p.distanceToSqr(player) < Hearing.WHISTLE * Hearing.WHISTLE)) {
			pet.getNavigation().moveTo(player, 1.2);
		}
	}

	/** {@code player} clapped: the villagers near who hear it look their way a moment. */
	public static void clapped(ServerPlayer player) {
		for (Heard h : hear(player.level(), player.getEyePosition(), Hearing.CLAP)) {
			h.villager.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), LOOK_TICKS);
		}
	}

	private record Heard(Villager villager, double distance, double through) {
	}

	/** The villagers (not guards: {@link Footsteps} has their ears) who hear a noise at {@code at} carrying {@code reach}, nearest first. */
	private static List<Heard> hear(ServerLevel level, Vec3 at, double reach) {
		double r = reach * Hearing.weather(level, at);
		List<Villager> near = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(r),
			v -> v.isAlive() && !v.isNoAi() && !v.isSleeping() && !Footsteps.guard(v) && !Downed.isGuard(v) && v.distanceToSqr(at) < r * r));
		near.sort(Comparator.comparingDouble(v -> v.distanceToSqr(at)));
		List<Heard> heard = new ArrayList<>();
		for (Villager v : near) {
			if (heard.size() >= MOST_TRACED) {
				break;
			}
			Vec3 ears = v.getEyePosition();
			double d = ears.distanceTo(at);
			double through = d > Hearing.NO_RAY ? SoundRay.through(level, at, ears) : 1.0;
			if (r * through - d >= Hearing.FAINTEST) {
				heard.add(new Heard(v, d, through));
			}
		}
		return heard;
	}

	/**
	 * {@code v} goes to look: free to, not already off somewhere, not running for a coin, and of a temper that stirs for it
	 * (the timid and the gloomy stay put at a thud; the proud, the spiteful and the gloomy won't come to a whistle).
	 */
	private static boolean comes(Villager v, boolean thud) {
		if (VISITS.containsKey(v) || CoinToss.chasing(v) || !CoinToss.free(v)) {
			return false;
		}
		Temperament t = Temperaments.of(v);
		if (t == null) {
			return true;
		}
		return thud ? t != Temperament.TIMID && t != Temperament.GLOOMY
			: t != Temperament.PROUD && t != Temperament.SPITEFUL && t != Temperament.GLOOMY;
	}

	private static void lookAt(Villager v, Vec3 at) {
		v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(BlockPos.containing(at)), LOOK_TICKS);
	}

	private static void go(Villager v, Visit visit) {
		VISITS.put(v, visit);
		walk(v, visit);
	}

	private static void walk(Villager v, Visit visit) {
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(visit.spot), WALK, visit.thud ? THERE : BY_YOU));
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (VISITS.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Iterator<Map.Entry<Villager, Visit>> it = VISITS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Visit> e = it.next();
			Villager v = e.getKey();
			Visit visit = e.getValue();
			if (!(v.level() instanceof ServerLevel level) || v.isRemoved() || !CoinToss.free(v) || CoinToss.chasing(v)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (visit.arrived > 0) {
				if (now - visit.arrived >= LINGER) {
					// seen enough: back to what they were doing
					v.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
					it.remove();
				}
				continue;
			}
			Entity caller = visit.caller == null ? null : level.getEntity(visit.caller);
			if (visit.caller != null && (!(caller instanceof ServerPlayer p) || !p.isAlive() || p.level() != level)) {
				// the whistler is gone
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				it.remove();
				continue;
			}
			Vec3 to = caller != null ? caller.position() : visit.spot;
			double there = (visit.thud ? THERE : BY_YOU) + 1.0;
			if (v.position().distanceToSqr(to) <= there * there) {
				visit.arrived = now;
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				v.getNavigation().stop();
				if (caller != null) {
					v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(caller, true), LINGER);
				} else {
					lookAt(v, to);
				}
				if (level.getRandom().nextInt(SAY_ODDS) == 0) {
					String key = visit.thud ? "curiosity.jaymoskingdoms.thud." + level.getRandom().nextInt(THUD_LINES)
						: "curiosity.jaymoskingdoms.called." + level.getRandom().nextInt(CALLED_LINES);
					Speech.say(level, v, Component.translatable(key), SAY_COLOUR, SAY_RANGE);
				}
				continue;
			}
			if (now >= visit.until) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				it.remove();
				continue;
			}
			// (a whistler who moves is followed: they head for where the whistler is now)
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(to), WALK, visit.thud ? THERE : BY_YOU));
		}
	}
}
