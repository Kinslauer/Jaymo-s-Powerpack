package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Board bands ({@link Bands}) that lie in wait beside Mohknee's roads: a clan's patrol for the other clan's
 * ({@link ClanPatrols}), and the masterless bandits for anyone worth robbing ({@link Highwaymen}). While such a band stays
 * where it is, each of its people finds {@link HidingSpots cover} by the road, crouches and keeps still, until its prey
 * comes within {@link #SPRING} or one of them is struck; then they're all up at once. Out of sight it gives them the first
 * blow ({@link #FIRST_BLOW}). Having sprung, a band doesn't hide again at that stop.
 */
public final class LyingInWait {
	/** How far off the road they hide (blocks, least and most). */
	static final int HIDE_NEAR = 4, HIDE_FAR = 14;
	/** They spring at their prey this near (blocks). */
	static final double SPRING = 9.0;
	/** The share more those lying in wait throw into the first round of a fight nobody sees. */
	static final double FIRST_BLOW = 1.5;
	/** How often the hidden are kept still and look for their prey (ticks). */
	static final int HOLD_EVERY = 5;

	/** What a kind of band lies in wait for. */
	interface Ambush {
		/** Band {@code b}, staying where it is, lies in wait there: the same answer all through a stop, on paper and in the world. */
		boolean lies(MinecraftServer server, Bands.Band b);

		/** {@code e} is whom band {@code b} lies in wait for. */
		boolean prey(ServerLevel level, Bands.Band b, LivingEntity e);

		/** {@code us}, on their feet again, go for {@code foe}. */
		void sprang(ServerLevel level, Bands.Band b, List<Mob> us, LivingEntity foe);
	}

	/** One lying in wait: whose band, and where. */
	private record Hider(String band, BlockPos spot) {
	}

	/** Those lying in wait now. */
	private static final Map<Mob, Hider> HIDING = new IdentityHashMap<>();
	/** Bands that have sprung, and till when they won't hide again (game time). */
	private static final Map<String, Long> SPRUNG = new HashMap<>();

	private LyingInWait() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % HOLD_EVERY == 2 && !HIDING.isEmpty()) {
				hidden(Factions.level(server));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HIDING.clear();
			SPRUNG.clear();
		});
	}

	private static @Nullable Ambush of(Bands.Band b) {
		Bands.BandKind kind = b.kindOf();
		return kind == Bands.BandKind.PATROL ? ClanPatrols.AMBUSH : kind == Bands.BandKind.HIGHWAYMEN ? Highwaymen.AMBUSH : null;
	}

	/** {@code m} is lying in wait by a road: no guard's own eyes set him on anyone ({@link McaCompat#foe}), and nobody has seen him. */
	public static boolean lying(Entity m) {
		return !HIDING.isEmpty() && m instanceof Mob mob && HIDING.containsKey(mob);
	}

	/** What a side lying in wait throws into the first round of a fight on paper ({@link Meetings}). */
	static double firstBlow(MinecraftServer server, Board.Unseen u) {
		Bands.Band b = u.by().kind().equals("band") ? Bands.bands(server).get(u.id()) : null;
		Ambush a = b == null ? null : of(b);
		return a != null && a.lies(server, b) ? FIRST_BLOW : 1.0;
	}

	/** (Bands.live) Band {@code b}, staying where it is, lies in wait there: each of {@code here} to his cover. False if it only stops. */
	static boolean settle(ServerLevel level, Bands.Band b, List<Mob> here) {
		Ambush ambush = of(b);
		if (ambush == null || !ambush.lies(level.getServer(), b)) {
			return false;
		}
		Long till = SPRUNG.get(b.id());
		if (till != null) {
			if (level.getGameTime() < till) {
				return false;
			}
			SPRUNG.remove(b.id());
		}
		List<BlockPos> taken = new ArrayList<>();
		for (Hider h : HIDING.values()) {
			if (h.band().equals(b.id())) {
				taken.add(h.spot());
			}
		}
		for (Mob m : here) {
			if (HIDING.containsKey(m) || Downed.isDowned(m) || Captives.bound(m)) {
				continue;
			}
			BlockPos spot = HidingSpots.find(level, b.goal(), HIDE_NEAR, HIDE_FAR, taken, level.getRandom());
			if (spot == null) {
				// (bare ground: he gets down where he is)
				spot = m.blockPosition();
			}
			taken.add(spot);
			HIDING.put(m, new Hider(b.id(), spot));
		}
		return true;
	}

	/** The hidden: to their spots, down and still, till their prey comes near enough or their stop is over. */
	private static void hidden(ServerLevel level) {
		MinecraftServer server = level.getServer();
		Map<String, List<Mob>> bands = new HashMap<>();
		for (Map.Entry<Mob, Hider> e : new ArrayList<>(HIDING.entrySet())) {
			Mob m = e.getKey();
			if (!m.isAlive() || m.isRemoved() || Downed.isDowned(m) || Captives.bound(m) || !m.hasAttached(Bands.BAND_OF)) {
				rise(m);
			} else {
				bands.computeIfAbsent(e.getValue().band(), id -> new ArrayList<>()).add(m);
			}
		}
		for (Map.Entry<String, List<Mob>> e : bands.entrySet()) {
			Bands.Band b = Bands.bands(server).get(e.getKey());
			Ambush ambush = b == null ? null : of(b);
			List<Mob> us = e.getValue();
			if (ambush == null || !ambush.lies(server, b)) {
				us.forEach(LyingInWait::rise);
				continue;
			}
			LivingEntity foe = near(level, b, ambush, us);
			if (foe != null) {
				us.forEach(LyingInWait::rise);
				SPRUNG.put(b.id(), Math.max(b.until(), level.getGameTime() + Bands.LIVE_EVERY));
				ambush.sprang(level, b, us, foe);
				continue;
			}
			for (Mob m : us) {
				keep(m, HIDING.get(m).spot());
			}
		}
	}

	/** Whoever the hidden {@code us} spring at now: one who struck them, or their prey within {@link #SPRING}. */
	private static @Nullable LivingEntity near(ServerLevel level, Bands.Band b, Ambush ambush, List<Mob> us) {
		for (Mob m : us) {
			if (m.hurtTime > 0 && m.getLastHurtByMob() != null && m.canAttack(m.getLastHurtByMob())) {
				return m.getLastHurtByMob();
			}
		}
		for (Mob m : us) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(SPRING),
				x -> x != m && x.isAlive() && !lying(x) && !Downed.isDowned(x) && ambush.prey(level, b, x))) {
				if (m.distanceToSqr(e) < SPRING * SPRING && m.canAttack(e)) {
					return e;
				}
			}
		}
		return null;
	}

	/** Each of {@code us} with nobody to fight takes the nearest of {@code them}. */
	static void clash(List<Mob> us, List<? extends LivingEntity> them) {
		for (Mob m : us) {
			if (Comrades.target(m) != null || Comrades.busy(m)) {
				continue;
			}
			LivingEntity foe = null;
			for (LivingEntity e : them) {
				if (m.canAttack(e) && (foe == null || m.distanceToSqr(e) < m.distanceToSqr(foe))) {
					foe = e;
				}
			}
			if (foe != null) {
				m.setAggressive(true);
				Comrades.aim(m, foe);
			}
		}
	}

	/** Those of band {@code b} in the world who are on their feet and not lying in wait. */
	static List<Mob> up(ServerLevel level, Bands.Band b) {
		List<Mob> out = Bands.here(level, b);
		out.removeIf(m -> Downed.isDowned(m) || Captives.bound(m) || HIDING.containsKey(m));
		return out;
	}

	/** {@code m} goes to his spot, or, there, keeps down and still. */
	private static void keep(Mob m, BlockPos spot) {
		if (Comrades.target(m) != null) {
			Comrades.stand(m);
		}
		if (m.position().distanceTo(Vec3.atBottomCenterOf(spot)) > 1.6 && !m.isShiftKeyDown()) {
			if (m instanceof Villager v) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, spot, Bands.WALK, 0);
				if (!v.getNavigation().isDone() || v.getRandom().nextInt(40) != 0) {
					return;
				}
				// (no way to it: he gets down where he is)
			} else if (m.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.0)) {
				return;
			}
		}
		m.setShiftKeyDown(true);
		m.getNavigation().stop();
		if (m.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
			m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	private static void rise(Mob m) {
		if (HIDING.remove(m) != null) {
			m.setShiftKeyDown(false);
		}
	}
}
