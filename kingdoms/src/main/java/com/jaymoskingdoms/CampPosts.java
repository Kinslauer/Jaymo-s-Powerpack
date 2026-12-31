package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-18, held in a camp's chains): "they should also have more posts and patrols and raids there are way too many
 * people in the camp proper". His picks for a barbarian camp ({@link Camps#BARBARIAN}), all on the suggestions:
 * <ul>
 * <li><b>Watch posts</b> (p1, p4): a new camp starts with one ({@link #firstPost}) and its builders add up to
 * {@link CampBuildings#MAX_WATCH_POSTS}. Each has one lookout on it day and night, the band taking it in half-day shifts
 * ({@link #SHIFT}, changing at dawn and dusk): he walks to its foot, climbs, and stands on the trapdoor inside the railing,
 * looking out all round.</li>
 * <li><b>The gate</b> (p2): one of the band stands by the skull gate by day, two at night.</li>
 * <li><b>Pickets</b> (p3, p4): a lean-to with a small fire {@link #PICKET_MIN} to {@link #PICKET_MIN} + {@link #PICKET_MORE}
 * blocks out, on the side facing the nearest road or realm; its builders put up one once the band is
 * {@link #FIRST_PICKET_BAND} strong and a second at {@link #SECOND_PICKET_BAND}. Two keep each; at night one sleeps under the
 * lean-to while the other watches.</li>
 * <li><b>The palisade walk</b> (t1): by day a pair walks round the outside of the palisade, swapped every {@link #WALL_SWAP}
 * ticks (a few hours).</li>
 * <li><b>What a post does</b> (p5): it watches with the same eyes guards have ({@link GuardWatch}). On a stranger it shouts, and
 * a lookout blows the horn ({@link SpottedWord}, {@link CampAlarm}; never for the camp's own captive). At night now and then a
 * lookout, a gate guard or a picket's watcher dozes off ({@link #dozing}), sees nothing and goes for no one, so you can slip by.</li>
 * <li><b>Who's in camp</b> (c1, c2): the posts draw on the band (its raiders, not the chief, the keeper of the chains, the
 * builders or anyone busy with a captive), leaving about a third of it in camp by day and at least half at night, when
 * the palisade walk ends and most sleep. The watch posts come first, then the gate, the pickets and the walk.</li>
 * </ul>
 * The wider patrols are {@link CampPatrols}'. Who stands where is not saved: after a restart the posts are handed out again,
 * and anyone left standing on a watch post is kept on it or sent down.
 */
public final class CampPosts {
	/** The watch post's and the picket's growth entries. */
	static final String WATCH_POST = "camp_watch_post", PICKET = "camp_picket";
	static final int MOST_PICKETS = 2;
	/** Looked over this often (ticks): who stands where, and who's sent to which post. */
	static final int EVERY = 10, ASSIGN_EVERY = 100;
	/** A camp keeps its posts only with a player this near its fire (blocks); its band is those of it this near. */
	static final double PLAYER_NEAR = 160.0, BAND = 160.0;
	/** A shift at a post (ticks): half a day, changing at dawn and dusk; the palisade pair is swapped this often. */
	static final long SHIFT = 12000L, WALL_SWAP = 3000L;
	/** Night (time of day): from dusk to dawn. */
	static final long NIGHT_FROM = 12000L;
	/** The palisade walk: this far out past the wall (blocks), this many points round. */
	static final int WALL_OUT = 4, WALL_POINTS = 12;
	/** Close enough to a spot, to a point of the walk, to a watch post's foot to climb it (blocks); the walker's partner keeps this near. */
	static final double ARRIVE = 1.5, AT_POINT = 2.5, CLIMB_FROM = 2.2, PARTNER = 3.0;
	/** A walk this long (blocks) is taken a leg at a time. */
	static final double LEG = 20.0;
	/** Pickets: this far out from the fire (blocks), tries at a site, how much the ground may rise and fall under one. */
	static final int PICKET_MIN = 40, PICKET_MORE = 30, PICKET_TRIES = 16, PICKET_SPREAD = 2;
	/** A road this near the camp (blocks), or a realm this near, is what its pickets face; how far round they may stand from it (radians). */
	static final double ROAD_REACH = 400.0, REALM_REACH = 2000.0, PICKET_ARC = 0.6;
	/** The band that earns a first picket, and a second. */
	static final int FIRST_PICKET_BAND = 6, SECOND_PICKET_BAND = 9;
	/** Dozing on watch at night: the chance each assign look ({@link #ASSIGN_EVERY}), and for how long (ticks). */
	static final float DOZE_CHANCE = 0.02F;
	static final int DOZE_LEAST = 600, DOZE_MORE = 900;
	/** A lookout turns to look somewhere new this often (ticks, at least and up to this much more), this far out (blocks). */
	static final int LOOK_LEAST = 60, LOOK_MORE = 80;
	static final double LOOK_OUT = 16.0;
	/** Their walking pace (a villager's brain). */
	static final float PACE = 0.55F;
	/** How far their words carry (blocks), and lines per kind (lang part {@code camp-posts.json}). */
	static final double SPEECH = 24.0;
	static final int LINES = 3;

	/** What a post is. */
	/** (c1) A wary camp's second man at a watch post's foot keeps a gate slot from this number up. */
	static final int WARY_FOOT = 10;

	enum Duty {
		LOOKOUT, GATE, PICKET, WALL
	}

	/** A place to keep: what, which one of its kind, where to stand (and a watch post's foot), and which way to look. */
	private record Slot(Duty duty, int slot, BlockPos stand, @Nullable BlockPos foot, Vec3 face) {
		String key() {
			return this.duty + "/" + this.slot;
		}
	}

	/** One of the band at a post: their place, the shift they took it on, and how they're doing there. */
	private static final class Post {
		final int camp;
		final long shift;
		Slot place;
		boolean up, asleep, arrived;
		long dozeUntil, nextLook;
		int point;

		Post(int camp, Slot place, long shift) {
			this.camp = camp;
			this.place = place;
			this.shift = shift;
		}
	}

	/** Everyone at a post just now. Not saved. */
	private static final Map<Mob, Post> ON = new IdentityHashMap<>();
	/** Camp → one of its band → the last shift they stood (so the night watch is those who rested by day). */
	private static final Map<Integer, Map<UUID, Long>> SERVED = new HashMap<>();

	private CampPosts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CampPosts::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ON.clear();
			SERVED.clear();
		});
	}

	// ---- asked by the rest -------------------------------------------------------------------------------------------

	/** {@code m} is at one of a camp's posts (left be by the fire, the night, the rounds, the chores). */
	static boolean busy(Mob m) {
		return ON.containsKey(m);
	}

	/** {@code m} is at a post or out on a patrol ({@link CampPatrols}): not to be called on at camp. */
	static boolean away(Mob m) {
		return ON.containsKey(m) || CampPatrols.out(m) || CampRaiders.leaving(m) || CampOutings.out(m);
	}

	/** {@code m} keeps a post that watches: a lookout, the gate, a picket, the palisade walk. */
	public static boolean posted(Mob m) {
		return ON.containsKey(m);
	}

	/** {@code m} is a lookout on a watch post. */
	static boolean lookout(Mob m) {
		Post p = ON.get(m);
		return p != null && p.place.duty() == Duty.LOOKOUT;
	}

	/** {@code e} has dozed off at its post: it sees nothing and goes for no one till it wakes. */
	public static boolean dozing(LivingEntity e) {
		Post p = e instanceof Mob m ? ON.get(m) : null;
		return p != null && p.asleep;
	}

	/**
	 * One of camp {@code camp}'s band who can keep a post: a raider (folk or MCA villager) of it, grown, up and about. Its chief,
	 * builders and other workers are never; whether they're free just now is {@link #free}.
	 */
	static boolean bandMember(Mob m, int camp) {
		return m.isAlive() && !m.isRemoved() && !m.isBaby() && !m.isNoAi() && m instanceof Worker w && w.factionId() == camp && w.role() == Folk.BARBARIAN
			&& !Downed.isDowned(m) && !Captives.bound(m) && Temperaments.humanoid(m);
	}

	/** Free to be sent to a post: not out, not at a fight, not the keeper of the chains, nor at the camp's doings with its captives. */
	private static boolean free(Mob m, Faction f) {
		return !ON.containsKey(m) && !m.isPassenger() && m.getTarget() == null && Comrades.target(m) == null && !HuntingParties.out(m)
			&& !CampPatrols.out(m) && !CampRaiders.leaving(m) && !CampOutings.out(m) && !CampChase.tracking(m) && !m.hasAttached(CampNights.KEEPER) && !CampNights.claimed(m) && !CaptorRounds.busy(m)
			&& !CaptiveOutings.busy(m) && !CampSuppers.eating(m) && !Comrades.busy(m) && !(f.leader().isPresent() && f.leader().get().equals(m.getUUID()));
	}

	/** A plain barbarian camp, standing, whose posts are kept. */
	static boolean kept(MinecraftServer server, int camp) {
		Faction f = Factions.get(server, camp);
		Camps.CampData data = Camps.data(server, camp);
		return f != null && !f.fallen() && data != null && data.clearedAt() < 0 && Camps.BARBARIAN.equals(data.kind()) && !IllagerSites.is(server, camp)
			&& !BanditCamps.is(server, camp);
	}

	// ---- the first watch post ---------------------------------------------------------------------------------------

	/**
	 * (Andy's pick p4) A new barbarian camp's first watch post, inside its palisade by the gate, its ladder toward the fire;
	 * kept as one of the camp's buildings so its builders add the rest up to the most.
	 */
	static void firstPost(ServerLevel level, Faction camp, BlockPos fire, Direction gate, boolean laidOut) {
		CampBuildings.Placer frame = new CampBuildings.Placer(fire, gate, 0);
		// (a camp on the open builds' layout: just inside its gate, on the stores' side, clear of its pieces: CampLayouts)
		CampBuildings.Placer post = new CampBuildings.Placer(laidOut ? frame.at(CampLayouts.FIRST_POST_X, 0, CampLayouts.FIRST_POST_Z) : frame.at(-8, 0, -7),
			gate.getOpposite(), 3);
		Blueprint bp = CampBuildings.watchPost(level, camp);
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (Blueprint.Placement p : bp.blocks()) {
			BlockPos at = post.at(p.offset());
			minX = Math.min(minX, at.getX());
			minZ = Math.min(minZ, at.getZ());
			maxX = Math.max(maxX, at.getX());
			maxZ = Math.max(maxZ, at.getZ());
		}
		// (clear above its footprint first: the camp's ground is levelled already)
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = 0; y < bp.height() + 2; y++) {
					level.setBlock(new BlockPos(x, fire.getY() + y, z), Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
				}
			}
		}
		CampBuildings.place(level, bp, post);
		BlockPos min = new BlockPos(minX, fire.getY(), minZ), max = new BlockPos(maxX, fire.getY() + bp.height() - 1, maxZ);
		Works.update(level.getServer(), camp.id(), s -> {
			List<Works.Built> built = new ArrayList<>(s.built());
			built.add(new Works.Built(WATCH_POST, min, max, Optional.of(Planner.facing(gate.getOpposite())), 0L, 0L, level.getGameTime()));
			return s.withBuilt(built);
		});
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (t % ASSIGN_EVERY == 0) {
			for (Map.Entry<String, Camps.CampData> e : Camps.all(server).entrySet()) {
				int camp;
				try {
					camp = Integer.parseInt(e.getKey());
				} catch (NumberFormatException ex) {
					continue;
				}
				BlockPos fire = e.getValue().center();
				boolean near = level.isPositionEntityTicking(fire)
					&& level.getNearestPlayer(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, PLAYER_NEAR, false) != null;
				if (!near || !kept(server, camp)) {
					standDown(level, camp);
					continue;
				}
				Faction f = Factions.get(server, camp);
				if (f != null) {
					assign(level, f, e.getValue(), now);
					pickets(level, f, e.getValue());
				}
			}
		}
		for (Map.Entry<Mob, Post> e : new ArrayList<>(ON.entrySet())) {
			step(level, e.getKey(), e.getValue(), now);
		}
	}

	// ---- who goes where ------------------------------------------------------------------------------------------------

	private static void assign(ServerLevel level, Faction f, Camps.CampData data, long now) {
		long clock = level.getOverworldClockTime();
		boolean night = clock % 24000L >= NIGHT_FROM;
		long shift = clock / SHIFT, turn = clock / WALL_SWAP;
		BlockPos fire = data.center();
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(BAND), m -> bandMember(m, f.id()));
		List<Slot> slots = slots(level, f, data, night);
		Map<String, Slot> wanted = new HashMap<>();
		for (Slot s : slots) {
			wanted.put(s.key(), s);
		}
		// those whose shift is over, whose post is gone, or who are down or gone
		Set<String> filled = new HashSet<>();
		int on = 0;
		for (Map.Entry<Mob, Post> e : new ArrayList<>(ON.entrySet())) {
			Post p = e.getValue();
			if (p.camp != f.id()) {
				continue;
			}
			Mob m = e.getKey();
			Slot still = wanted.get(p.place.key());
			long due = p.place.duty() == Duty.WALL ? turn : shift;
			if (!bandMember(m, f.id()) || m.level() != level || still == null || p.shift != due || HuntingParties.out(m) || CampPatrols.out(m)
				|| CampRaiders.leaving(m) || CampOutings.out(m)) {
				release(level, m, p);
				continue;
			}
			// (its spot may have moved a little: the ground under it, the post's foot)
			p.place = still;
			filled.add(still.key());
			on++;
		}
		// anyone of the band left on a watch post's top after a restart: kept on it, or sent down
		for (Slot s : slots) {
			if (s.duty() != Duty.LOOKOUT) {
				continue;
			}
			for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(s.stand()).inflate(0.6, 1.0, 0.6), m -> bandMember(m, f.id()) && !ON.containsKey(m))) {
				if (!filled.contains(s.key())) {
					Post p = new Post(f.id(), s, shift);
					p.up = true;
					ON.put(m, p);
					filled.add(s.key());
					on++;
				} else if (s.foot() != null) {
					down(level, m, s.foot());
				}
			}
		}
		int least = night ? (band.size() + 1) / 2 : (band.size() + 2) / 3;
		int most = Math.max(0, band.size() - least);
		List<Mob> free = new ArrayList<>();
		for (Mob m : band) {
			if (free(m, f)) {
				free.add(m);
			}
		}
		Map<UUID, Long> served = SERVED.computeIfAbsent(f.id(), k -> new HashMap<>());
		for (Slot s : slots) {
			if (on >= most || free.isEmpty()) {
				break;
			}
			if (filled.contains(s.key())) {
				continue;
			}
			long due = s.duty() == Duty.WALL ? turn : shift;
			// those who rested last shift (and haven't stood this one: the walk's pair is swapped) first, then the nearest
			Mob pick = free.stream().min(Comparator.<Mob>comparingInt(m -> served.getOrDefault(m.getUUID(), Long.MIN_VALUE) >= shift - 1 ? 1 : 0)
				.thenComparingDouble(m -> m.distanceToSqr(Vec3.atBottomCenterOf(s.stand())))).orElse(null);
			if (pick == null) {
				break;
			}
			free.remove(pick);
			ON.put(pick, new Post(f.id(), s, due));
			served.put(pick.getUUID(), shift);
			filled.add(s.key());
			on++;
		}
		served.values().removeIf(last -> last < shift - 2);
	}

	/** Every post camp {@code f} keeps just now, the most wanted first: its watch posts, the gate, its pickets, the palisade walk. */
	private static List<Slot> slots(ServerLevel level, Faction f, Camps.CampData data, boolean night) {
		List<Slot> out = new ArrayList<>();
		BlockPos fire = data.center();
		// (Andy's camp raid pick c1) a camp that lost a captive in the last two days doubles its watch
		boolean wary = CampWatch.wary(level.getServer(), f.id());
		Works.Site works = Works.of(level.getServer(), f.id());
		List<Works.Built> posts = new ArrayList<>(), pickets = new ArrayList<>();
		for (Works.Built b : works.built()) {
			if (b.ruined() == 0L && WATCH_POST.equals(b.entry())) {
				posts.add(b);
			} else if (b.ruined() == 0L && PICKET.equals(b.entry())) {
				pickets.add(b);
			}
		}
		Comparator<Works.Built> order = Comparator.<Works.Built>comparingInt(b -> b.min().getX()).thenComparingInt(b -> b.min().getZ());
		posts.sort(order);
		pickets.sort(order);
		List<Slot> feet = new ArrayList<>();
		for (int i = 0; i < posts.size(); i++) {
			Slot s = lookoutSlot(level, posts.get(i), i, fire);
			if (s != null) {
				out.add(s);
				if (wary && s.foot() != null) {
					// (a second man at its foot, looking out the same way)
					feet.add(new Slot(Duty.GATE, WARY_FOOT + i, s.foot(), null, new Vec3(s.face().x, s.foot().getY() + 1.6, s.face().z)));
				}
			}
		}
		CampBuildings.Placer frame = new CampBuildings.Placer(fire, data.gate(), 0);
		int out1 = (CampLayouts.is(level.getServer(), f.id()) ? CampLayouts.WALL : CampBuildings.PALISADE_RADIUS) + 2;
		Vec3 outward = Vec3.atBottomCenterOf(fire.relative(data.gate(), 40));
		out.add(new Slot(Duty.GATE, 0, ground(level, frame.at(2, 0, -out1)), null, outward));
		if (night || wary) {
			out.add(new Slot(Duty.GATE, 1, ground(level, frame.at(-2, 0, -out1)), null, outward));
		}
		if (night && wary) {
			out.add(new Slot(Duty.GATE, 2, ground(level, frame.at(4, 0, -out1 - 1)), null, outward));
			out.add(new Slot(Duty.GATE, 3, ground(level, frame.at(-4, 0, -out1 - 1)), null, outward));
		}
		out.addAll(feet);
		List<Slot> seconds = new ArrayList<>();
		for (int i = 0; i < pickets.size(); i++) {
			Slot[] two = picketSlots(level, pickets.get(i), i, night);
			if (two != null) {
				out.add(two[0]);
				seconds.add(two[1]);
			}
		}
		out.addAll(seconds);
		if (!night || wary) {
			BlockPos first = wallPoint(level, fire, 0, f.id());
			out.add(new Slot(Duty.WALL, 0, first, null, Vec3.atBottomCenterOf(first)));
			out.add(new Slot(Duty.WALL, 1, first, null, Vec3.atBottomCenterOf(first)));
		}
		return out;
	}

	/** A standing watch post's lookout's place: on its trapdoor, its ladder's foot to climb from; null if it's not whole or not loaded. */
	private static @Nullable Slot lookoutSlot(ServerLevel level, Works.Built b, int i, BlockPos fire) {
		if (!Loaded.made(level, b.min(), b.max())) {
			return null;
		}
		for (int x = b.min().getX(); x <= b.max().getX(); x++) {
			for (int z = b.min().getZ(); z <= b.max().getZ(); z++) {
				BlockPos base = new BlockPos(x, b.min().getY(), z);
				BlockState ladder = level.getBlockState(base);
				if (!ladder.is(Blocks.LADDER)) {
					continue;
				}
				// (the lid it stands on: a post of the old design, with the ladder open at the top, has nowhere to stand)
				BlockPos lid = base.above(4);
				if (level.getBlockState(lid).getCollisionShape(level, lid).isEmpty()) {
					return null;
				}
				BlockPos foot = base.relative(ladder.getValue(LadderBlock.FACING));
				double dx = x - fire.getX(), dz = z - fire.getZ(), len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
				Vec3 face = new Vec3(x + 0.5 + dx / len * LOOK_OUT, base.getY() + 5.0, z + 0.5 + dz / len * LOOK_OUT);
				return new Slot(Duty.LOOKOUT, i, base.above(5), foot, face);
			}
		}
		return null;
	}

	/**
	 * A picket's two places, by its fire, looking out the way its open side faces (at night the second's is under the lean-to,
	 * to sleep); null if its fire isn't there or not loaded.
	 */
	private static Slot @Nullable [] picketSlots(ServerLevel level, Works.Built b, int i, boolean night) {
		if (!Loaded.made(level, b.min(), b.max())) {
			return null;
		}
		BlockPos flame = null;
		for (int x = b.min().getX(); x <= b.max().getX() && flame == null; x++) {
			for (int z = b.min().getZ(); z <= b.max().getZ(); z++) {
				BlockPos at = new BlockPos(x, b.min().getY(), z);
				if (level.getBlockState(at).is(Blocks.CAMPFIRE)) {
					flame = at;
					break;
				}
			}
		}
		if (flame == null) {
			return null;
		}
		double cx = (b.min().getX() + b.max().getX() + 1) / 2.0, cz = (b.min().getZ() + b.max().getZ() + 1) / 2.0;
		double ox = flame.getX() + 0.5 - cx, oz = flame.getZ() + 0.5 - cz, len = Math.max(0.5, Math.sqrt(ox * ox + oz * oz));
		ox /= len;
		oz /= len;
		Vec3 face = new Vec3(flame.getX() + 0.5 + ox * LOOK_OUT, flame.getY() + 1.0, flame.getZ() + 0.5 + oz * LOOK_OUT);
		// one each side of the fire, a step back toward the lean-to; at night the second sleeps under it
		BlockPos left = BlockPos.containing(flame.getX() + 0.5 - ox + oz * 1.5, flame.getY(), flame.getZ() + 0.5 - oz - ox * 1.5);
		BlockPos right = night ? BlockPos.containing(flame.getX() + 0.5 - ox * 3.0, flame.getY(), flame.getZ() + 0.5 - oz * 3.0)
			: BlockPos.containing(flame.getX() + 0.5 - ox - oz * 1.5, flame.getY(), flame.getZ() + 0.5 - oz + ox * 1.5);
		return new Slot[] {new Slot(Duty.PICKET, i * 2, ground(level, left), null, face), new Slot(Duty.PICKET, i * 2 + 1, night ? right : ground(level, right), null, face)};
	}

	/** Point {@code i} of the walk round the outside of the palisade. */
	private static BlockPos wallPoint(ServerLevel level, BlockPos fire, int i, int camp) {
		// (a camp on the open builds' layout walks round the whole of its square: CampLayouts#ring)
		double a = Math.PI * 2.0 * i / WALL_POINTS, r = CampLayouts.ring(level.getServer(), camp) + WALL_OUT;
		return ground(level, fire.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r)));
	}

	private static BlockPos ground(ServerLevel level, BlockPos at) {
		return Loaded.made(level, at) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at) : at;
	}

	// ---- at a post -----------------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Mob m, Post p, long now) {
		if (m.isRemoved() || !m.isAlive()) {
			ON.remove(m);
			return;
		}
		boolean night = level.getOverworldClockTime() % 24000L >= NIGHT_FROM;
		if (p.asleep && (now >= p.dozeUntil || !night && p.place.duty() == Duty.LOOKOUT || CampAlarm.alert(p.camp) || m.hurtTime > 0
			|| m.getLastHurtByMob() != null && m.tickCount - m.getLastHurtByMobTimestamp() < 40)) {
			wake(level, m, p, p.place.duty() != Duty.PICKET || p.place.slot() % 2 == 0 || !night);
		}
		if (m.getTarget() != null || Comrades.target(m) != null) {
			// in a fight: it's the fight's (a lookout fights from where he stands)
			return;
		}
		Slot s = p.place;
		switch (s.duty()) {
			case LOOKOUT -> {
				if (p.up && m.position().distanceToSqr(Vec3.atBottomCenterOf(s.stand())) > ARRIVE * ARRIVE) {
					p.up = false;
				}
				if (!p.up) {
					BlockPos foot = s.foot();
					if (foot == null) {
						return;
					}
					if (flat(m.position(), foot) <= CLIMB_FROM && Math.abs(m.getY() - foot.getY()) < 2.0) {
						climb(level, m, p);
					} else {
						walk(level, m, foot);
					}
					return;
				}
				if (p.asleep) {
					return;
				}
				lookAbout(level, m, p, now);
				if (night) {
					mayDoze(level, m, p, now);
				}
			}
			case GATE, PICKET -> {
				if (m.position().distanceToSqr(Vec3.atBottomCenterOf(s.stand())) > ARRIVE * ARRIVE && !p.asleep) {
					walk(level, m, s.stand());
					return;
				}
				if (!p.arrived) {
					p.arrived = true;
					if (s.duty() == Duty.GATE || s.slot() % 2 == 0) {
						say(level, m, "relieve");
					}
				}
				hold(m);
				if (p.asleep) {
					return;
				}
				if (s.duty() == Duty.PICKET && night && s.slot() % 2 == 1 && !CampAlarm.alert(p.camp)) {
					// the second at a picket sleeps under the lean-to by night
					GroundSeats.sitDown(m, s.face());
					CampNights.lay(m, CampNights.LIE);
					p.asleep = true;
					p.dozeUntil = Long.MAX_VALUE;
					return;
				}
				m.getLookControl().setLookAt(s.face().x, s.face().y, s.face().z);
				if (night) {
					mayDoze(level, m, p, now);
				}
			}
			case WALL -> walkWall(level, m, p);
		}
	}

	/** Up the ladder: onto the trapdoor inside the railing, facing out. */
	private static void climb(ServerLevel level, Mob m, Post p) {
		BlockPos stand = p.place.stand();
		Vec3 face = p.place.face();
		m.getNavigation().stop();
		if (m instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		float yaw = (float) (Math.toDegrees(Math.atan2(face.z - (stand.getZ() + 0.5), face.x - (stand.getX() + 0.5))) - 90.0);
		m.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, yaw, 0.0F);
		m.setYHeadRot(yaw);
		level.playSound(null, stand, SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 0.6F, 1.0F);
		p.up = true;
		if (!p.arrived) {
			p.arrived = true;
			say(level, m, "relieve");
		}
	}

	/** Down the ladder to its foot. */
	private static void down(ServerLevel level, Mob m, BlockPos foot) {
		m.getNavigation().stop();
		m.snapTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5, m.getYRot(), 0.0F);
		level.playSound(null, foot, SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 0.6F, 0.9F);
	}

	/** A lookout looks out all round now and then, mostly away from the camp. */
	private static void lookAbout(ServerLevel level, Mob m, Post p, long now) {
		Vec3 face = p.place.face();
		if (now >= p.nextLook) {
			RandomSource random = level.getRandom();
			p.nextLook = now + LOOK_LEAST + random.nextInt(LOOK_MORE + 1);
			Vec3 at = Vec3.atBottomCenterOf(p.place.stand());
			double out = Math.atan2(face.z - at.z, face.x - at.x) + (random.nextDouble() - 0.5) * Math.PI * 1.4;
			p.point = (int) Math.round(Math.toDegrees(out));
		}
		Vec3 at = Vec3.atBottomCenterOf(p.place.stand());
		double a = Math.toRadians(p.point);
		m.getLookControl().setLookAt(at.x + Math.cos(a) * LOOK_OUT, at.y + 1.0, at.z + Math.sin(a) * LOOK_OUT);
	}

	/** At night, now and then, one on watch nods off where they stand ({@link #dozing}). */
	private static void mayDoze(ServerLevel level, Mob m, Post p, long now) {
		if (p.asleep || level.getServer().getTickCount() % ASSIGN_EVERY != 0 || CampAlarm.alert(p.camp) || level.getRandom().nextFloat() >= DOZE_CHANCE) {
			return;
		}
		if (!GroundSeats.sitDown(m, p.place.face())) {
			return;
		}
		CampNights.lay(m, CampNights.DOZE);
		p.asleep = true;
		p.dozeUntil = now + DOZE_LEAST + level.getRandom().nextInt(DOZE_MORE + 1);
	}

	private static void wake(ServerLevel level, Mob m, Post p, boolean jolt) {
		m.removeAttached(CampNights.ASLEEP);
		GroundSeats.standUp(m);
		p.asleep = false;
		if (jolt) {
			say(level, m, "wake");
		}
		if (p.place.duty() == Duty.LOOKOUT && p.up) {
			// (back on his feet where he stood)
			BlockPos stand = p.place.stand();
			m.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, m.getYRot(), 0.0F);
		}
	}

	/** The pair round the palisade: the first walks from point to point, the second keeps by him. */
	private static void walkWall(ServerLevel level, Mob m, Post p) {
		Camps.CampData data = Camps.data(level.getServer(), p.camp);
		if (data == null) {
			return;
		}
		if (p.place.slot() == 1) {
			Mob lead = null;
			for (Map.Entry<Mob, Post> e : ON.entrySet()) {
				if (e.getValue().camp == p.camp && e.getValue().place.duty() == Duty.WALL && e.getValue().place.slot() == 0) {
					lead = e.getKey();
					break;
				}
			}
			if (lead != null && m.distanceTo(lead) > PARTNER) {
				walk(level, m, lead.blockPosition());
			} else if (lead == null) {
				walk(level, m, wallPoint(level, data.center(), p.point, p.camp));
			}
			return;
		}
		BlockPos to = wallPoint(level, data.center(), p.point, p.camp);
		if (m.position().distanceToSqr(Vec3.atBottomCenterOf(to)) <= AT_POINT * AT_POINT) {
			p.point = (p.point + 1) % WALL_POINTS;
			to = wallPoint(level, data.center(), p.point, p.camp);
		}
		walk(level, m, to);
	}

	/** Off the post: down from a watch post, up from sleep, left to the camp's ways. */
	private static void release(ServerLevel level, Mob m, Post p) {
		ON.remove(m);
		if (p.asleep || m.hasAttached(CampNights.ASLEEP)) {
			m.removeAttached(CampNights.ASLEEP);
			GroundSeats.standUp(m);
		}
		if (p.place.duty() == Duty.LOOKOUT && p.place.foot() != null && m.isAlive()
			&& m.position().distanceToSqr(Vec3.atBottomCenterOf(p.place.stand())) <= ARRIVE * ARRIVE * 4.0) {
			down(level, m, p.place.foot());
		}
		m.getNavigation().stop();
		if (m instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	/** Every post of {@code camp} let go (no player near it, or it's gone). */
	private static void standDown(ServerLevel level, int camp) {
		for (Map.Entry<Mob, Post> e : new ArrayList<>(ON.entrySet())) {
			if (e.getValue().camp == camp) {
				release(level, e.getKey(), e.getValue());
			}
		}
	}

	// ---- walking ---------------------------------------------------------------------------------------------------------

	/** Toward {@code to}, a leg at a time if it's far. */
	private static void walk(ServerLevel level, Mob m, BlockPos to) {
		BlockPos goal = to;
		if (flat(m.position(), to) > LEG) {
			Vec3 way = Vec3.atBottomCenterOf(to).subtract(m.position());
			goal = ground(level, BlockPos.containing(m.position().add(new Vec3(way.x, 0.0, way.z).normalize().scale(LEG))));
		}
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, goal, PACE, 0);
		} else if (m.getNavigation().isDone()) {
			m.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		}
	}

	/** Stands where they are (a villager's brain would stroll off). */
	private static void hold(Mob m) {
		m.getNavigation().stop();
		if (m instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	private static double flat(Vec3 a, BlockPos b) {
		double dx = a.x - (b.getX() + 0.5), dz = a.z - (b.getZ() + 0.5);
		return Math.sqrt(dx * dx + dz * dz);
	}

	// ---- pickets -------------------------------------------------------------------------------------------------------

	/**
	 * (Andy's picks p3, p4) Camp {@code f}'s builders put up a picket once its band has grown for one and they've nothing else
	 * under way: on the side facing the nearest road or realm, {@link #PICKET_MIN} to {@link #PICKET_MIN} +
	 * {@link #PICKET_MORE} blocks out, its open side and fire facing out.
	 */
	private static void pickets(ServerLevel level, Faction f, Camps.CampData data) {
		MinecraftServer server = level.getServer();
		Works.Site works = Works.of(server, f.id());
		if (!works.projects().isEmpty()) {
			return;
		}
		int have = works.count(PICKET);
		int band = f.holdings().count(Folk.BARBARIAN);
		int earned = band >= SECOND_PICKET_BAND ? 2 : band >= FIRST_PICKET_BAND ? 1 : 0;
		if (have >= Math.min(MOST_PICKETS, earned)) {
			return;
		}
		BlockPos fire = data.center();
		double toward = toward(server, fire, data.gate());
		RandomSource random = level.getRandom();
		Blueprint bp = CampBuildings.picket(level, f);
		for (int i = 0; i < PICKET_TRIES; i++) {
			// the first straight that way, a second off to one side of it
			double a = toward + (have == 0 ? 0.0 : (random.nextBoolean() ? 1 : -1) * PICKET_ARC) + (random.nextDouble() - 0.5) * PICKET_ARC * 0.5;
			double r = PICKET_MIN + random.nextInt(PICKET_MORE + 1);
			BlockPos center = fire.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
			Direction out = Direction.getApproximateNearest(center.getX() - fire.getX(), 0, center.getZ() - fire.getZ());
			Rotation rotation = Planner.facing(out);
			int[] size = Planner.turned(bp, rotation);
			BlockPos corner = center.offset(-size[0] / 2, 0, -size[1] / 2);
			Integer floor = siteFloor(level, corner, size[0], size[1]);
			if (floor == null || tooNear(works, corner, size)) {
				continue;
			}
			Planner.startAt(level, f, PICKET, corner.atY(floor), rotation);
			return;
		}
	}

	/** The way its pickets face, as an angle round the fire: the nearest road within reach, else the nearest realm, else its gate. */
	private static double toward(MinecraftServer server, BlockPos fire, Direction gate) {
		double best = ROAD_REACH * ROAD_REACH;
		BlockPos at = null;
		for (Roads.Road road : Roads.network(server).roads()) {
			for (long p : road.points()) {
				double dx = BlockPos.getX(p) - fire.getX(), dz = BlockPos.getZ(p) - fire.getZ(), d = dx * dx + dz * dz;
				if (d < best) {
					best = d;
					at = BlockPos.of(p);
				}
			}
		}
		for (Faction realm : Factions.all(server)) {
			if (realm.fallen() || !realm.type().isRealm()) {
				continue;
			}
			double dx = realm.seat().getX() - fire.getX(), dz = realm.seat().getZ() - fire.getZ(), d = dx * dx + dz * dz;
			if (d < best && d <= REALM_REACH * REALM_REACH) {
				best = d;
				at = realm.seat();
			}
		}
		if (at == null || at.getX() == fire.getX() && at.getZ() == fire.getZ()) {
			return Math.atan2(gate.getStepZ(), gate.getStepX());
		}
		return Math.atan2(at.getZ() - fire.getZ(), at.getX() - fire.getX());
	}

	/** The floor for a picket's footprint, or null: made, dry, open ground (no settlement's), even enough. */
	private static @Nullable Integer siteFloor(ServerLevel level, BlockPos corner, int w, int d) {
		if (!Loaded.made(level, corner.getX(), corner.getZ(), corner.getX() + w - 1, corner.getZ() + d - 1)) {
			return null;
		}
		List<Integer> heights = new ArrayList<>();
		for (int x = 0; x < w; x++) {
			for (int z = 0; z < d; z++) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, corner.offset(x, 0, z));
				BlockState under = level.getBlockState(top.below());
				if (!under.getFluidState().isEmpty() || !level.getFluidState(top).isEmpty() || under.is(net.minecraft.tags.BlockTags.LOGS)
					|| under.is(net.minecraft.tags.BlockTags.LEAVES)) {
					return null;
				}
				heights.add(top.getY());
			}
		}
		heights.sort(Integer::compare);
		if (heights.getLast() - heights.getFirst() > PICKET_SPREAD || Theft.lawAt(level, corner) != null) {
			return null;
		}
		return heights.get(heights.size() / 2);
	}

	/** It would stand on or right by one of the camp's other buildings or works. */
	private static boolean tooNear(Works.Site works, BlockPos corner, int[] size) {
		int minX = corner.getX() - Planner.GAP, minZ = corner.getZ() - Planner.GAP, maxX = corner.getX() + size[0] + Planner.GAP,
			maxZ = corner.getZ() + size[1] + Planner.GAP;
		for (Works.Built b : works.built()) {
			if (b.max().getX() >= minX && b.min().getX() <= maxX && b.max().getZ() >= minZ && b.min().getZ() <= maxZ) {
				return true;
			}
		}
		return false;
	}

	// ---- words -----------------------------------------------------------------------------------------------------------

	static void say(ServerLevel level, @Nullable Mob m, String kind) {
		if (m != null) {
			Speech.say(level, m, Dialects.trShared(m, "speech.jaymoskingdoms.camp_posts." + kind + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW,
				SPEECH);
		}
	}

	/** (Andy's pick p5) {@code post} saw a stranger: it shouts, and a lookout blows the horn. */
	public static void spotted(ServerLevel level, Mob post, ServerPlayer player) {
		Speech.say(level, post, Dialects.trShared(post, "speech.jaymoskingdoms.camp_posts." + (lookout(post) ? "horn" : "spotted") + "."
			+ level.getRandom().nextInt(LINES)), Speech.RED, SPEECH * 1.5);
		if (lookout(post) && !CampAlarm.alert(ON.get(post).camp)) {
			CampAlarm.raise(level, post, player);
		}
	}
}
