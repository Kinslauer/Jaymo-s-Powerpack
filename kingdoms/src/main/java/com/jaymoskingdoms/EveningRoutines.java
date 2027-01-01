package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * After-work evening routines for townsfolk: instead of wandering aimlessly until bedtime, each adult villager picks an
 * evening plan for the night — a quiet evening at home, heading to the tavern, sitting by a lit town campfire
 * ({@link TownFiresides}), or walking over to visit a neighbour's house — complementing {@link Overheard} scenes.
 */
public final class EveningRoutines {
	enum Plan {
		HOME,
		TAVERN,
		CAMPFIRE,
		VISIT_NEIGHBOUR
	}

	static final int EVERY = 40;
	static final long FROM = 10500L;
	static final long TO = Homes.BEDTIME;
	static final double WATCHED = 64.0;
	static final float WALK = 0.5F;
	/** Not there after this long (ticks), the plan's given up; seats are looked for this near where they went (a tavern, a house). */
	static final long GIVE_UP = 1800L;
	static final int TAVERN_REACH = 12, HOME_REACH = 6;

	private static final class Routine {
		final long day;
		final Plan plan;
		final BlockPos target;
		final @Nullable UUID hostId;
		final String hostName;
		boolean arrived;
		boolean chatted;
		/** Got there (or gave it up): the evening is theirs again, for a seat, a talk or an errand. */
		boolean over;
		/** When they first set off, or -1. */
		long setOff = -1L;

		Routine(long day, Plan plan, BlockPos target, @Nullable UUID hostId, String hostName) {
			this.day = day;
			this.plan = plan;
			this.target = target;
			this.hostId = hostId;
			this.hostName = hostName;
		}
	}

	private static final Map<UUID, Routine> PLANS = new HashMap<>();

	private EveningRoutines() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(EveningRoutines::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PLANS.clear());
	}

	static @Nullable Plan planOf(Villager v) {
		Routine r = PLANS.get(v.getUUID());
		return r == null ? null : r.plan;
	}

	/** {@code v} is on the way to where they're spending the evening. */
	public static boolean underway(Villager v) {
		Routine r = PLANS.get(v.getUUID());
		return r != null && !r.over && r.plan != Plan.CAMPFIRE;
	}

	static boolean visiting(Villager v) {
		Routine r = PLANS.get(v.getUUID());
		return r != null && r.plan == Plan.VISIT_NEIGHBOUR && r.arrived;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long timeOfDay = Royals.timeOfDay(level);
		if (timeOfDay < FROM || timeOfDay >= TO) {
			if (!PLANS.isEmpty() && (timeOfDay >= TO || timeOfDay < 1000L)) {
				PLANS.clear();
			}
			return;
		}
		long day = Festivals.day(level);
		RandomSource rng = level.getRandom();

		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !Loaded.made(level, f.seat()) || !playerNear(level, f.seat())) {
				continue;
			}
			List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
				v -> v.isAlive() && !v.isBaby() && !Visitors.is(v));
			if (folk.isEmpty()) {
				continue;
			}
			BlockPos tavern = findTavern(server, f);
			BlockPos campfire = TownFiresides.nearestFire(level, f);

			for (Villager v : folk) {
				if (Meals.eating(v) || Overheard.inScene(v) || McaCompat.panicking(v) || v.isSleeping()
					|| v.getTradingPlayer() != null || Bards.dancing(v) || !Routines.free(v, timeOfDay) || Routines.busy(v)
					|| Meals.due(v, timeOfDay)) {
					// (about something already, or their supper's due: the evening's plan waits for it)
					continue;
				}
				Routine r = PLANS.get(v.getUUID());
				if (r == null || r.day != day) {
					r = choosePlan(level, v, folk, tavern, campfire, day, rng);
					if (r == null) {
						continue;
					}
					PLANS.put(v.getUUID(), r);
				}
				if (!r.over) {
					step(level, f, v, r, rng);
				}
			}
		}
	}

	private static @Nullable Routine choosePlan(ServerLevel level, Villager v, List<Villager> folk,
		@Nullable BlockPos tavern, @Nullable BlockPos campfire, long day, RandomSource rng) {
		List<Plan> options = new ArrayList<>();
		options.add(Plan.HOME);
		if (tavern != null) {
			options.add(Plan.TAVERN);
			options.add(Plan.TAVERN);
		}
		if (campfire != null) {
			options.add(Plan.CAMPFIRE);
			options.add(Plan.CAMPFIRE);
		}
		if (folk.size() >= 2) {
			options.add(Plan.VISIT_NEIGHBOUR);
		}
		Plan pick = options.get(rng.nextInt(options.size()));
		return switch (pick) {
			case TAVERN -> new Routine(day, Plan.TAVERN, tavern, null, "");
			case CAMPFIRE -> new Routine(day, Plan.CAMPFIRE, campfire, null, "");
			case VISIT_NEIGHBOUR -> {
				Villager host = pickNeighbour(v, folk, rng);
				if (host != null) {
					BlockPos dest = McaCompat.home(host).map(GlobalPos::pos).orElse(host.blockPosition());
					yield new Routine(day, Plan.VISIT_NEIGHBOUR, dest, host.getUUID(), host.getName().getString());
				}
				BlockPos home = McaCompat.home(v).map(GlobalPos::pos).orElse(v.blockPosition());
				yield new Routine(day, Plan.HOME, home, null, "");
			}
			case HOME -> {
				Optional<GlobalPos> home = McaCompat.home(v);
				BlockPos dest = home.map(GlobalPos::pos).orElse(v.blockPosition());
				yield new Routine(day, Plan.HOME, dest, null, "");
			}
		};
	}

	private static @Nullable Villager pickNeighbour(Villager self, List<Villager> folk, RandomSource rng) {
		List<Villager> others = new ArrayList<>();
		for (Villager other : folk) {
			if (!other.getUUID().equals(self.getUUID()) && McaCompat.home(other).isPresent()) {
				others.add(other);
			}
		}
		return others.isEmpty() ? null : others.get(rng.nextInt(others.size()));
	}

	private static void step(ServerLevel level, Faction f, Villager v, Routine r, RandomSource rng) {
		if (r.plan == Plan.CAMPFIRE) {
			// (a place by the fire is kept for them: TownFiresides)
			r.over = true;
			return;
		}
		long now = level.getGameTime();
		if (r.setOff < 0) {
			r.setOff = now;
			Courses.fresh(v);
		}
		double distSqr = v.position().distanceToSqr(Vec3.atCenterOf(r.target));
		if (distSqr > 16.0 && !Courses.there(v, r.target, null, 4.0)) {
			if (now - r.setOff > GIVE_UP || Courses.noWay(v, r.target, null, 4.0)) {
				r.over = true;
			} else {
				Courses.keep(v, r.target, WALK, 2);
			}
			return;
		}
		r.arrived = true;
		r.over = true;
		// (there: a seat at the table or by the bar if there's one free, not stood in the middle of the floor)
		SeatLife.sitNear(level, f, v, r.target, r.plan == Plan.TAVERN ? TAVERN_REACH : HOME_REACH);
		if (r.plan == Plan.VISIT_NEIGHBOUR && !r.chatted) {
			r.chatted = true;
			McaCompat.cheer(v, 1);
			ThoughtBubbles.show(level, v, ThoughtBubbles.CHATTING);
			VillagerDiary.record(level, v, "visit", r.hostName);
			if (r.hostId != null && level.getEntity(r.hostId) instanceof Villager host && host.isAlive()) {
				v.getLookControl().setLookAt(host);
				host.getLookControl().setLookAt(v);
				ThoughtBubbles.show(level, host, ThoughtBubbles.CHATTING);
				VillagerDiary.record(level, host, "visited", v.getName().getString());
			}
		} else if (r.plan == Plan.HOME && rng.nextFloat() < 0.2F) {
			ThoughtBubbles.show(level, v, ThoughtBubbles.SLEEPY);
		}
	}

	private static @Nullable BlockPos findTavern(MinecraftServer server, Faction f) {
		for (Works.Built built : Works.of(server, f.id()).built()) {
			if (built.entry().equals(Planner.TAVERN) && built.ruined() == 0) {
				return new BlockPos(
					(built.min().getX() + built.max().getX()) / 2,
					built.min().getY() + 1,
					(built.min().getZ() + built.max().getZ()) / 2);
			}
		}
		return null;
	}

	private static boolean playerNear(ServerLevel level, BlockPos pos) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(pos, WATCHED)) {
				return true;
			}
		}
		return false;
	}
}
