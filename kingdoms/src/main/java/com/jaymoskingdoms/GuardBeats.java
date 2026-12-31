package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Grounded;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A realm's town guards on duty, with no post of their own (not the hall's or the gate's, {@link HallWatch}; not a wall
 * archer, {@link WallArchers}). MCA's guard work is its village patrol, which a realm's town isn't, so they stood where they
 * were all shift (the Deck log, 2026-12-15: a guard and two archers "still" for minutes). Andy's pace picks (w3): "They walk a
 * beat between the gate, the bell, the wall stairs and the keep, stopping at each to look about (the scan you already have);
 * archers take a spot up on a wall when there is one; anyone standing guard does it at a real post (a gate, a door), facing
 * out".
 * <ul>
 * <li><b>The beat</b>: the keep's gate, the bell, the foot of the wall's stairs (by a post on the wall), the keep, in turn; a
 * town with no keep, the bell and the town's edges. At each stop they stand and scan about ({@link Pondering}, p15).</li>
 * <li><b>Archers</b> (MCA's archers among them) go up to a free spot on the wall (one of the keep's posts) and keep it, facing
 * out; with none free, they walk the beat.</li>
 * <li><b>Standing guard</b>: one in three stands at a real post instead, the keep's gate or a door by the square, on the
 * outside of it, facing out; one guard to a post.</li>
 * </ul>
 * Their brain waits meanwhile ({@code Workers.step}); a foe, a fright, a wound, a talk, a suspicion they're looking into, or
 * their hours off, and it's theirs again.
 */
final class GuardBeats {
	/** How near a stop counts as there; how long they stand at it if they didn't stop to scan (ticks). */
	static final double THERE = 2.5;
	static final int STAND = 100, STAND_MORE = 80;
	/** At a post, how near it they keep (blocks). */
	static final double POST_LEASH = 1.2;
	/** Their walking pace on the beat. */
	static final double PACE = 0.5;
	/** The way to the next stop is asked for at most this often (ticks); a stop with no way to it is passed by after this long. */
	static final int ASK_EVERY = 40, GIVE_UP = 600;
	/** A town's stops and posts are looked for again after this long (ticks); doors are sought this far round the bell. */
	static final int LOOK_AGAIN = 6000, DOORS = 20, EDGE = 28;
	/** In a walled city, one guard in this many walks the wall walk as the watch ({@link CityGates}). */
	static final int WATCH_ONE_IN = 3;
	/** One guard in this many stands at a post; one with none free looks again this often (ticks). */
	static final int STANDS_ONE_IN = 3, POST_AGAIN = 200;
	/** (Andy's stealth pick b2) On alert a guard keeps within this of its partner (blocks); one further than the far bound walks alone. */
	static final double PAIR_NEAR = 2.5, PAIR_FAR = 64.0;

	/** A town's beat and its posts (where to stand, and the way out it faces). */
	private record Town(List<BlockPos> beat, List<Post> posts, List<Post> wall, List<BlockPos> rampart, long at) {
	}

	private record Post(BlockPos at, Vec3 out) {
	}

	private static final class Walk {
		int stop = -1, realm = -1;
		long since, standUntil = -1L, nextAsk, postTried = Long.MIN_VALUE;
		@Nullable Post post;
	}

	private static final Map<Integer, Town> TOWNS = new HashMap<>();
	private static final Map<PathfinderMob, Walk> WALKS = new WeakHashMap<>();
	/** Who holds each post, and when they were last on it or on their way (game time): one not seen in a while has let it go. */
	private record Holder(UUID who, long seen) {
	}

	private static final Map<BlockPos, Holder> HELD = new HashMap<>();
	/** A post's holder not seen this long (ticks) has let it go. */
	static final int HELD_FOR = 200;

	private GuardBeats() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TOWNS.clear();
			WALKS.clear();
			HELD.clear();
		});
	}

	/**
	 * A town guard's step ({@code Workers.step}, after their ruler's and the hall's): true while they walk their beat or keep
	 * their post (in place of their brain), false to let their brain have them.
	 */
	static boolean step(ServerLevel level, Enlisted w) {
		PathfinderMob guard = w.mob();
		long t = Royals.timeOfDay(level);
		if (guard instanceof Folk || w.role() != Folk.GUARD || w.factionId() < 0 || guard.isPassenger() || guard.isSleeping()
			|| McaCompat.busy(guard) || Downed.isDowned(guard) || Arrests.busy(guard) || Rulers.target(guard) != null || guard.hurtTime > 0
			|| Frights.afraid(guard.getUUID()) || GuardWatch.investigating(guard) || Rulers.offDuty(guard, w, t)
			|| guard.tickCount % 10 == 0 && Rulers.foeNear(level, guard)) {
			release(guard);
			return false;
		}
		Faction f = Factions.get(level.getServer(), w.factionId());
		if (f == null || f.fallen() || !f.type().isRealm() || !Loaded.made(level, guard.blockPosition())) {
			release(guard);
			return false;
		}
		Town town = town(level, f);
		long now = level.getGameTime();
		Walk walk = WALKS.computeIfAbsent(guard, g -> new Walk());
		walk.realm = f.id();
		if (TownAlert.posted(guard)) {
			// (Andy's stealth pick b6) keeping watch by a body: TownAlert has them
			return true;
		}
		if (Pondering.pondering(guard)) {
			// (stood scanning about at a stop: Pondering has them)
			return true;
		}
		boolean alert = TownAlert.on(level, f.id());
		if (walk.post == null && now - walk.postTried >= (alert ? POST_AGAIN / 4 : POST_AGAIN)) {
			walk.postTried = now;
			walk.post = post(level, guard, town, now, alert);
			if (walk.post != null) {
				walk.since = 0L;
			}
		}
		if (walk.post != null) {
			return keep(level, guard, walk, now);
		}
		// (in a walled city one guard in WATCH_ONE_IN keeps the watch on the wall walk instead: CityGates)
		boolean watch = !town.rampart().isEmpty() && Math.floorMod(guard.getUUID().getLeastSignificantBits(), WATCH_ONE_IN) == 0;
		return beat(level, guard, watch ? town.rampart() : town.beat(), walk, now);
	}

	/** {@code guard} is let go: their post is free for another. */
	private static void release(PathfinderMob guard) {
		Walk walk = WALKS.remove(guard);
		if (walk != null && walk.post != null) {
			Holder h = HELD.get(walk.post.at());
			if (h != null && h.who().equals(guard.getUUID())) {
				HELD.remove(walk.post.at());
			}
		}
	}

	/** An archer: MCA's archer trade. */
	private static boolean archer(PathfinderMob guard) {
		return guard instanceof Villager v
			&& BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath().equals("archer");
	}

	/** The post {@code guard} takes: an archer's spot on the wall, or one in three a gate or a door; null to walk the beat. */
	private static @Nullable Post post(ServerLevel level, PathfinderMob guard, Town town, long now, boolean alert) {
		// ((Andy's stealth pick b2) on alert, the gates and doors are held: every guard tries for one)
		List<Post> from = archer(guard) ? town.wall()
			: alert || Math.floorMod(guard.getUUID().getMostSignificantBits(), STANDS_ONE_IN) == 0 ? town.posts() : List.of();
		for (Post p : from) {
			Holder by = HELD.get(p.at());
			// (a wall archer posted there already keeps it: WallArchers)
			boolean manned = !Workers.near(level, new AABB(p.at()).inflate(2.0), w -> w.isAlive() && w.mob() != guard
				&& (w.role() == Folk.ARCHER || w.role() == Folk.GUARD && (by == null || !by.who().equals(w.mob().getUUID())))).isEmpty();
			if ((by == null || by.who().equals(guard.getUUID()) || now - by.seen() > HELD_FOR) && !manned) {
				HELD.put(p.at(), new Holder(guard.getUUID(), now));
				return p;
			}
		}
		return null;
	}

	/** At their post: back to it if strayed, else stood on it facing out. */
	private static boolean keep(ServerLevel level, PathfinderMob guard, Walk walk, long now) {
		Post p = walk.post;
		HELD.put(p.at(), new Holder(guard.getUUID(), now));
		Vec3 at = Vec3.atBottomCenterOf(p.at());
		if (guard.position().distanceToSqr(at) > POST_LEASH * POST_LEASH) {
			if (walk.since == 0L) {
				walk.since = now;
			}
			if (now - walk.since > GIVE_UP) {
				// (no way up to it: given up, and back to walking the beat)
				HELD.remove(p.at());
				walk.post = null;
				walk.since = 0L;
				return true;
			}
			ask(guard, walk, at, now);
			return true;
		}
		walk.since = 0L;
		guard.getNavigation().stop();
		Vec3 out = at.add(p.out().scale(8.0));
		guard.getLookControl().setLookAt(out.x, guard.getEyeY(), out.z, 10.0F, 30.0F);
		guard.setYBodyRot(guard.getYHeadRot());
		return true;
	}

	/** On the beat: to the next stop; there, a stand and a look about (Pondering's scan), then on. */
	private static boolean beat(ServerLevel level, PathfinderMob guard, List<BlockPos> stops, Walk walk, long now) {
		if (stops.isEmpty()) {
			return false;
		}
		PathfinderMob lead = TownAlert.on(level, walk.realm) ? lead(guard, walk) : null;
		if (lead != null) {
			// (Andy's stealth pick b2) on alert they walk the beat in pairs: this one keeps by its partner
			Walk theirs = WALKS.get(lead);
			walk.stop = theirs.stop;
			walk.since = theirs.since;
			walk.standUntil = theirs.standUntil;
			if (guard.distanceToSqr(lead) > PAIR_NEAR * PAIR_NEAR) {
				ask(guard, walk, lead.position(), now);
			} else {
				guard.getNavigation().stop();
				guard.getLookControl().setLookAt(guard.getX() - lead.getLookAngle().x * 4.0, guard.getEyeY(), guard.getZ() - lead.getLookAngle().z * 4.0);
			}
			return true;
		}
		if (walk.stop < 0 || walk.stop >= stops.size()) {
			// (from the stop nearest them)
			int best = 0;
			for (int i = 1; i < stops.size(); i++) {
				if (stops.get(i).distSqr(guard.blockPosition()) < stops.get(best).distSqr(guard.blockPosition())) {
					best = i;
				}
			}
			walk.stop = best;
			walk.since = now;
		}
		BlockPos stop = stops.get(walk.stop);
		Vec3 at = Vec3.atBottomCenterOf(stop);
		if (walk.standUntil >= 0) {
			if (now < walk.standUntil) {
				guard.getNavigation().stop();
				return true;
			}
			next(walk, stops.size(), now);
			return true;
		}
		if (guard.position().distanceToSqr(at) <= THERE * THERE) {
			// (there: a stand and a look about, Pondering's scan; a plain stand if they can't just now)
			guard.getNavigation().stop();
			Pondering.scanNow(level, guard);
			walk.standUntil = now + STAND + guard.getRandom().nextInt(STAND_MORE);
			return true;
		}
		if (now - walk.since > GIVE_UP) {
			next(walk, stops.size(), now);
			return true;
		}
		ask(guard, walk, at, now);
		return true;
	}

	/**
	 * On alert, the beat's guards of a town pair off (by the order of their ids, the first of each pair leading): the one
	 * {@code guard} keeps by, or null if it leads or walks alone.
	 */
	private static @Nullable PathfinderMob lead(PathfinderMob guard, Walk walk) {
		List<PathfinderMob> on = new ArrayList<>();
		for (Map.Entry<PathfinderMob, Walk> e : WALKS.entrySet()) {
			PathfinderMob g = e.getKey();
			if (e.getValue().realm == walk.realm && e.getValue().post == null && g.isAlive() && g.level() == guard.level()) {
				on.add(g);
			}
		}
		on.sort((x, y) -> x.getUUID().compareTo(y.getUUID()));
		int i = on.indexOf(guard);
		if (i <= 0 || i % 2 == 0) {
			return null;
		}
		PathfinderMob lead = on.get(i - 1);
		return lead.distanceToSqr(guard) <= PAIR_FAR * PAIR_FAR ? lead : null;
	}

	private static void next(Walk walk, int stops, long now) {
		walk.stop = (walk.stop + 1) % stops;
		walk.since = now;
		walk.standUntil = -1L;
		walk.nextAsk = 0L;
	}

	/** Walks {@code guard} toward {@code at}, asking the way no oftener than {@link #ASK_EVERY}. */
	private static void ask(PathfinderMob guard, Walk walk, Vec3 at, long now) {
		if (now < walk.nextAsk && !guard.getNavigation().isDone() || !guard.onGround() && !guard.isInLiquid()) {
			return;
		}
		walk.nextAsk = now + ASK_EVERY;
		guard.getNavigation().moveTo(at.x, at.y, at.z, PACE);
		Path path = guard.getNavigation().getPath();
		if (path == null) {
			walk.nextAsk = now + ASK_EVERY * 4;
		}
	}

	// ---- a town's beat and posts ------------------------------------------------------------------------------------

	private static Town town(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		Town town = TOWNS.get(f.id());
		if (town != null && now - town.at() < LOOK_AGAIN) {
			return town;
		}
		BlockPos bell = f.seat();
		List<BlockPos> beat = new ArrayList<>();
		List<Post> posts = new ArrayList<>();
		List<Post> wall = new ArrayList<>();
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep != null) {
			BlockPos gate = ground(level, keep.gate());
			Vec3 out = Vec3.atCenterOf(keep.gate()).subtract(Vec3.atCenterOf(keep.hall())).multiply(1, 0, 1);
			out = out.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : out.normalize();
			if (gate != null) {
				beat.add(gate);
				// (stood just outside the gate, facing away from the keep)
				BlockPos outside = ground(level, BlockPos.containing(Vec3.atCenterOf(keep.gate()).add(out.scale(2.0))));
				if (outside != null) {
					posts.add(new Post(outside, out));
				}
			}
			BlockPos stairs = null;
			for (BlockPos p : keep.posts()) {
				Vec3 away = Vec3.atCenterOf(p).subtract(Vec3.atCenterOf(keep.hall())).multiply(1, 0, 1);
				away = away.lengthSqr() < 0.01 ? out : away.normalize();
				if (Loaded.made(level, p)) {
					wall.add(new Post(p, away));
				}
				if (stairs == null) {
					stairs = stairsBy(level, p);
				}
			}
			beat.add(bell);
			if (stairs != null) {
				beat.add(stairs);
			}
			BlockPos hall = ground(level, keep.hall());
			if (hall != null) {
				beat.add(hall);
			}
		} else {
			beat.add(bell);
			for (int i = 0; i < 3; i++) {
				double angle = Math.PI * 2.0 * i / 3.0 + (f.id() % 7);
				BlockPos edge = Grounded.skyGround(level, bell.offset((int)(Math.cos(angle) * EDGE), 0, (int)(Math.sin(angle) * EDGE)));
				if (edge != null) {
					beat.add(edge);
				}
			}
		}
		posts.addAll(doors(level, bell));
		List<BlockPos> rampart = new ArrayList<>();
		CityWalls.Wall city = CityGates.wall(level, f);
		if (city != null) {
			// (a walled city: a guard in each gate's guard room, first of the posts, facing out; the watch's round of the walk)
			List<Post> rooms = new ArrayList<>();
			for (int g = 0; g < city.plan.gateCount(); g++) {
				int[] p = city.plan.guardRoom(g);
				int k = city.plan.gateOut(g);
				rooms.add(new Post(new BlockPos(p[0], p[1], p[2]), new Vec3(CityWallPlan.DX[k], 0, CityWallPlan.DZ[k])));
			}
			posts.addAll(0, rooms);
			for (int[] p : city.plan.rampart()) {
				rampart.add(new BlockPos(p[0], p[1], p[2]));
			}
		}
		town = new Town(List.copyOf(beat), List.copyOf(posts), List.copyOf(wall), List.copyOf(rampart), now);
		TOWNS.put(f.id(), town);
		return town;
	}

	/** Standing room at or just by {@code p}, on the ground; null if none (or not loaded). */
	private static @Nullable BlockPos ground(ServerLevel level, BlockPos p) {
		if (!Loaded.made(level, p)) {
			return null;
		}
		for (int dy = 0; dy >= -4; dy--) {
			BlockPos q = p.offset(0, dy, 0);
			if (stand(level, q)) {
				return q;
			}
		}
		return Construction.standable(level, p, 2);
	}

	private static boolean stand(ServerLevel level, BlockPos q) {
		return level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
			&& level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP);
	}

	/** The foot of the stairs up to wall post {@code post}: the lowest stair within a few blocks below and round it; null if none. */
	private static @Nullable BlockPos stairsBy(ServerLevel level, BlockPos post) {
		BlockPos min = post.offset(-6, -10, -6), max = post.offset(6, 0, 6);
		if (!Loaded.made(level, min, max)) {
			return null;
		}
		BlockPos low = null;
		for (BlockPos p : BlockPos.betweenClosed(min, max)) {
			if (level.getBlockState(p).is(BlockTags.STAIRS) && (low == null || p.getY() < low.getY()) && stand(level, p.above())) {
				low = p.immutable();
			}
		}
		if (low == null) {
			return null;
		}
		// (at the foot of it, not on it)
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos q = low.relative(d);
			if (stand(level, q)) {
				return q;
			}
		}
		return low.above();
	}

	/** Doors about the bell, each with a spot just outside it (under the sky) and the way out it faces. */
	private static List<Post> doors(ServerLevel level, BlockPos bell) {
		List<Post> out = new ArrayList<>();
		BlockPos min = bell.offset(-DOORS, -4, -DOORS), max = bell.offset(DOORS, 4, DOORS);
		if (!Loaded.made(level, min, max)) {
			return out;
		}
		for (BlockPos p : BlockPos.betweenClosed(min, max)) {
			BlockState st = level.getBlockState(p);
			if (!(st.getBlock() instanceof DoorBlock) || st.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER || !st.is(BlockTags.WOODEN_DOORS)) {
				continue;
			}
			Direction facing = st.getValue(DoorBlock.FACING);
			for (Direction d : new Direction[] {facing, facing.getOpposite()}) {
				BlockPos q = p.relative(d);
				if (stand(level, q) && level.canSeeSky(q.above()) && !level.canSeeSky(p.relative(d.getOpposite()).above())) {
					// (the side under the open sky is outside; the side under a roof, in)
					out.add(new Post(q.immutable(), new Vec3(d.getStepX(), 0, d.getStepZ())));
					break;
				}
			}
			if (out.size() >= 6) {
				break;
			}
		}
		return out;
	}
}
