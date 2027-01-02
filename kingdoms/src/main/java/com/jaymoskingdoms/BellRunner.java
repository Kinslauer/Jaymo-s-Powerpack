package com.jaymoskingdoms;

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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lookout bell runner &amp; coordinated sheltering: when hostiles are spotted near a settlement, the nearest guard or
 * lookout physically sprints to the town's {@link net.minecraft.world.level.block.Blocks#BELL}, rings it by hand,
 * rallies the town's guards ({@link AlarmBells#alarm}), and sends non-combatant townsfolk rushing indoors to shelter
 * ({@link Frights#shelter}).
 */
public final class BellRunner {
	static final int EVERY = 10;
	static final double WATCHED = 80.0, SPOT_RANGE = 36.0, SHELTER_RANGE = 64.0;
	static final double BELL_REACH = 2.6, SPRINT_SPEED = 1.25;
	static final long RUN_MAX = 240L, COOLDOWN = 600L, SHELTER_TICKS = 400L;

	private static final class Run {
		final UUID runnerId;
		final UUID foeId;
		final BlockPos bell;
		final long started;

		Run(UUID runnerId, UUID foeId, BlockPos bell, long started) {
			this.runnerId = runnerId;
			this.foeId = foeId;
			this.bell = bell;
			this.started = started;
		}
	}

	/** Faction id -> active bell run. */
	private static final Map<Integer, Run> RUNS = new HashMap<>();
	/** Faction id -> next game time a lookout may run for the bell again. */
	private static final Map<Integer, Long> NEXT = new HashMap<>();

	private BellRunner() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BellRunner::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNS.clear();
			NEXT.clear();
		});
	}

	/** True while {@code mob} is sprinting to ring the town bell. */
	public static boolean running(Mob mob) {
		for (Run r : RUNS.values()) {
			if (r.runnerId.equals(mob.getUUID())) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				RUNS.remove(f.id());
				continue;
			}
			Run run = RUNS.get(f.id());
			if (run != null) {
				stepRun(level, f, run, now);
			} else if (now >= NEXT.getOrDefault(f.id(), 0L)) {
				trySpot(level, f, now);
			}
		}
	}

	private static void trySpot(ServerLevel level, Faction f, long now) {
		BlockPos bell = WarAlert.findBell(level, f.seat());
		if (bell == null || !Loaded.made(level, bell)) {
			return;
		}
		LivingEntity foe = nearestSurfaceFoe(level, f.seat());
		if (foe == null) {
			return;
		}
		PathfinderMob runner = nearestLookout(level, bell, foe);
		if (runner == null) {
			return;
		}
		RUNS.put(f.id(), new Run(runner.getUUID(), foe.getUUID(), bell, now));
		Speech.say(level, runner, Component.translatable("speech.jaymoskingdoms.bell.runner_shout"), Speech.RED, 28.0);
	}

	private static void stepRun(ServerLevel level, Faction f, Run run, long now) {
		if (now - run.started > RUN_MAX
			|| !(level.getEntity(run.runnerId) instanceof PathfinderMob runner) || !runner.isAlive() || Downed.isDowned(runner)) {
			RUNS.remove(f.id());
			return;
		}
		Vec3 at = Vec3.atCenterOf(run.bell);
		if (runner.position().distanceToSqr(at) > BELL_REACH * BELL_REACH) {
			runner.setSprinting(true);
			runner.getNavigation().moveTo(at.x, at.y, at.z, SPRINT_SPEED);
			return;
		}
		runner.setSprinting(false);
		runner.getNavigation().stop();
		runner.getLookControl().setLookAt(at.x, at.y, at.z);
		runner.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (level.getBlockState(run.bell).getBlock() instanceof BellBlock block) {
			block.attemptToRing(level, run.bell, null);
		}
		level.playSound(null, run.bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 1.0F);
		Fx.ring(level, at.add(0.0, 0.8, 0.0), 2.2F, 0xE8C050);

		LivingEntity foe = level.getEntity(run.foeId) instanceof LivingEntity le && le.isAlive() ? le : nearestSurfaceFoe(level, run.bell);
		if (foe != null) {
			AlarmBells.alarm(level, f, foe);
			shelterTownsfolk(level, run.bell, foe.blockPosition(), now);
		}
		RUNS.remove(f.id());
		NEXT.put(f.id(), now + COOLDOWN);
	}

	/**
	 * The townsfolk who hear the bell ({@link Sightlines#hears}: not down in a cellar under stone, Andy 2026-12-25) go home if
	 * it's near, else away from the monster at {@code threat}. (They were sent to the monster's own spot before.)
	 */
	private static void shelterTownsfolk(ServerLevel level, BlockPos bell, BlockPos threat, long now) {
		Vec3 ring = Vec3.atCenterOf(bell);
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(SHELTER_RANGE),
			v -> v.isAlive() && !Downed.isGuard(v) && !Downed.isDowned(v));
		for (Villager v : folk) {
			if (!Sightlines.hears(level, v, ring, SHELTER_RANGE)) {
				continue;
			}
			java.util.Optional<net.minecraft.core.GlobalPos> home = McaCompat.home(v);
			boolean homeNear = home.isPresent() && home.get().dimension() == level.dimension()
				&& home.get().pos().closerThan(v.blockPosition(), Frights.SHELTER_HOME);
			BlockPos to = homeNear ? home.get().pos() : Frights.away(level, v, Vec3.atCenterOf(threat));
			Frights.shelter(level, v, to, now + SHELTER_TICKS);
		}
	}

	private static @Nullable LivingEntity nearestSurfaceFoe(ServerLevel level, BlockPos center) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(SPOT_RANGE, 10.0, SPOT_RANGE),
			m -> m.isAlive() && (m instanceof Enemy || Raids.isRaider(m)) && !HindsMen.quiet(m) && AlarmBells.aboveGround(level, center, m))) {
			double d = m.distanceToSqr(Vec3.atCenterOf(center));
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	private static @Nullable PathfinderMob nearestLookout(ServerLevel level, BlockPos bell, LivingEntity foe) {
		PathfinderMob best = null;
		double bestD = Double.MAX_VALUE;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, new AABB(bell).inflate(WATCHED),
			m -> m.isAlive() && Downed.isGuard(m) && !Downed.isDowned(m) && !m.isSleeping()
				// (Andy, 2026-12-25: "a realistic sightline to react to") a foe he can see, not one merely near
				&& m.hasLineOfSight(foe))) {
			double d = m.distanceToSqr(Vec3.atCenterOf(bell));
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}
}
