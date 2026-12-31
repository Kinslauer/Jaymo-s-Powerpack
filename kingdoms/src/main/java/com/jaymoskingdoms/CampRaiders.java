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
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's camp raid picks r1 and r3 (2026-12-18), for a barbarian camp whose posts are kept ({@link CampPosts#kept}):
 * <ul>
 * <li><b>Raiders come from the camp</b> (r1): a raid's party is the camp's own band, not a war band made up at the muster.
 * Those out of a player's sight leave at once ({@link Raids#start} has them at the muster); those in sight walk off toward
 * the target and go once no one sees them. The camp is that much emptier while they're away. They're marked
 * ({@link #TAG}) so the raid sends them home, not out of the world; any who fall are gone until the camp grows again.</li>
 * <li><b>Raids nobody sees</b> (r3): with no player near the target, the party still goes. It leaves the world as above
 * ({@link #OUT}) and comes home after the march there and back and the plunder: the town loses coin or stores
 * ({@link Plunder#coin}, {@link Storage}), now and then a villager is taken back in chains, and now and then a raider
 * doesn't come home.</li>
 * </ul>
 * Raiders coming home from far off, out of sight, wait out of the world ({@link #OUT}) until their camp is loaded.
 */
final class CampRaiders {
	/** On a band member gone raiding: they come home, never vanish. Saved with them. */
	static final String TAG = "jaymoskingdoms_band_raider";
	/** Looked over this often (ticks). */
	static final int EVERY = 20;
	/** Always left at camp. */
	static final int KEEP_HOME = 2;
	/** Out of sight: no player this near (blocks: the {@link Board}'s). */
	static final double UNSEEN = Board.LEAVE;
	/** At the town they raid, or home at the camp, this near (blocks). */
	static final double ARRIVE = 16.0;
	/** A raid nobody sees: ticks per block there and back, the plunder, what each brings, the chance of a captive and of each falling. */
	static final double TICKS_PER_BLOCK = 6.0;
	static final int PLUNDER_TICKS = 2400, LOOT_PER_RAIDER = 32;
	static final float CAPTIVE_CHANCE = 0.25F, FALL_CHANCE = 0.12F;
	/** Walking off out of sight: their pace, and the most they try before they're simply gone (ticks). */
	static final float PACE = 0.6F;
	static final int LEAVE_MOST = 1200;

	/**
	 * Out of the world, on the {@link Board}: on a raid nobody sees ({@code target} >= 0), or home from one ({@code -1}, or
	 * {@code -2 - town} with a villager in chains); when the plunder is over ({@code back}, 0 while they're not at it yet),
	 * themselves, and where they are.
	 */
	record Out(int camp, int target, long back, List<CompoundTag> bodies, BlockPos at) {
		static final Codec<Out> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Out::camp),
				Codec.INT.fieldOf("target").forGetter(Out::target),
				Codec.LONG.fieldOf("back").forGetter(Out::back),
				CompoundTag.CODEC.listOf().fieldOf("bodies").forGetter(Out::bodies),
				BlockPos.CODEC.optionalFieldOf("at", BlockPos.ZERO).forGetter(Out::at))
			.apply(i, Out::new));

		Out at(BlockPos at) {
			return new Out(this.camp, this.target, this.back, this.bodies, at.immutable());
		}
	}

	/** On the overworld: a key ({@code camp/n}) → band members out of the world. */
	static final AttachmentType<Map<String, Out>> OUT = AttachmentRegistry.create(JaymosKingdoms.id("camp_raiders_out"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Out.CODEC)));

	/** One walking off to a raid: its camp, where it's headed, what to do once unseen, since when. */
	private record Leaving(int camp, BlockPos toward, @Nullable String raidKey, long since) {
	}

	private static final Map<Mob, Leaving> LEAVING = new WeakHashMap<>();

	/** On the {@link Board}: raiders on paper, there and back. */
	static final Board.Traveller TRAVELLER = new Board.Fights() {
		@Override
		public String kind() {
			return "raiders";
		}

		// (Andy's A-Life pick m1) raiders on paper fight as bandits do

		@Override
		public List<Board.Fighter> fighters(ServerLevel level, String id) {
			Out o = level.getAttachedOrElse(OUT, Map.<String, Out>of()).get(id);
			return o == null ? List.of() : fightersOf(level, o.bodies(), o.camp());
		}

		@Override
		public List<Board.Fallen> fall(ServerLevel level, String id, List<Integer> which) {
			Out o = level.getAttachedOrElse(OUT, Map.<String, Out>of()).get(id);
			if (o == null) {
				return List.of();
			}
			List<Board.Fallen> out = new ArrayList<>();
			List<CompoundTag> kept = fallOut(o.bodies(), which, o.camp(), out);
			offTheRoll(level.getServer(), o.camp(), out.size());
			keep(level, id, kept.isEmpty() ? null : new Out(o.camp(), o.target(), o.back(), List.copyOf(kept), o.at()));
			return out;
		}

		@Override
		public void won(ServerLevel level, String id) {
			Out o = level.getAttachedOrElse(OUT, Map.<String, Out>of()).get(id);
			if (o != null) {
				keep(level, id, new Out(o.camp(), o.target(), o.back(), grown(level, o.bodies()), o.at()));
			}
		}

		@Override
		public void fled(ServerLevel level, String id) {
			Out o = level.getAttachedOrElse(OUT, Map.<String, Out>of()).get(id);
			if (o != null && o.target() >= 0) {
				// (beaten off: home with nothing)
				keep(level, id, new Out(o.camp(), -1, 0L, o.bodies(), o.at()));
			}
		}

		@Override
		public void each(MinecraftServer server, java.util.function.Consumer<Board.Unseen> out) {
			for (Map.Entry<String, Out> e : Factions.level(server).getAttachedOrElse(OUT, Map.<String, Out>of()).entrySet()) {
				Out o = e.getValue();
				if (!o.bodies().isEmpty()) {
					out.accept(new Board.Unseen(this, e.getKey(), where(server, o), goal(server, o), "camp:" + o.camp(), o.bodies().size()));
				}
			}
		}

		@Override
		public void step(ServerLevel level, String id, int dt) {
			Out o = level.getAttachedOrElse(OUT, Map.<String, Out>of()).get(id);
			if (o != null && !o.bodies().isEmpty()) {
				onPaper(level, id, o, dt);
			}
		}
	};

	/** (Andy's A-Life pick m1) Those at {@code which} of {@code bodies} fall on paper: {@code fallen} gets them, and the rest are returned. */
	private static List<CompoundTag> fallOut(List<CompoundTag> bodies, List<Integer> which, int camp, List<Board.Fallen> fallen) {
		List<CompoundTag> kept = new ArrayList<>();
		for (int i = 0; i < bodies.size(); i++) {
			if (which.contains(i)) {
				fallen.add(new Board.Fallen("bandit", camp, bodies.get(i), List.of()));
			} else {
				kept.add(bodies.get(i));
			}
		}
		return kept;
	}

	/** Camp {@code camp} lost {@code lost} of its people on the road: off its roll, places for it to fill as it grows. */
	private static void offTheRoll(MinecraftServer server, int camp, int lost) {
		if (lost > 0) {
			Factions.update(server, camp, f -> f.withHoldings(f.holdings().adjust(Folk.BARBARIAN, -lost).adjustVacancy(Folk.BARBARIAN, lost)));
		}
	}

	private static List<Board.Fighter> fightersOf(ServerLevel level, List<CompoundTag> bodies, int camp) {
		List<Board.Fighter> out = new ArrayList<>();
		for (CompoundTag body : bodies) {
			out.add(new Board.Fighter("bandit", Meetings.power(level, body, BandKits.power("bandit")), camp));
		}
		return out;
	}

	private static List<CompoundTag> grown(ServerLevel level, List<CompoundTag> bodies) {
		List<CompoundTag> out = new ArrayList<>();
		for (CompoundTag body : bodies) {
			out.add(Meetings.grown(level, body));
		}
		return out;
	}

	/** Record {@code key} now {@code o} (null: none of them left). */
	private static void keep(ServerLevel level, String key, @Nullable Out o) {
		Map<String, Out> all = new HashMap<>(level.getAttachedOrElse(OUT, Map.of()));
		if (o == null) {
			all.remove(key);
		} else {
			all.put(key, o);
		}
		level.setAttached(OUT, Map.copyOf(all));
	}

	private CampRaiders() {
	}

	static void register() {
		Board.join(TRAVELLER);
		ServerTickEvents.END_SERVER_TICK.register(CampRaiders::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LEAVING.clear());
	}

	/** {@code m} is walking off to a raid. */
	static boolean leaving(Mob m) {
		return LEAVING.containsKey(m);
	}

	/** Some of camp {@code camp}'s band are still walking off to the raid it's on. */
	static boolean leavingFor(int camp) {
		for (Leaving l : LEAVING.values()) {
			if (l.camp() == camp && l.raidKey() == null) {
				return true;
			}
		}
		return false;
	}

	/** Camp {@code camp} has a raid nobody sees under way. */
	static boolean raidingUnseen(MinecraftServer server, int camp) {
		for (Out o : Factions.level(server).getAttachedOrElse(OUT, Map.<String, Out>of()).values()) {
			if (o.camp() == camp && o.target() >= 0) {
				return true;
			}
		}
		return false;
	}

	/** The band members of {@code camp} free to go, nearest the fire first, leaving {@link #KEEP_HOME}; at most {@code most}. */
	static List<Mob> draft(ServerLevel level, Faction camp, BlockPos fire, int most) {
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(CampPosts.BAND), m -> CampPosts.bandMember(m, camp.id()));
		List<Mob> free = new ArrayList<>();
		for (Mob m : band) {
			if (HuntingParties.member(m, camp) && !CampPosts.away(m) && !LEAVING.containsKey(m)) {
				free.add(m);
			}
		}
		free.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(Vec3.atBottomCenterOf(fire))));
		int going = Math.max(0, Math.min(most, Math.min(free.size(), band.size() - KEEP_HOME)));
		return new ArrayList<>(free.subList(0, going));
	}

	// ---- a raid the player may see (Raids) -------------------------------------------------------------------------------

	/**
	 * (r1) {@code party} of camp {@code camp} go raiding {@code target}, mustering at {@code muster}: those out of sight are there
	 * at once (returned, for the raid's roll), the rest walk off and join it once unseen ({@link Raids#joined}).
	 */
	static List<Mob> setOut(ServerLevel level, Faction camp, Faction target, BlockPos muster, List<Mob> party) {
		List<Mob> there = new ArrayList<>();
		long now = level.getGameTime();
		for (Mob m : party) {
			m.addTag(TAG);
			if (unseen(level, m)) {
				toMuster(level, m, target, muster);
				there.add(m);
			} else {
				LEAVING.put(m, new Leaving(camp.id(), muster, null, now));
			}
		}
		return there;
	}

	static void toMuster(ServerLevel level, Mob m, Faction target, BlockPos muster) {
		RandomSource random = level.getRandom();
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, muster.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
		m.getNavigation().stop();
		m.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		if (m instanceof Worker w) {
			w.setTask(Raids.TASK);
		}
		m.setHomeTo(target.seat(), Raids.RAID_HOME_RADIUS);
	}

	/**
	 * From {@link Raids}' going home: {@code raider} is one of the band (not a made-up one): home if it's at the camp, else out
	 * of the world till the camp's loaded and it can walk in unseen. True if it was one of the band.
	 */
	static boolean home(ServerLevel level, @Nullable Faction camp, Mob raider) {
		if (!raider.entityTags().contains(TAG)) {
			return false;
		}
		raider.removeTag(TAG);
		LEAVING.remove(raider);
		if (raider instanceof Worker w) {
			w.setTask("");
		}
		Camps.CampData data = camp == null ? null : Camps.data(level.getServer(), camp.id());
		if (camp == null || camp.fallen() || data == null) {
			return true;
		}
		raider.setHomeTo(data.center(), Folk.HOME_RADIUS);
		if (raider.distanceToSqr(Vec3.atBottomCenterOf(data.center())) <= CampPosts.BAND * CampPosts.BAND * 0.04) {
			// (at the camp's edge already)
			return true;
		}
		stash(level, camp.id(), -1, level.getGameTime(), List.of(raider));
		return true;
	}

	/** {@code bodies} out of the world till {@code back}: on a raid on {@code target}, or (-1) only on their way home. */
	private static @Nullable String stash(ServerLevel level, int camp, int target, long back, List<Mob> who) {
		Camps.CampData data = Camps.data(level.getServer(), camp);
		BlockPos at = !who.isEmpty() ? who.getFirst().blockPosition() : data != null ? data.center() : BlockPos.ZERO;
		List<CompoundTag> bodies = new ArrayList<>();
		for (Mob m : who) {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			if (m.saveAsPassenger(out)) {
				bodies.add(out.buildResult());
				m.discard();
			}
		}
		if (bodies.isEmpty() && target < 0) {
			return null;
		}
		Map<String, Out> all = new HashMap<>(level.getAttachedOrElse(OUT, Map.of()));
		String key = camp + "/" + level.getGameTime() + "/" + level.getRandom().nextInt(1 << 20);
		all.put(key, new Out(camp, target, back, List.copyOf(bodies), at));
		level.setAttached(OUT, Map.copyOf(all));
		return key;
	}

	/** Adds {@code m} to the raid {@code key} already out of the world. */
	private static void join(ServerLevel level, String key, Mob m) {
		Map<String, Out> all = new HashMap<>(level.getAttachedOrElse(OUT, Map.of()));
		Out o = all.get(key);
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (o == null || !m.saveAsPassenger(out)) {
			return;
		}
		m.discard();
		List<CompoundTag> bodies = new ArrayList<>(o.bodies());
		bodies.add(out.buildResult());
		all.put(key, new Out(o.camp(), o.target(), o.back(), List.copyOf(bodies), o.bodies().isEmpty() ? m.blockPosition() : o.at()));
		level.setAttached(OUT, Map.copyOf(all));
	}

	// ---- a raid nobody sees (r3) ---------------------------------------------------------------------------------------

	/** (r3) Camp {@code camp} raids {@code target} with no player near it: its party leaves the world and is back in a while. */
	static boolean raidUnseen(ServerLevel level, Faction camp, Faction target, int size) {
		Camps.CampData data = Camps.data(level.getServer(), camp.id());
		if (data == null) {
			return false;
		}
		List<Mob> party = draft(level, camp, data.center(), size);
		if (party.isEmpty()) {
			return false;
		}
		long now = level.getGameTime();
		// (on the board they walk there for real, on paper; the plunder's clock starts when they get there)
		long back = 0L;
		List<Mob> gone = new ArrayList<>(), walking = new ArrayList<>();
		for (Mob m : party) {
			(unseen(level, m) ? gone : walking).add(m);
		}
		String key = stash(level, camp.id(), target.id(), back, gone);
		for (Mob m : walking) {
			LEAVING.put(m, new Leaving(camp.id(), target.seat(), key, now));
		}
		Raids.noteUnseen(level, camp, target, now);
		JaymosKingdoms.LOGGER.info("{} raids {} with {} of its band, out of anyone's sight", camp.name(), target.name(), party.size());
		return true;
	}

	// ---- the tick ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Map.Entry<Mob, Leaving> e : new ArrayList<>(LEAVING.entrySet())) {
			leave(level, e.getKey(), e.getValue(), now);
		}
		// (those out of the world are the Board's: onPaper)
	}

	/** Where {@code o} is (an old record with no place: at its camp). */
	private static BlockPos where(MinecraftServer server, Out o) {
		if (!o.at().equals(BlockPos.ZERO)) {
			return o.at();
		}
		Camps.CampData data = Camps.data(server, o.camp());
		return data != null ? data.center() : BlockPos.ZERO;
	}

	/** Where {@code o} is going: the town it raids, else home. */
	private static BlockPos goal(MinecraftServer server, Out o) {
		Faction target = o.target() >= 0 ? Factions.get(server, o.target()) : null;
		if (target != null) {
			return target.seat();
		}
		Camps.CampData data = Camps.data(server, o.camp());
		return data != null ? data.center() : o.at();
	}

	/** Raiders on paper, {@code dt} ticks on: on their way, at the plunder, home, or into the world near a player. */
	private static void onPaper(ServerLevel level, String key, Out o, int dt) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		Faction camp = Factions.get(server, o.camp());
		Camps.CampData data = Camps.data(server, o.camp());
		Map<String, Out> all = new HashMap<>(level.getAttachedOrElse(OUT, Map.of()));
		if (camp == null || camp.fallen() || data == null) {
			all.remove(key);
			level.setAttached(OUT, Map.copyOf(all));
			return;
		}
		if (o.target() >= 0 && Factions.get(server, o.target()) == null) {
			// (the town is gone: home)
			o = new Out(o.camp(), -1, 0L, o.bodies(), where(server, o));
		}
		BlockPos at = where(server, o), goal = goal(server, o);
		boolean there = Board.flat(at, goal) <= ARRIVE;
		if (o.target() < 0 && there) {
			// home: back into the world at the camp's edge once it's loaded
			if (arrive(level, camp, data, o)) {
				all.remove(key);
				level.setAttached(OUT, Map.copyOf(all));
			}
			return;
		}
		if (o.target() >= 0 && there) {
			// at the town: the plunder, on paper (nobody's near enough to see it, or they'd be in the world)
			if (o.back() == 0L) {
				all.put(key, new Out(o.camp(), o.target(), now + PLUNDER_TICKS, o.bodies(), at));
			} else if (now >= o.back()) {
				all.put(key, plundered(level, camp, o).at(at));
			} else {
				return;
			}
			level.setAttached(OUT, Map.copyOf(all));
			return;
		}
		BlockPos in = Board.walkIn(level, at, goal);
		if (in != null) {
			walkIn(level, key, o, in, goal);
			return;
		}
		if (Board.shouldHold(level, at, goal)) {
			return;
		}
		all.put(key, o.at(BlockPos.containing(Board.move(level, Vec3.atBottomCenterOf(at), goal, dt / TICKS_PER_BLOCK))));
		level.setAttached(OUT, Map.copyOf(all));
	}

	/** Raiders on paper come into the world at {@code in} and walk on toward {@code goal}; back on paper once out of sight. */
	private static void walkIn(ServerLevel level, String key, Out o, BlockPos in, BlockPos goal) {
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, in);
		long now = level.getGameTime();
		List<CompoundTag> left = new ArrayList<>();
		for (CompoundTag body : o.bodies()) {
			Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
				EntitySpawnReason.LOAD, x -> {
					x.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, x.getYRot(), x.getXRot());
					return x;
				});
			if (loaded instanceof Mob m && level.getEntity(m.getUUID()) == null && level.addFreshEntity(m)) {
				m.addTag(TAG);
				LEAVING.put(m, new Leaving(o.camp(), goal, key, now));
			} else {
				left.add(body);
			}
		}
		Map<String, Out> all = new HashMap<>(level.getAttachedOrElse(OUT, Map.of()));
		all.put(key, new Out(o.camp(), o.target(), o.back(), List.copyOf(left), ground));
		level.setAttached(OUT, Map.copyOf(all));
	}

	/** Walking off: once out of sight they're at the muster (a raid the player may see) or out of the world (one nobody sees). */
	private static void leave(ServerLevel level, Mob m, Leaving l, long now) {
		if (!m.isAlive() || m.isRemoved() || Downed.isDowned(m) || Captives.bound(m)) {
			LEAVING.remove(m);
			m.removeTag(TAG);
			return;
		}
		if (m.getTarget() != null || Comrades.target(m) != null) {
			return;
		}
		Out mine = l.raidKey() == null ? null : level.getAttachedOrElse(OUT, Map.<String, Out>of()).get(l.raidKey());
		Camps.CampData home = Camps.data(level.getServer(), l.camp());
		if (mine != null && mine.target() < 0 && home != null && Board.flat(m.blockPosition(), home.center()) <= ARRIVE) {
			// (walked home in sight of someone: back to the camp's ways)
			LEAVING.remove(m);
			home(level, Factions.get(level.getServer(), l.camp()), m);
			homeDone(level, l.raidKey(), mine);
			return;
		}
		if (unseen(level, m) || now - l.since() > LEAVE_MOST) {
			LEAVING.remove(m);
			if (l.raidKey() != null) {
				join(level, l.raidKey(), m);
			} else if (!Raids.joined(level, l.camp(), m)) {
				// (the raid's over already: back to the camp's ways)
				home(level, Factions.get(level.getServer(), l.camp()), m);
			}
			return;
		}
		BlockPos goal = l.toward();
		Vec3 way = Vec3.atBottomCenterOf(goal).subtract(m.position());
		if (way.horizontalDistance() > 20.0) {
			BlockPos step = BlockPos.containing(m.position().add(new Vec3(way.x, 0.0, way.z).normalize().scale(20.0)));
			goal = Loaded.made(level, step) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, step) : step;
		}
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, goal, PACE, 1);
		} else if (m.getNavigation().isDone()) {
			m.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		}
	}

	/** The last of raiders {@code key} walked home in sight: the record's done, with any captive they brought brought in. */
	private static void homeDone(ServerLevel level, String key, Out o) {
		if (!o.bodies().isEmpty()) {
			return;
		}
		for (Leaving l : LEAVING.values()) {
			if (key.equals(l.raidKey())) {
				return;
			}
		}
		Map<String, Out> all = new HashMap<>(level.getAttachedOrElse(OUT, Map.of()));
		all.remove(key);
		level.setAttached(OUT, Map.copyOf(all));
		Camps.CampData data = Camps.data(level.getServer(), o.camp());
		if (o.target() <= -2 && data != null) {
			BlockPos cell = CampLayouts.captiveSpot(level, o.camp(), level.getRandom());
			Captives.take(level, cell != null ? cell : Construction.standable(level, data.center(), 3), Factions.get(level.getServer(), -2 - o.target()));
		}
	}

	/** A raid nobody saw is over: the town's loss, the camp's takings and maybe a captive, and the fallen left behind. */
	private static Out plundered(ServerLevel level, Faction camp, Out o) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Faction target = Factions.get(server, o.target());
		List<CompoundTag> survivors = new ArrayList<>();
		int fell = 0;
		for (CompoundTag body : o.bodies()) {
			if (random.nextFloat() < FALL_CHANCE) {
				fell++;
			} else {
				survivors.add(body);
			}
		}
		if (fell > 0) {
			// (gone for good: off the roll, a place for the camp to fill as it grows)
			int lost = fell;
			Factions.update(server, camp.id(), f -> f.withHoldings(f.holdings().adjust(Folk.BARBARIAN, -lost).adjustVacancy(Folk.BARBARIAN, lost)));
		}
		int taken = 0;
		if (target != null && !target.fallen()) {
			boolean stores = Storage.loaded(level, target);
			for (int i = 0; i < survivors.size(); i++) {
				ItemStack load = stores ? Storage.take(level, target, Plunder::valuable, LOOT_PER_RAIDER) : ItemStack.EMPTY;
				if (load.isEmpty() && stores) {
					load = Storage.take(level, target, s -> !s.isEmpty(), LOOT_PER_RAIDER);
				}
				if (load.isEmpty()) {
					load = Plunder.coin(server, target);
				}
				if (!load.isEmpty()) {
					taken += load.getCount();
					Camps.deposit(level, camp, load);
				}
			}
			TownTroubles.event(server, target.id(), TownTroubles.RAID, Integer.toString(camp.id()));
			JaymosKingdoms.LOGGER.info("{} came back from {} with {} taken, {} lost", camp.name(), target.name(), taken, fell);
		}
		// (a villager in chains now and then: brought in once they're home, CAPTIVE_CHANCE)
		return new Out(camp.id(), target != null && random.nextFloat() < CAPTIVE_CHANCE ? -2 - target.id() : -1, 0L, List.copyOf(survivors), o.at());
	}

	/** Home from far off: back into the world at the camp's edge, out of sight, with any captive they brought. True once done. */
	private static boolean arrive(ServerLevel level, Faction camp, Camps.CampData data, Out o) {
		BlockPos fire = data.center();
		if (!level.isPositionEntityTicking(fire)) {
			return false;
		}
		RandomSource random = level.getRandom();
		BlockPos at = null;
		for (int i = 0; i < 8 && at == null; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = CampLayouts.ring(level.getServer(), camp.id()) + 6 + random.nextInt(10);
			BlockPos column = fire.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
			if (level.isPositionEntityTicking(column) && level.getNearestPlayer(column.getX() + 0.5, column.getY(), column.getZ() + 0.5, 16.0, false) == null) {
				at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			}
		}
		if (at == null) {
			return false;
		}
		BlockPos ground = at;
		for (CompoundTag body : o.bodies()) {
			Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
				EntitySpawnReason.LOAD, x -> {
					x.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, x.getYRot(), x.getXRot());
					return x;
				});
			if (loaded instanceof Mob m && level.getEntity(m.getUUID()) == null && level.addFreshEntity(m)) {
				m.removeTag(TAG);
				if (m instanceof Worker w) {
					w.setTask("");
				}
				m.setHomeTo(fire, Folk.HOME_RADIUS);
			}
		}
		if (o.target() <= -2 && !o.bodies().isEmpty()) {
			// (Andy's bigger camps pick m3: into the cage pen, where the camp has one: CampLayouts)
			BlockPos cell = CampLayouts.captiveSpot(level, camp.id(), level.getRandom());
			Captives.take(level, cell != null ? cell : Construction.standable(level, ground, 3), Factions.get(level.getServer(), -2 - o.target()));
		}
		return true;
	}

	private static boolean unseen(ServerLevel level, Mob m) {
		return level.getNearestPlayer(m, UNSEEN) == null;
	}
}
