package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Footsteps;
import com.jaymoskingdoms.fight.stealth.SearchPlans;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.stealth.StealthTiers;
import com.jaymoskingdoms.fight.stealth.Wariness;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth picks b2 and b6 (2026-12-17, from the Assassin's Creed AI video): a town finds one of its own dead.
 * <ul>
 * <li><b>The bell</b> (b2): a guard who finds the body ({@link BodyFound}) has the town's bell rung (swung, so the people near
 * it go in: {@link BellBlock#attemptToRing}; a town with no bell has it heard at its seat), and its guards go on alert for
 * {@link #FOR} (longer the higher the world tier about, {@link StealthTiers}): they see a quarter further ({@link #SIGHT},
 * {@link Senses#sight}); the nearest few ({@link #CALLED}) come to the body and search round it ({@link SearchPlans}); those
 * walking the beat go in pairs, and every guard with no post of its own tries for one of the gates and doors
 * ({@link GuardBeats}).</li>
 * <li><b>Not forgotten</b> (b6): a guard is posted where the body was found ({@link #posted}) till the next dawn, standing there
 * and looking about, and the alert holds for as long as the body lies there (till the bearers take it, {@link Bearers}).</li>
 * </ul>
 * Not saved: a restart ends an alert and its watch.
 */
public final class TownAlert {
	/** How long (ticks) an alert lasts, before the world tier. */
	static final long FOR = 20L * 60 * 5;
	/** Guards on alert see this much further. */
	static final double SIGHT = 1.25;
	/** The guards this near the body (blocks) are called to it, this many at most; the one posted keeps within this of it. */
	static final double CALL = 64.0, POSTED_NEAR = 1.5;
	static final int CALLED = 4;
	/** A guard's pace to the body and to its watch there; how often (ticks) the alerts are kept. */
	static final double PACE = 0.7;
	static final int EVERY = 20;
	/** Dawn, by the day's clock (ticks into the day). */
	static final long DAWN = 23500L;
	/** Lines (lang {@code wary.jaymoskingdoms.posted.<n>}) said on taking up the watch by the body. */
	static final int POSTED_LINES = 6;

	/** A town's alert: till when, the body and where it was found, who watches there and till when, and its bell. */
	private static final class Alert {
		final int realm;
		long until;
		@Nullable UUID body;
		@Nullable Vec3 at;
		@Nullable UUID posted;
		long postUntil;
		@Nullable BlockPos bell;
		boolean bellLooked;

		Alert(int realm) {
			this.realm = realm;
		}
	}

	private static final Map<Integer, Alert> ALERTS = new HashMap<>();

	private TownAlert() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TownAlert::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ALERTS.clear());
	}

	/** Town {@code f} has found one of its own dead ({@code body}, at {@code at}): the bell, the alert, a watch by the body. */
	public static void raise(ServerLevel level, Faction f, Vec3 at, @Nullable UUID body) {
		long now = level.getGameTime();
		Alert a = ALERTS.computeIfAbsent(f.id(), Alert::new);
		boolean fresh = a.until <= now;
		a.until = Math.max(a.until, now + Math.round(FOR * StealthTiers.sharpest(level, at)));
		if (body != null) {
			a.body = body;
			a.at = at;
			a.posted = null;
			long day = Math.floorMod(level.getOverworldClockTime(), 24000L);
			a.postUntil = now + Math.floorMod(DAWN - day, 24000L);
		}
		if (!fresh) {
			return;
		}
		ring(level, f, a);
		List<Worker> guards = guards(level, f, new AABB(BlockPos.containing(at)).inflate(CALL, 24.0, CALL));
		guards.sort(Comparator.comparingDouble(w -> w.distanceToSqr(at)));
		int called = 0;
		for (Worker w : guards) {
			if (called >= CALLED) {
				break;
			}
			PathfinderMob guard = w.mob();
			Senses.Track t = Senses.track(guard);
			if (t == null || Senses.foeOf(guard) != null || Arrests.busy(guard) || !Senses.lure(guard, at, null, Senses.LOST_LURE)) {
				continue;
			}
			SearchPlans.plan(guard, t, at, null, null, false);
			called++;
		}
	}

	/** The town's bell, swung; heard at its seat if it has none. */
	private static void ring(ServerLevel level, Faction f, Alert a) {
		if (!a.bellLooked) {
			a.bellLooked = true;
			a.bell = WarAlert.findBell(level, f.seat());
		}
		if (a.bell != null && level.getBlockState(a.bell).getBlock() instanceof BellBlock block && block.attemptToRing(level, a.bell, null)) {
			return;
		}
		level.playSound(null, a.bell != null ? a.bell : f.seat(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 1.0F);
	}

	private static List<Worker> guards(ServerLevel level, Faction f, AABB box) {
		return new ArrayList<>(Workers.near(level, box, w -> w.factionId() == f.id() && w.isAlive() && Footsteps.guard(w.mob()) && !Downed.isDowned(w.mob())));
	}

	/** Whether town {@code realm} is on alert. */
	public static boolean on(ServerLevel level, int realm) {
		Alert a = ALERTS.get(realm);
		return a != null && a.until > level.getGameTime();
	}

	/**
	 * (Andy's jail pick b2) Whether the town whose law holds at {@code pos} is searching for a killer: no tolls, greetings,
	 * searches or bouts there till the alert's over (it holds while the body still lies there).
	 */
	static boolean hushed(ServerLevel level, net.minecraft.core.BlockPos pos) {
		if (ALERTS.isEmpty()) {
			return false;
		}
		Faction law = Theft.lawAt(level, pos);
		return law != null && on(level, law.id());
	}

	/** How much further {@code looker} sees: {@link #SIGHT} for a guard of a town on alert. */
	public static double sight(Mob looker) {
		return looker instanceof Worker w && w.factionId() >= 0 && looker.level() instanceof ServerLevel level && Footsteps.guard(looker) && on(level, w.factionId())
			? SIGHT : 1.0;
	}

	/** Whether {@code guard} is the one keeping watch by a body (its beat waits meanwhile, {@link GuardBeats}). */
	static boolean posted(Mob guard) {
		if (ALERTS.isEmpty()) {
			return false;
		}
		long now = guard.level().getGameTime();
		for (Alert a : ALERTS.values()) {
			if (guard.getUUID().equals(a.posted) && now < a.postUntil) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || ALERTS.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Alert a : new ArrayList<>(ALERTS.values())) {
			Faction f = Factions.get(server, a.realm);
			if (f == null || f.fallen()) {
				ALERTS.remove(a.realm);
				continue;
			}
			// the place stays on alert while the body lies there
			Entity body = a.body == null ? null : level.getEntity(a.body);
			if (body != null && body.isAlive() && KitchenCompat.isFreeCorpse(body)) {
				a.until = Math.max(a.until, now + EVERY * 2L);
			} else {
				a.body = null;
			}
			if (a.at != null && now < a.postUntil) {
				watch(level, f, a, now);
			} else {
				a.at = null;
				a.posted = null;
			}
			if (a.until <= now && a.at == null) {
				ALERTS.remove(a.realm);
			}
		}
	}

	/** The watch by the body: a guard posted there (the nearest free one, if none is), stood and looking about. */
	private static void watch(ServerLevel level, Faction f, Alert a, long now) {
		Vec3 at = a.at;
		PathfinderMob guard = a.posted != null && level.getEntity(a.posted) instanceof PathfinderMob g && g.isAlive() && !Downed.isDowned(g) ? g : null;
		if (guard == null) {
			if (!Loaded.made(level, BlockPos.containing(at))) {
				return;
			}
			List<Worker> guards = guards(level, f, new AABB(BlockPos.containing(at)).inflate(CALL, 24.0, CALL));
			guards.removeIf(w -> posted(w.mob()) || Arrests.busy(w.mob()));
			guards.sort(Comparator.comparingDouble(w -> w.distanceToSqr(at)));
			if (guards.isEmpty()) {
				return;
			}
			guard = guards.get(0).mob();
			a.posted = guard.getUUID();
			Speech.say(level, guard, Component.translatable("wary.jaymoskingdoms.posted." + guard.getRandom().nextInt(POSTED_LINES)), Speech.WHITE, Wariness.RANGE);
		}
		if (Senses.foeOf(guard) != null || GuardWatch.investigating(guard) || Arrests.busy(guard) || guard.isSleeping()) {
			// (a fight or a search first: the watch waits)
			return;
		}
		if (guard.position().distanceToSqr(at) > POSTED_NEAR * POSTED_NEAR) {
			if (guard.getNavigation().isDone() || level.getServer().getTickCount() % (EVERY * 2L) == 0) {
				guard.getNavigation().moveTo(at.x, at.y, at.z, PACE);
			}
			return;
		}
		guard.getNavigation().stop();
		if (guard instanceof Villager v) {
			v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
		}
		if (guard.getRandom().nextInt(6) == 0) {
			Pondering.scanNow(level, guard);
		}
	}
}
