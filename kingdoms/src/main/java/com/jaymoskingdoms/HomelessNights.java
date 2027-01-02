package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Elbowroom;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Beds for the townsfolk, and the nights of those still without one. The Deck log of Andy's 2026-12-15 clip (and the
 * Fenmere one of 2026-12-11) had nearly every villager "home none". Two reasons stood out in the code: a town's free beds
 * were never handed out (MCA gives a villager a bed only through its own village records, and a realm's town isn't always
 * one of those), and a realm stops building houses at its growth order's last count, however many live there. Andy's pace
 * picks (w5): "I find out why so many have no bed and fix it; anyone still without one sits down somewhere sheltered for the
 * night (the tavern, a fire, under a roof) instead of shuffling"; his note: "there NEEDS to be enough beds for the
 * inhabitants, more homes should be built if necessary".
 * <ul>
 * <li><b>Free beds handed out</b>: now and then each town's homeless are each given the free bed nearest them (MCA's own "take
 * the free bed nearest here", {@link McaCompat#homeAt}); a line in the log says how it stands ({@code [homes]}).</li>
 * <li><b>More homes</b>: while a town has more people than beds, its builders put up another house past the growth order's
 * count ({@link #shortOf}, {@link Planner#eligible}).</li>
 * <li><b>A sheltered night</b>: one still without a bed at bedtime goes to the tavern, else a lit fire near by, else stays under
 * the roof they're under ({@link TakeCover} brings them in out of the open), and sits down there till morning.</li>
 * </ul>
 */
final class HomelessNights {
	/** Looked at this often (ticks); beds handed out and counted at most this often a town (ticks); the most given at once. */
	static final int EVERY = 20, BEDS_EVERY = 600, GIVE_MOST = 4;
	/** A town's people and beds are counted this far from its seat. */
	static final double RANGE = Economy.POPULATION_RANGE;
	/** A tavern this near, or a lit fire this near, is where a homeless one sits the night. */
	static final double TAVERN_NEAR = 48.0;
	static final int FIRE_NEAR = 12;
	/** How long they walk there before sitting where they are (ticks); how near is there. */
	static final int TRAVEL = 600;
	static final double THERE = 1.6;
	static final float WALK = 0.5F;

	/** Each town's people less its beds, when last counted. */
	private static final Map<Integer, Integer> SHORT = new HashMap<>();
	private static final Map<Integer, Long> COUNTED = new HashMap<>();
	/** The day each town's state was last logged. */
	private static final Map<Integer, Long> LOGGED = new HashMap<>();

	private static final class Night {
		@Nullable BlockPos to;
		@Nullable Vec3 face;
		final long since;

		Night(long since) {
			this.since = since;
		}
	}

	private static final Map<UUID, Night> NIGHTS = new HashMap<>();

	private HomelessNights() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HomelessNights::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHORT.clear();
			COUNTED.clear();
			LOGGED.clear();
			NIGHTS.clear();
		});
	}

	/** How many more people than beds town {@code faction} had when last counted (0 if none, or not counted). */
	static int shortOf(int faction) {
		return Math.max(0, SHORT.getOrDefault(faction, 0));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || !McaCompat.LOADED) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		boolean night = Homes.bedtime(level);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(RANGE),
				v -> v.isAlive() && !Visitors.is(v) && !Envoys.is(v) && !Drifters.is(v));
			Long counted = COUNTED.get(f.id());
			if (counted == null || now - counted >= BEDS_EVERY) {
				COUNTED.put(f.id(), now);
				beds(level, f, folk, now);
			}
			if (night) {
				for (Villager v : folk) {
					if (!v.isBaby() && McaCompat.home(v).isEmpty()) {
						night(level, f, v, now);
					}
				}
			}
		}
		if (!night && !NIGHTS.isEmpty()) {
			// (morning: up off the floor, and about their day)
			for (UUID id : List.copyOf(NIGHTS.keySet())) {
				if (level.getEntity(id) instanceof Villager v) {
					GroundSeats.standUp(v);
				}
			}
			NIGHTS.clear();
		}
	}

	// ---- beds -----------------------------------------------------------------------------------------------------------

	/** {@code f}'s beds counted against its people, and its free ones given to its homeless, the nearest to each. */
	private static void beds(ServerLevel level, Faction f, List<Villager> folk, long now) {
		long beds = Homes.loadedHomes(level, f.seat(), (int)RANGE, PoiManager.Occupancy.ANY).count();
		List<BlockPos> free = new ArrayList<>(Homes.loadedHomes(level, f.seat(), (int)RANGE, PoiManager.Occupancy.HAS_SPACE).map(PoiRecord::getPos)
			.map(BlockPos::immutable).toList());
		int homeless = 0, given = 0;
		for (Villager v : folk) {
			if (McaCompat.home(v).isPresent()) {
				continue;
			}
			homeless++;
			if (given >= GIVE_MOST || free.isEmpty() || v.isSleeping()) {
				continue;
			}
			BlockPos bed = free.stream().min(Comparator.comparingDouble(p -> p.distSqr(v.blockPosition()))).orElseThrow();
			if (McaCompat.homeAt(v, level, bed)) {
				given++;
				McaCompat.home(v).ifPresent(h -> free.remove(h.pos()));
				free.remove(bed);
			} else {
				// (MCA wouldn't give that one: not offered again this round)
				free.remove(bed);
			}
		}
		SHORT.put(f.id(), (int)(folk.size() - beds));
		long day = Festivals.day(level);
		if (homeless > 0 && !Long.valueOf(day).equals(LOGGED.get(f.id()))) {
			LOGGED.put(f.id(), day);
			JaymosKingdoms.LOGGER.info("[homes] {}: {} of {} without a bed; {} beds, {} free, {} given one now{}", f.name(), homeless, folk.size(), beds,
				free.size() + given, given, folk.size() > beds ? "; short of beds, a house is wanted" : "");
		}
	}

	// ---- a sheltered night --------------------------------------------------------------------------------------------

	/** One think of {@code v}'s night with no bed: on the way to a tavern or a fire, or under a roof, and sat down there. */
	private static void night(ServerLevel level, Faction f, Villager v, long now) {
		UUID id = v.getUUID();
		if (GroundSeats.sitting(v)) {
			if (Frights.afraid(id) || v.hurtTime > 0 || Downed.isDowned(v)) {
				GroundSeats.standUp(v);
				NIGHTS.remove(id);
			}
			return;
		}
		if (MoonFestival.going(v)) {
			// (dancing till morning: no bed is missed)
			NIGHTS.remove(id);
			return;
		}
		if (v.isSleeping() || v.isPassenger() || Frights.afraid(id) || Frights.scared(id) || Frights.covering(id) != null || Downed.isDowned(v)
			|| McaCompat.busy(v) || McaCompat.panicking(v) || Comrades.target(v) != null || v.hurtTime > 0 || Neighbours.meeting(v)
			|| SitDownTalks.busy(v) || v instanceof Worker w && w.role() >= 0 && !Rulers.offDuty(v, w, Royals.timeOfDay(level))) {
			return;
		}
		Night n = NIGHTS.get(id);
		if (n == null) {
			n = new Night(now);
			place(level, f, v, n);
			NIGHTS.put(id, n);
		}
		boolean roofed = !level.canSeeSky(v.blockPosition().above());
		if (n.to != null && now - n.since < TRAVEL && v.position().distanceToSqr(Vec3.atBottomCenterOf(n.to)) > THERE * THERE) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, n.to, WALK, 0);
			return;
		}
		if (n.to == null && !roofed) {
			// (out under the sky: TakeCover brings them in first)
			return;
		}
		GroundSeats.sitDown(v, n.face);
	}

	/** Where {@code v} sits the night: the tavern, else a lit fire near, else where they are (under a roof). */
	private static void place(ServerLevel level, Faction f, Villager v, Night n) {
		for (Meals.Eatery e : Meals.eateries(level, f)) {
			if (e.tavern() && e.counter().closerThan(v.blockPosition(), TAVERN_NEAR)) {
				BlockPos spot = Construction.standable(level, e.counter().offset(v.getRandom().nextInt(7) - 3, 0, v.getRandom().nextInt(7) - 3), 3);
				if (!level.canSeeSky(spot.above()) && !Elbowroom.occupied(level, spot, v)) {
					n.to = spot;
					n.face = Vec3.atCenterOf(e.counter());
					return;
				}
			}
		}
		BlockPos at = v.blockPosition();
		BlockPos min = at.offset(-FIRE_NEAR, -3, -FIRE_NEAR), max = at.offset(FIRE_NEAR, 3, FIRE_NEAR);
		if (Loaded.made(level, min, max)) {
			BlockPos fire = null;
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				BlockState st = level.getBlockState(p);
				if (st.getBlock() instanceof CampfireBlock && st.getValue(CampfireBlock.LIT) && (fire == null || p.distSqr(at) < fire.distSqr(at))) {
					fire = p.immutable();
				}
			}
			if (fire != null) {
				double angle = v.getRandom().nextDouble() * Math.PI * 2.0;
				BlockPos spot = Construction.standable(level, fire.offset((int)Math.round(Math.cos(angle) * 2.0), 0, (int)Math.round(Math.sin(angle) * 2.0)), 1);
				n.to = spot;
				n.face = Vec3.atCenterOf(fire);
			}
		}
	}
}
