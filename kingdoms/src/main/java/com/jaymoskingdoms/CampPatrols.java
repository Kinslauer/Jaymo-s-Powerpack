package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's camp posts picks t2-t4 (2026-12-18): a barbarian camp's wider patrols. Two or three times a day ({@link #SET_OUT}, the
 * last now and then left out) a party of {@link #PARTY_LEAST} to {@link #PARTY_MOST} of its band walks a loop
 * {@link #LOOP_MIN} to {@link #LOOP_MIN} + {@link #LOOP_MORE} blocks round the camp, by way of its pickets ({@link CampPosts}),
 * and comes home. It takes only those free, and leaves at least {@link #KEEP_HOME} of the band in camp.
 * <ul>
 * <li><b>Meeting you</b> (t3): it is what the camp is at that spot. Its own eyes and fights are the camp's (hostile to whoever
 * the camp is: {@link Barbarians#prey}); a lone player it sees who is the camp's prey it sets on all together, to take back
 * alive ({@link TakenAlive}); outlaws it spares and friends of the camp it leaves be.</li>
 * <li><b>Out of sight</b> (t4): with no player near any of them and the lead well out, it leaves the world where it stands
 * ({@link #GONE}, as {@link HuntingParties} do) and comes back on time where it left, to walk the rest of the way home.</li>
 * </ul>
 */
final class CampPatrols {
	/** Looked over this often (ticks). */
	static final int EVERY = 20;
	/** When in the day each patrol may set out (time of day, from), how long that chance stays open, and the chance of the third. */
	static final long[] SET_OUT = {1500L, 5500L, 9000L};
	static final long WINDOW = 1000L;
	static final float THIRD_CHANCE = 0.5F;
	/** A camp is only thought about with a player this near its fire (blocks). */
	static final double PLAYER_NEAR = 160.0;
	/** The party: at least and at most; and those always left home. */
	static final int PARTY_LEAST = 2, PARTY_MOST = 4, KEEP_HOME = 2;
	/** The loop: how far out (blocks), how many points round, close enough to one, a picket this near a point is walked by instead. */
	static final int LOOP_MIN = 60, LOOP_MORE = 60, LOOP_POINTS = 8;
	static final double ARRIVE = 4.0, PICKET_SNAP = 40.0;
	/** A walk this long (blocks) is taken a hop at a time; those further than this from the lead walk after them. */
	static final double HOP = 24.0, FOLLOW = 6.0;
	/** The longest a patrol is out in all (ticks), and how long each point of the loop is reckoned to take when gone unseen. */
	static final int LONGEST = 9000, LEG_TICKS = 500;
	/** Unseen: no player this near any of them (blocks), and the lead this far out. A lone player: seen this near, none other this near. */
	static final double UNSEEN = 48.0, OUT_FAR = 40.0, SPOT = 32.0, LONE = 24.0;
	/** Their pace (a villager's brain). */
	static final float PACE = 0.6F;
	static final double SPEECH = 24.0;
	static final int LINES = 3;

	private static final class Patrol {
		final int camp;
		final List<Mob> members = new ArrayList<>();
		final List<BlockPos> loop;
		int point;
		final long started;
		boolean spotted, home;

		Patrol(int camp, List<BlockPos> loop, int point, long started) {
			this.camp = camp;
			this.loop = loop;
			this.point = point;
			this.started = started;
		}

		@Nullable Mob lead() {
			return this.members.isEmpty() ? null : this.members.getFirst();
		}
	}

	/** A patrol gone on unseen: its camp, when it's back, where it left the world, its loop and the point it was making for, themselves. */
	record Gone(int camp, long back, BlockPos at, List<BlockPos> loop, int point, List<CompoundTag> bodies) {
		static final Codec<Gone> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Gone::camp),
				Codec.LONG.fieldOf("back").forGetter(Gone::back),
				BlockPos.CODEC.fieldOf("at").forGetter(Gone::at),
				BlockPos.CODEC.listOf().fieldOf("loop").forGetter(Gone::loop),
				Codec.INT.fieldOf("point").forGetter(Gone::point),
				CompoundTag.CODEC.listOf().fieldOf("bodies").forGetter(Gone::bodies))
			.apply(i, Gone::new));
	}

	/** On the overworld: camp id → its patrol gone on unseen. */
	static final AttachmentType<Map<String, Gone>> GONE = AttachmentRegistry.create(JaymosKingdoms.id("camp_patrols_gone"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Gone.CODEC)));

	private static final Map<Integer, Patrol> OUT = new HashMap<>();
	private static final Map<Mob, Patrol> MEMBERS = new WeakHashMap<>();
	/** Camp id → the last day and set-out it was thought about ({@code day * 4 + which}). */
	private static final Map<Integer, Long> DECIDED = new HashMap<>();

	private CampPatrols() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CampPatrols::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			OUT.clear();
			MEMBERS.clear();
			DECIDED.clear();
		});
	}

	/** {@code m} is out on a camp's patrol. */
	static boolean out(Mob m) {
		return MEMBERS.containsKey(m);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long clock = level.getOverworldClockTime();
		long dayTime = clock % 24000L, day = clock / 24000L;
		comeBack(level, now);
		for (Patrol p : new ArrayList<>(OUT.values())) {
			step(level, p, now);
		}
		int which = -1;
		for (int i = 0; i < SET_OUT.length; i++) {
			if (dayTime >= SET_OUT[i] && dayTime < SET_OUT[i] + WINDOW) {
				which = i;
			}
		}
		if (which < 0) {
			return;
		}
		Map<String, Gone> gone = level.getAttachedOrElse(GONE, Map.of());
		for (Map.Entry<String, Camps.CampData> e : Camps.all(server).entrySet()) {
			int camp;
			try {
				camp = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			long key = day * 4 + which;
			Long decided = DECIDED.get(camp);
			if (decided != null && decided == key || OUT.containsKey(camp) || gone.containsKey(e.getKey()) || !CampPosts.kept(server, camp)) {
				continue;
			}
			BlockPos fire = e.getValue().center();
			if (!level.isPositionEntityTicking(fire) || level.getNearestPlayer(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, PLAYER_NEAR, false) == null
				|| CampAlarm.alert(camp)) {
				continue;
			}
			DECIDED.put(camp, key);
			if (which < 2 || level.getRandom().nextFloat() < THIRD_CHANCE) {
				setOut(level, camp, fire, now);
			}
		}
	}

	// ---- setting out -------------------------------------------------------------------------------------------------

	private static void setOut(ServerLevel level, int camp, BlockPos fire, long now) {
		Faction f = Factions.get(level.getServer(), camp);
		if (f == null || f.fallen()) {
			return;
		}
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(CampPosts.BAND), m -> CampPosts.bandMember(m, camp));
		List<Mob> free = new ArrayList<>();
		for (Mob m : band) {
			if (HuntingParties.member(m, f) && !CampPosts.busy(m)) {
				free.add(m);
			}
		}
		RandomSource random = level.getRandom();
		int going = Math.min(PARTY_LEAST + random.nextInt(PARTY_MOST - PARTY_LEAST + 1), Math.min(free.size(), band.size() - KEEP_HOME));
		if (going < PARTY_LEAST) {
			return;
		}
		free.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(Vec3.atBottomCenterOf(fire))));
		List<BlockPos> loop = loop(level, f, fire, random);
		Patrol p = new Patrol(camp, loop, 0, now);
		for (int i = 0; i < going; i++) {
			p.members.add(free.get(i));
			MEMBERS.put(free.get(i), p);
		}
		OUT.put(camp, p);
		say(level, p.lead(), "out");
	}

	/** The loop round the camp: {@link #LOOP_POINTS} points at one distance, a picket standing for the point nearest it. */
	private static List<BlockPos> loop(ServerLevel level, Faction f, BlockPos fire, RandomSource random) {
		double r = LOOP_MIN + random.nextInt(LOOP_MORE + 1), start = random.nextDouble() * Math.PI * 2.0;
		int turn = random.nextBoolean() ? 1 : -1;
		List<BlockPos> pickets = new ArrayList<>();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (CampPosts.PICKET.equals(b.entry()) && b.ruined() == 0L) {
				pickets.add(new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2));
			}
		}
		List<BlockPos> out = new ArrayList<>();
		for (int i = 0; i < LOOP_POINTS; i++) {
			double a = start + turn * Math.PI * 2.0 * i / LOOP_POINTS;
			BlockPos at = fire.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
			BlockPos near = null;
			for (BlockPos k : pickets) {
				if (flat(Vec3.atBottomCenterOf(k), at) <= PICKET_SNAP && (near == null || k.distSqr(at) < near.distSqr(at))) {
					near = k;
				}
			}
			if (near != null) {
				pickets.remove(near);
				at = near;
			}
			out.add(at);
		}
		// (any picket no point came near is walked by on the way out)
		out.addAll(0, pickets);
		return List.copyOf(out);
	}

	// ---- out ---------------------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Patrol p, long now) {
		p.members.removeIf(m -> {
			boolean lost = !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || Captives.bound(m) || m.level() != level;
			if (lost) {
				MEMBERS.remove(m);
			}
			return lost;
		});
		Mob lead = p.lead();
		Camps.CampData data = Camps.data(level.getServer(), p.camp);
		Faction f = Factions.get(level.getServer(), p.camp);
		if (lead == null || data == null || f == null || f.fallen() || now - p.started > LONGEST) {
			end(p);
			return;
		}
		BlockPos fire = data.center();
		for (Mob m : p.members) {
			if (m.getTarget() != null || Comrades.target(m) != null) {
				// in a fight: the camp's own way of fighting has them
				return;
			}
		}
		if (lone(level, p, f) instanceof ServerPlayer mark) {
			// (t3) a lone one the camp would set on: all of them at once, to take back alive
			for (Mob m : p.members) {
				Comrades.aim(m, mark);
			}
			if (!p.spotted) {
				p.spotted = true;
				say(level, lead, "spotted");
			}
			return;
		}
		if (unseen(level, p, fire)) {
			goUnseen(level, p, now);
			return;
		}
		BlockPos to = p.home || p.point >= p.loop.size() ? fire : p.loop.get(p.point);
		if (flat(lead.position(), to) <= ARRIVE) {
			if (p.home || p.point >= p.loop.size()) {
				say(level, lead, "home");
				end(p);
				return;
			}
			p.point++;
			if (p.point >= p.loop.size()) {
				p.home = true;
			}
			return;
		}
		walk(level, lead, to);
		for (Mob m : p.members) {
			if (m != lead && m.distanceTo(lead) > FOLLOW) {
				walk(level, m, lead.blockPosition());
			}
		}
	}

	/** A player out here alone, seen by one of them, whom the camp sets on: not its friend, nor an outlaw it spares, nor in chains or down. */
	private static @Nullable ServerPlayer lone(ServerLevel level, Patrol p, Faction f) {
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator() || player.isCreative() || Downed.isDowned(player) || StoryHard.shackled(player)
				|| !Barbarians.prey(f.id(), player) || Reputation.get(player, f.id()) >= Trespass.FRIEND_REP) {
				continue;
			}
			boolean seen = false;
			for (Mob m : p.members) {
				if (m.distanceTo(player) <= SPOT && m.hasLineOfSight(player) && !CampPosts.dozing(m)) {
					seen = true;
					break;
				}
			}
			if (!seen) {
				continue;
			}
			boolean alone = true;
			for (ServerPlayer other : level.players()) {
				if (other != player && other.isAlive() && !other.isSpectator() && other.distanceTo(player) <= LONE) {
					alone = false;
					break;
				}
			}
			if (alone) {
				return player;
			}
		}
		return null;
	}

	private static boolean unseen(ServerLevel level, Patrol p, BlockPos fire) {
		Mob lead = p.lead();
		if (lead == null || flat(lead.position(), fire) < OUT_FAR) {
			return false;
		}
		for (Mob m : p.members) {
			if (level.getNearestPlayer(m, UNSEEN) != null) {
				return false;
			}
		}
		return true;
	}

	/** (t4) Taken out of the world where they are, to come back when they'd have walked the rest of their loop. */
	private static void goUnseen(ServerLevel level, Patrol p, long now) {
		Mob lead = p.lead();
		if (lead == null) {
			return;
		}
		int left = Math.max(0, p.loop.size() - p.point);
		List<CompoundTag> bodies = new ArrayList<>();
		List<Mob> kept = new ArrayList<>();
		for (Mob m : p.members) {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			if (m.saveAsPassenger(out)) {
				bodies.add(out.buildResult());
				kept.add(m);
			}
		}
		BlockPos at = lead.blockPosition();
		end(p);
		if (bodies.isEmpty()) {
			return;
		}
		for (Mob m : kept) {
			m.discard();
		}
		Map<String, Gone> gone = new HashMap<>(level.getAttachedOrElse(GONE, Map.of()));
		gone.put(Integer.toString(p.camp), new Gone(p.camp, now + (long) left * LEG_TICKS, at, p.loop, p.loop.size(), List.copyOf(bodies)));
		level.setAttached(GONE, Map.copyOf(gone));
	}

	/** Patrols gone unseen whose time is up come back into the world where they left it, out of sight, and walk home. */
	private static void comeBack(ServerLevel level, long now) {
		Map<String, Gone> all = level.getAttachedOrElse(GONE, Map.of());
		if (all.isEmpty()) {
			return;
		}
		Map<String, Gone> left = new HashMap<>(all);
		boolean changed = false;
		for (Map.Entry<String, Gone> e : all.entrySet()) {
			Gone g = e.getValue();
			if (now < g.back()) {
				continue;
			}
			Camps.CampData data = Camps.data(level.getServer(), g.camp());
			Faction f = Factions.get(level.getServer(), g.camp());
			if (data == null || f == null || f.fallen()) {
				left.remove(e.getKey());
				changed = true;
				continue;
			}
			BlockPos fire = data.center();
			BlockPos at = g.at();
			boolean overdue = now - g.back() > LEG_TICKS * 4L;
			if (!level.isPositionEntityTicking(at) || level.getNearestPlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, LONE, false) != null) {
				if (!overdue || !level.isPositionEntityTicking(fire)) {
					continue;
				}
				at = Construction.standable(level, fire, 4);
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			Patrol p = new Patrol(g.camp(), g.loop(), g.point(), now);
			p.home = true;
			for (CompoundTag body : g.bodies()) {
				Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
					EntitySpawnReason.LOAD, x -> {
						x.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, x.getYRot(), x.getXRot());
						return x;
					});
				if (loaded instanceof Mob m && level.getEntity(m.getUUID()) == null && level.addFreshEntity(m)) {
					p.members.add(m);
					MEMBERS.put(m, p);
				}
			}
			left.remove(e.getKey());
			changed = true;
			if (!p.members.isEmpty()) {
				OUT.put(g.camp(), p);
			}
		}
		if (changed) {
			level.setAttached(GONE, Map.copyOf(left));
		}
	}

	private static void end(Patrol p) {
		for (Mob m : p.members) {
			MEMBERS.remove(m);
			m.getNavigation().stop();
			if (m instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
		}
		OUT.remove(p.camp);
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	private static void walk(ServerLevel level, Mob m, BlockPos to) {
		BlockPos goal = to;
		if (flat(m.position(), to) > HOP) {
			Vec3 way = Vec3.atBottomCenterOf(to).subtract(m.position());
			goal = BlockPos.containing(m.position().add(new Vec3(way.x, 0.0, way.z).normalize().scale(HOP)));
		}
		if (Loaded.made(level, goal)) {
			goal = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, goal);
		}
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, goal, PACE, 1);
		} else if (m.getNavigation().isDone()) {
			m.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		}
	}

	private static double flat(Vec3 a, BlockPos b) {
		double dx = a.x - (b.getX() + 0.5), dz = a.z - (b.getZ() + 0.5);
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static void say(ServerLevel level, @Nullable Mob m, String kind) {
		if (m != null) {
			Speech.say(level, m, Dialects.trShared(m, "speech.jaymoskingdoms.camp_patrols." + kind + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW,
				SPEECH);
		}
	}
}
