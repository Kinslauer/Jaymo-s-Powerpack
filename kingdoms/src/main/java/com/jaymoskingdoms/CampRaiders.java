package com.jaymoskingdoms;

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
	/** Out of sight: no player this near (blocks). */
	static final double UNSEEN = 48.0;
	/** A raid nobody sees: ticks per block there and back, the plunder, what each brings, the chance of a captive and of each falling. */
	static final double TICKS_PER_BLOCK = 6.0;
	static final int PLUNDER_TICKS = 2400, LOOT_PER_RAIDER = 32;
	static final float CAPTIVE_CHANCE = 0.25F, FALL_CHANCE = 0.12F;
	/** Walking off out of sight: their pace, and the most they try before they're simply gone (ticks). */
	static final float PACE = 0.6F;
	static final int LEAVE_MOST = 1200;

	/** Out of the world: on a raid nobody sees ({@code target} >= 0), or home from one and waiting for the camp to load. */
	record Out(int camp, int target, long back, List<CompoundTag> bodies) {
		static final Codec<Out> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Out::camp),
				Codec.INT.fieldOf("target").forGetter(Out::target),
				Codec.LONG.fieldOf("back").forGetter(Out::back),
				CompoundTag.CODEC.listOf().fieldOf("bodies").forGetter(Out::bodies))
			.apply(i, Out::new));
	}

	/** On the overworld: a key ({@code camp/n}) → band members out of the world. */
	static final AttachmentType<Map<String, Out>> OUT = AttachmentRegistry.create(JaymosKingdoms.id("camp_raiders_out"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Out.CODEC)));

	/** One walking off to a raid: its camp, where it's headed, what to do once unseen, since when. */
	private record Leaving(int camp, BlockPos toward, @Nullable String raidKey, long since) {
	}

	private static final Map<Mob, Leaving> LEAVING = new WeakHashMap<>();

	private CampRaiders() {
	}

	static void register() {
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
		all.put(key, new Out(camp, target, back, List.copyOf(bodies)));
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
		all.put(key, new Out(o.camp(), o.target(), o.back(), List.copyOf(bodies)));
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
		long back = now + (long) (Raids.horizontal(camp.seat(), target.seat()) * 2.0 * TICKS_PER_BLOCK) + PLUNDER_TICKS;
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
		Map<String, Out> all = level.getAttachedOrElse(OUT, Map.of());
		if (all.isEmpty()) {
			return;
		}
		Map<String, Out> left = new HashMap<>(all);
		boolean changed = false;
		for (Map.Entry<String, Out> e : all.entrySet()) {
			Out o = e.getValue();
			if (now < o.back()) {
				continue;
			}
			Faction camp = Factions.get(server, o.camp());
			Camps.CampData data = Camps.data(server, o.camp());
			if (camp == null || camp.fallen() || data == null) {
				left.remove(e.getKey());
				changed = true;
				continue;
			}
			if (o.target() >= 0) {
				// the raid's done: what they took, who they lost; then they're only on their way home
				Out home = plundered(level, camp, o);
				left.put(e.getKey(), home);
				changed = true;
				continue;
			}
			if (arrive(level, camp, data, o)) {
				left.remove(e.getKey());
				changed = true;
			}
		}
		if (changed) {
			level.setAttached(OUT, Map.copyOf(left));
		}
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
		return new Out(camp.id(), target != null && random.nextFloat() < CAPTIVE_CHANCE ? -2 - target.id() : -1, o.back(), List.copyOf(survivors));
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
