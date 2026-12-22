package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (siege-wall-bolts; Andy, 2026-12-18: "rich kingdoms put bolt throwers on their walls") A kingdom at least
 * {@link Wealth.Tier#PROSPEROUS prosperous}, with a keep, sets {@link #FEWEST} to {@link #MOST} {@link BoltThrower}s on its
 * archers' posts (those its {@link Cannons} haven't taken), facing out. An archer of the kingdom's nearby takes the seat
 * and looses at their foe ({@link SiegeEngine#wallTick}); a bolt thrower with no archer near gets one of its own, hired as
 * any archer is. A kingdom that grows poor sells them off. Players can wreck them, for splinters only.
 */
final class WallEngines {
	/** How often the kingdoms' wall engines are counted, and how often each checks its kingdom can keep it (ticks). */
	static final int CHECK = 1200, UPKEEP = 200;
	/** How often a wall engine with no one on it looks for an archer of its kingdom, and how far (ticks, blocks). */
	static final int CREW_CHECK = 40;
	static final double CREW_REACH = 4.0;
	/** Each qualifying kingdom keeps this many to this many (the same number for the same kingdom). */
	static final int FEWEST = 1, MOST = 3;
	/** How far from the seat its engines are counted; none is set nearer than this to another engine or cannon (blocks). */
	static final double RANGE = 96.0, APART = 3.0;
	/** A wall engine with no archer of its kingdom this near hires one (blocks). */
	static final double HIRE_REACH = 6.0;

	private WallEngines() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % CHECK == 0) {
				tick(server, level);
			}
		});
	}

	/** Whether {@code f} sets and keeps wall engines. */
	static boolean keeps(MinecraftServer server, Faction f) {
		return !f.fallen() && Wealth.atLeast(server, f, Wealth.Tier.PROSPEROUS);
	}

	static void tick(MinecraftServer server, ServerLevel level) {
		for (Faction f : Factions.all(server)) {
			Castle.Keep keep = Factions.keep(server, f.id());
			if (keep == null || !keeps(server, f) || !Loaded.made(level, f.seat())) {
				continue;
			}
			AABB round = new AABB(f.seat()).inflate(RANGE);
			List<SiegeEngine> have = new ArrayList<>(level.getEntitiesOfClass(SiegeEngine.class, round, e -> e.isAlive() && e.wallFaction == f.id()));
			List<Cannon> cannons = level.getEntitiesOfClass(Cannon.class, round, Cannon::isAlive);
			int want = FEWEST + Math.floorMod(f.id() * 17 + 3, MOST - FEWEST + 1);
			List<BlockPos> posts = new ArrayList<>(keep.posts());
			// (the same posts for the same kingdom every time, in another order than its cannons take them)
			posts.sort(Comparator.comparingInt(p -> Math.floorMod(p.hashCode() * 53 + f.id() * 7, 1013)));
			// (only bolt throwers count toward its number: a walled city's yard trebuchet is CityGates')
			int bolts = (int)have.stream().filter(e -> e instanceof BoltThrower).count();
			for (BlockPos spot : posts) {
				if (bolts >= want) {
					break;
				}
				Vec3 at = Vec3.atBottomCenterOf(spot);
				if (!Loaded.made(level, spot) || !level.getBlockState(spot).isAir() || have.stream().anyMatch(e -> e.position().distanceTo(at) < APART)
					|| cannons.stream().anyMatch(c -> c.position().distanceTo(at) < APART)) {
					continue;
				}
				BoltThrower bolt = BoltThrower.TYPE.create(level, EntitySpawnReason.STRUCTURE);
				if (bolt == null) {
					continue;
				}
				double dx = spot.getX() - f.seat().getX(), dz = spot.getZ() - f.seat().getZ();
				bolt.snapTo(at.x, at.y, at.z, (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG), 0.0F);
				bolt.setOnWall(f.id());
				level.addFreshEntity(bolt);
				have.add(bolt);
				bolts++;
				JaymosKingdoms.LOGGER.debug("{} set a bolt thrower at {}", f.name(), spot);
			}
			for (SiegeEngine e : have) {
				if (e.getPassengers().isEmpty() && archer(level, e, HIRE_REACH) == null) {
					hire(level, f, e);
				}
			}
		}
	}

	/** An archer of {@code engine}'s kingdom within {@code reach} of it, not on anything and awake; else null. */
	static @Nullable PathfinderMob archer(ServerLevel level, SiegeEngine engine, double reach) {
		for (Worker w : Workers.near(level, engine.getBoundingBox().inflate(reach), w -> w.isAlive() && w.role() == Folk.ARCHER
			&& w.factionId() == engine.wallFaction && !w.mob().isPassenger() && !w.mob().isSleeping())) {
			return w.mob();
		}
		return null;
	}

	/** An archer for {@code engine}, hired onto it and counted in its kingdom's roster. */
	static void hire(ServerLevel level, Faction f, SiegeEngine engine) {
		Folk archer = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.STRUCTURE);
		if (archer == null) {
			return;
		}
		archer.snapTo(engine.getX(), engine.getY(), engine.getZ(), engine.getYRot(), 0.0F);
		archer.setup(Folk.ARCHER, f, engine.blockPosition(), 1);
		level.addFreshEntity(archer);
		archer.startRiding(engine);
		Factions.update(level.getServer(), f.id(), x -> x.withHoldings(x.holdings().adjust(Folk.ARCHER, 1)));
	}
}
