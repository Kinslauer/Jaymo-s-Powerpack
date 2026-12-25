package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's walled-city pick g2 (2026-12-22): the gates "Barred shut. The defenders sally out through a postern now and then
 * to burn or wreck engines parked too close". While a walled city ({@link CityWalls}) is besieged and its wall still
 * stands, every so often ({@link #EVERY}, give or take) the besiegers' engine nearest one of its posterns, if it stands
 * within {@link #REACH} of it, draws a sally: up to {@link #MEN} of the city's fighting folk from near that postern go out
 * through it ({@link CityGates#sally} opens its door) and over its footbridge to the engine, set it alight and hack at it
 * until it's wrecked ({@link #BLOWS}), then come back in and the postern is barred again. A sally that goes on too long,
 * or whose men are all down, turns back; the postern's barred once they're in, or after {@link #BACK_TICKS} at the latest.
 */
final class CitySallies {
	/** How often sallies are looked at (ticks). */
	static final int STEP = 20;
	/** A sally's first chance this long into a siege, and the next this long after the last ends (ticks), a third either way. */
	static final int FIRST = 1200, EVERY = 3600;
	/** An engine this near a postern's far end (blocks) is near enough to sally against. */
	static final double REACH = 48.0;
	/** Up to this many go; fewer than {@link #LEAST} and none does; they're looked for this near the postern. */
	static final int MEN = 3, LEAST = 2;
	static final double MUSTER = 48.0;
	/** Within this of the engine they strike it; it's wrecked after this many blows. */
	static final double STRIKE = 2.8;
	static final int BLOWS = 8;
	/** Out this long at most, then back; back this long at most, then the postern's barred anyway (ticks). */
	static final int OUT_TICKS = 1600, BACK_TICKS = 600;
	static final double SPEED = 1.15;

	private static final class Sally {
		long nextAt;
		int postern = -1;
		@Nullable UUID engine;
		final List<UUID> men = new ArrayList<>();
		final Map<UUID, BlockPos> homes = new HashMap<>();
		final Map<UUID, Integer> radii = new HashMap<>();
		boolean back;
		long since;
		int blows;
	}

	private static final Map<WarParties.Party, Sally> SALLIES = new IdentityHashMap<>();

	private CitySallies() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % STEP == 0) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ServerLevel level = Factions.level(server);
			for (Map.Entry<WarParties.Party, Sally> e : SALLIES.entrySet()) {
				release(level, e.getKey(), e.getValue());
			}
			SALLIES.clear();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SALLIES.clear());
	}

	private static void tick(ServerLevel level) {
		long now = level.getGameTime();
		List<WarParties.Party> live = new ArrayList<>();
		for (WarParties.Party party : WarParties.active()) {
			CitySieges.Front front = party.city;
			if (front == null || front.wall == null || party.phase != WarParties.Phase.SIEGE || party.siegeEnded) {
				continue;
			}
			Faction f = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
			if (f == null || f.fallen()) {
				continue;
			}
			live.add(party);
			Sally s = SALLIES.computeIfAbsent(party, p -> {
				Sally n = new Sally();
				n.nextAt = now + jitter(level, FIRST);
				return n;
			});
			if (s.postern >= 0) {
				drive(level, party, f, front, s, now);
			} else if (now >= s.nextAt && front.stage == CitySieges.Stage.WALL) {
				start(level, party, f, front, s, now);
			}
		}
		// (sieges over: anyone still out comes home, and the postern's barred)
		SALLIES.entrySet().removeIf(e -> {
			if (live.contains(e.getKey())) {
				return false;
			}
			release(level, e.getKey(), e.getValue());
			return true;
		});
	}

	private static long jitter(ServerLevel level, int ticks) {
		return ticks * 2L / 3L + level.getRandom().nextInt(Math.max(1, ticks * 2 / 3));
	}

	/** A sally against the besiegers' engine nearest a postern, if one's near enough and there are men to go. */
	private static void start(ServerLevel level, WarParties.Party party, Faction f, CitySieges.Front front, Sally s, long now) {
		s.nextAt = now + jitter(level, EVERY);
		CityWallPlan plan = front.wall.plan;
		Entity engine = null;
		int postern = -1;
		double best = REACH * REACH;
		for (UUID id : party.engines) {
			Entity e = level.getEntity(id);
			if (e == null || !e.isAlive()) {
				continue;
			}
			for (int p = 0; p < plan.posternCount(); p++) {
				int[] end = plan.posternEnd(p);
				double d = e.distanceToSqr(end[0] + 0.5, end[1], end[2] + 0.5);
				if (d < best) {
					best = d;
					engine = e;
					postern = p;
				}
			}
		}
		if (engine == null || !Loaded.made(level, BlockPos.containing(engine.position()))) {
			return;
		}
		int[] door = plan.posternAt(postern, -1);
		Vec3 inside = new Vec3(door[0] + 0.5, plan.posternFloor(postern) + 1, door[1] + 0.5);
		List<Folk> men = new ArrayList<>(level.getEntitiesOfClass(Folk.class, new AABB(BlockPos.containing(inside)).inflate(MUSTER),
			x -> x.isAlive() && x.combatant() && x.factionId() == f.id() && !Downed.isDowned(x) && !x.isPassenger()
				&& (x.getTarget() == null || !x.getTarget().isAlive()) && plan.inside(x.getBlockX(), x.getBlockZ())));
		if (men.size() < LEAST) {
			return;
		}
		men.sort((a, b) -> Double.compare(a.distanceToSqr(inside), b.distanceToSqr(inside)));
		s.postern = postern;
		s.engine = engine.getUUID();
		s.back = false;
		s.since = now;
		s.blows = 0;
		for (Folk m : men.subList(0, Math.min(MEN, men.size()))) {
			s.men.add(m.getUUID());
			s.homes.put(m.getUUID(), m.getHomePosition());
			s.radii.put(m.getUUID(), m.getHomeRadius());
			m.setHomeTo(engine.blockPosition(), 2);
		}
		CityGates.sally(level, f, postern, true);
		level.playSound(null, inside.x, inside.y, inside.z, SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 1.0F, 1.4F);
	}

	/** The sally under way: out to the engine and at it, or back in. */
	private static void drive(ServerLevel level, WarParties.Party party, Faction f, CitySieges.Front front, Sally s, long now) {
		CityWallPlan plan = front.wall.plan;
		Entity engine = s.engine == null ? null : level.getEntity(s.engine);
		List<Folk> men = new ArrayList<>();
		for (UUID id : s.men) {
			if (level.getEntity(id) instanceof Folk m && m.isAlive() && !Downed.isDowned(m)) {
				men.add(m);
			}
		}
		if (!s.back && (engine == null || !engine.isAlive() || men.isEmpty() || now - s.since > OUT_TICKS || front.stage != CitySieges.Stage.WALL)) {
			s.back = true;
			s.since = now;
		}
		if (!s.back) {
			for (Folk m : men) {
				if (m.distanceTo(engine) <= STRIKE) {
					m.getNavigation().stop();
					m.getLookControl().setLookAt(engine);
					m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					s.blows++;
					engine.igniteForSeconds(8.0F);
					level.playSound(null, engine.getX(), engine.getY() + 1.0, engine.getZ(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.8F, 0.9F);
					if (s.blows >= BLOWS) {
						wreck(level, engine);
						break;
					}
				} else if (m.getNavigation().isDone() || now % (STEP * 2) == 0) {
					m.getNavigation().moveTo(engine.getX(), engine.getY(), engine.getZ(), SPEED);
				}
			}
			return;
		}
		// back in through the postern, then it's barred
		int[] in = plan.posternAt(s.postern, -2);
		Vec3 home = new Vec3(in[0] + 0.5, plan.posternFloor(s.postern) + 1, in[1] + 0.5);
		boolean allIn = true;
		for (Folk m : men) {
			if (!plan.inside(m.getBlockX(), m.getBlockZ()) && m.distanceToSqr(home) > 2.25) {
				allIn = false;
				if (m.getNavigation().isDone() || now % (STEP * 2) == 0) {
					m.getNavigation().moveTo(home.x, home.y, home.z, SPEED);
				}
			}
		}
		if (allIn || now - s.since > BACK_TICKS) {
			release(level, party, s);
		}
	}

	/** An engine the sally has wrecked: it burns down to nothing. */
	private static void wreck(ServerLevel level, Entity engine) {
		level.sendParticles(ParticleTypes.LARGE_SMOKE, engine.getX(), engine.getY() + 1.0, engine.getZ(), 20, 0.8, 0.8, 0.8, 0.02);
		level.sendParticles(ParticleTypes.FLAME, engine.getX(), engine.getY() + 1.0, engine.getZ(), 24, 0.8, 0.8, 0.8, 0.02);
		level.playSound(null, engine.getX(), engine.getY() + 1.0, engine.getZ(), SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1.5F, 0.6F);
		level.playSound(null, engine.getX(), engine.getY() + 1.0, engine.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.7F);
		engine.ejectPassengers();
		engine.discard();
	}

	/** The sally over: its men back to their posts, the postern barred. */
	private static void release(ServerLevel level, WarParties.Party party, Sally s) {
		for (UUID id : s.men) {
			BlockPos home = s.homes.get(id);
			if (home != null && level.getEntity(id) instanceof Folk m) {
				m.setHomeTo(home, s.radii.getOrDefault(id, 16));
				m.getNavigation().stop();
			}
		}
		Faction f = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
		if (f != null && s.postern >= 0) {
			CityGates.sally(level, f, s.postern, false);
		}
		s.men.clear();
		s.homes.clear();
		s.radii.clear();
		s.postern = -1;
		s.engine = null;
		s.back = false;
	}
}
