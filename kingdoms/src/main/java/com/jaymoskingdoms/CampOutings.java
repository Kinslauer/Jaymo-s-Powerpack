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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's camp raid pick r4 (2026-12-18): a barbarian camp's band goes out on errands a few times a day ({@link #SET_OUT}):
 * {@link #LEAST} to {@link #MOST} of them walk out {@link #OUT_MIN} to {@link #OUT_MIN} + {@link #OUT_MORE} blocks to
 * <b>cut wood</b> (where trees stand), <b>forage</b> (berries, apples, mushrooms) or <b>fetch water</b> (from water near the
 * camp), work there about an hour ({@link #WORK_TICKS}) with the sound of it, and bring it home: logs to the camp's stores,
 * food to its larder, water in bottles. Out of a player's sight they leave the world and come back on time ({@link #AWAY}),
 * as patrols do ({@link CampPatrols}). Never more than leaves {@link #KEEP_HOME} at camp.
 */
final class CampOutings {
	static final int EVERY = 20;
	/** When in the day an outing may set out (time of day, from), how long that chance stays open, the chance each time. */
	static final long[] SET_OUT = {2000L, 6500L, 9500L};
	static final long WINDOW = 800L;
	static final float CHANCE = 0.8F;
	static final double PLAYER_NEAR = 160.0;
	static final int LEAST = 1, MOST = 3, KEEP_HOME = 2;
	/** Where they go (blocks out), and the tries at finding it. */
	static final int OUT_MIN = 24, OUT_MORE = 32, TRIES = 16;
	/** How long they work there (ticks), how often a blow or a pick is heard, and the longest one's out in all. */
	static final int WORK_TICKS = 1000, WORK_EVERY = 40, LONGEST = 6000;
	/** Close enough to the spot; others keep this near the first. */
	static final double ARRIVE = 3.0, FOLLOW = 5.0, HOP = 20.0;
	/** Unseen: no player this near any of them, the first this far out. */
	static final double UNSEEN = 48.0, OUT_FAR = 20.0;
	static final float PACE = 0.55F;

	enum Kind {
		WOOD, FORAGE, WATER
	}

	private static final class Outing {
		final int camp;
		final Kind kind;
		final BlockPos spot;
		final List<Mob> members = new ArrayList<>();
		final long started;
		long workUntil;
		boolean working, home;

		Outing(int camp, Kind kind, BlockPos spot, long started) {
			this.camp = camp;
			this.kind = kind;
			this.spot = spot;
			this.started = started;
		}
	}

	/** An outing out of the world: its camp, what it went for, when it's back, themselves. */
	record Away(int camp, String kind, long back, List<CompoundTag> bodies) {
		static final Codec<Away> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Away::camp),
				Codec.STRING.fieldOf("kind").forGetter(Away::kind),
				Codec.LONG.fieldOf("back").forGetter(Away::back),
				CompoundTag.CODEC.listOf().fieldOf("bodies").forGetter(Away::bodies))
			.apply(i, Away::new));
	}

	static final AttachmentType<Map<String, Away>> AWAY = AttachmentRegistry.create(JaymosKingdoms.id("camp_outings_away"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Away.CODEC)));

	private static final Map<Integer, Outing> OUT = new HashMap<>();
	private static final Map<Mob, Outing> MEMBERS = new WeakHashMap<>();
	private static final Map<Integer, Long> DECIDED = new HashMap<>();

	private CampOutings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CampOutings::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			OUT.clear();
			MEMBERS.clear();
			DECIDED.clear();
		});
	}

	/** {@code m} is out on an errand for its camp. */
	static boolean out(Mob m) {
		return MEMBERS.containsKey(m);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime(), clock = level.getOverworldClockTime(), dayTime = clock % 24000L, day = clock / 24000L;
		comeBack(level, now);
		for (Outing o : new ArrayList<>(OUT.values())) {
			step(level, o, now);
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
		Map<String, Away> away = level.getAttachedOrElse(AWAY, Map.of());
		for (Map.Entry<String, Camps.CampData> e : Camps.all(server).entrySet()) {
			int camp;
			try {
				camp = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			long key = day * 4 + which;
			Long decided = DECIDED.get(camp);
			if (decided != null && decided == key || OUT.containsKey(camp) || away.containsKey(e.getKey()) || !CampPosts.kept(server, camp)) {
				continue;
			}
			BlockPos fire = e.getValue().center();
			if (!level.isPositionEntityTicking(fire) || level.getNearestPlayer(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, PLAYER_NEAR, false) == null
				|| CampAlarm.alert(camp)) {
				continue;
			}
			DECIDED.put(camp, key);
			if (level.getRandom().nextFloat() < CHANCE) {
				setOut(level, camp, fire, now);
			}
		}
	}

	private static void setOut(ServerLevel level, int camp, BlockPos fire, long now) {
		Faction f = Factions.get(level.getServer(), camp);
		if (f == null || f.fallen()) {
			return;
		}
		RandomSource random = level.getRandom();
		Kind kind = Kind.values()[random.nextInt(Kind.values().length)];
		BlockPos spot = find(level, fire, kind, random);
		if (spot == null && kind != Kind.FORAGE) {
			kind = Kind.FORAGE;
			spot = find(level, fire, kind, random);
		}
		if (spot == null) {
			return;
		}
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(fire).inflate(CampPosts.BAND), m -> CampPosts.bandMember(m, camp));
		List<Mob> free = new ArrayList<>();
		for (Mob m : band) {
			if (HuntingParties.member(m, f) && !CampPosts.away(m)) {
				free.add(m);
			}
		}
		int going = Math.min(LEAST + random.nextInt(MOST - LEAST + 1), Math.min(free.size(), band.size() - KEEP_HOME));
		if (going < LEAST) {
			return;
		}
		free.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(Vec3.atBottomCenterOf(fire))));
		Outing o = new Outing(camp, kind, spot, now);
		for (int i = 0; i < going; i++) {
			o.members.add(free.get(i));
			MEMBERS.put(free.get(i), o);
		}
		OUT.put(camp, o);
	}

	/** Somewhere {@link #OUT_MIN} to {@link #OUT_MIN} + {@link #OUT_MORE} out for {@code kind}: by trees, by water, or on open ground. */
	private static @Nullable BlockPos find(ServerLevel level, BlockPos fire, Kind kind, RandomSource random) {
		for (int i = 0; i < TRIES; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = OUT_MIN + random.nextInt(OUT_MORE + 1);
			BlockPos column = fire.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
			if (!Loaded.made(level, column) || Theft.lawAt(level, column) != null) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			BlockPos canopy = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
			BlockPos surface = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column);
			boolean wet = !level.getFluidState(ground).isEmpty() || !level.getFluidState(ground.below()).isEmpty();
			switch (kind) {
				case WOOD -> {
					if (!wet && level.getBlockState(canopy.below()).is(BlockTags.LEAVES)) {
						return ground;
					}
				}
				case WATER -> {
					if (level.getFluidState(surface.below()).is(net.minecraft.tags.FluidTags.WATER)) {
						// (stand on the bank: the nearest dry ground toward the camp)
						Vec3 back = Vec3.atBottomCenterOf(fire).subtract(Vec3.atBottomCenterOf(column)).normalize();
						for (int s = 1; s <= 8; s++) {
							BlockPos bank = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
								BlockPos.containing(column.getX() + 0.5 + back.x * s, column.getY(), column.getZ() + 0.5 + back.z * s));
							if (level.getFluidState(bank).isEmpty() && level.getFluidState(bank.below()).isEmpty()) {
								return bank;
							}
						}
					}
				}
				case FORAGE -> {
					if (!wet) {
						return ground;
					}
				}
			}
		}
		return null;
	}

	private static void step(ServerLevel level, Outing o, long now) {
		o.members.removeIf(m -> {
			boolean lost = !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || Captives.bound(m) || m.level() != level;
			if (lost) {
				MEMBERS.remove(m);
			}
			return lost;
		});
		Mob lead = o.members.isEmpty() ? null : o.members.getFirst();
		Camps.CampData data = Camps.data(level.getServer(), o.camp);
		Faction f = Factions.get(level.getServer(), o.camp);
		if (lead == null || data == null || f == null || f.fallen() || now - o.started > LONGEST) {
			end(o);
			return;
		}
		for (Mob m : o.members) {
			if (m.getTarget() != null || Comrades.target(m) != null) {
				return;
			}
		}
		BlockPos fire = data.center();
		if (unseen(level, o, fire)) {
			goUnseen(level, o, now);
			return;
		}
		if (o.home) {
			if (flat(lead.position(), fire) <= CampLayouts.ring(level.getServer(), o.camp)) {
				bring(level, f, data, o.kind);
				end(o);
				return;
			}
			follow(level, o, fire);
			return;
		}
		if (!o.working) {
			if (flat(lead.position(), o.spot) <= ARRIVE) {
				o.working = true;
				o.workUntil = now + WORK_TICKS;
			} else {
				follow(level, o, o.spot);
			}
			return;
		}
		if (now >= o.workUntil) {
			o.home = true;
			return;
		}
		if (level.getServer().getTickCount() % WORK_EVERY == 0) {
			for (Mob m : o.members) {
				m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				m.getLookControl().setLookAt(o.spot.getX() + 0.5, o.spot.getY() + (o.kind == Kind.WOOD ? 2.0 : 0.0), o.spot.getZ() + 0.5);
				SoundEvent sound = switch (o.kind) {
					case WOOD -> SoundEvents.AXE_STRIP.value();
					case FORAGE -> SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES;
					case WATER -> SoundEvents.BOTTLE_FILL;
				};
				level.playSound(null, m.getX(), m.getY(), m.getZ(), sound, SoundSource.NEUTRAL, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.2F);
			}
		}
	}

	/** What an outing of {@code kind} brings home: logs to the stores, food to the larder, water in bottles. */
	private static void bring(ServerLevel level, Faction f, Camps.CampData data, Kind kind) {
		RandomSource random = level.getRandom();
		switch (kind) {
			case WOOD -> Camps.deposit(level, f, new ItemStack(Production.logItem(level, f), 6 + random.nextInt(7)));
			case FORAGE -> {
				ItemStack[] finds = {new ItemStack(Items.SWEET_BERRIES, 3 + random.nextInt(5)), new ItemStack(Items.APPLE, 1 + random.nextInt(3)),
					new ItemStack(Items.BROWN_MUSHROOM, 1 + random.nextInt(3))};
				ItemStack find = finds[random.nextInt(finds.length)];
				if (level.isPositionEntityTicking(data.center())) {
					CampLarder.put(level, data.center(), find);
				} else {
					Camps.deposit(level, f, find);
				}
			}
			case WATER -> {
				for (int i = 0; i < 2 + random.nextInt(3); i++) {
					Camps.deposit(level, f, PotionContents.createItemStack(Items.POTION, Potions.WATER));
				}
			}
		}
	}

	private static void follow(ServerLevel level, Outing o, BlockPos to) {
		Mob lead = o.members.getFirst();
		walk(level, lead, to);
		for (Mob m : o.members) {
			if (m != lead && m.distanceTo(lead) > FOLLOW) {
				walk(level, m, lead.blockPosition());
			}
		}
	}

	private static boolean unseen(ServerLevel level, Outing o, BlockPos fire) {
		if (flat(o.members.getFirst().position(), fire) < OUT_FAR) {
			return false;
		}
		for (Mob m : o.members) {
			if (level.getNearestPlayer(m, UNSEEN) != null) {
				return false;
			}
		}
		return true;
	}

	private static void goUnseen(ServerLevel level, Outing o, long now) {
		long left = o.home ? 200L : o.working ? Math.max(0L, o.workUntil - now) + 400L : WORK_TICKS + 800L;
		List<CompoundTag> bodies = new ArrayList<>();
		List<Mob> kept = new ArrayList<>();
		for (Mob m : o.members) {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			if (m.saveAsPassenger(out)) {
				bodies.add(out.buildResult());
				kept.add(m);
			}
		}
		end(o);
		if (bodies.isEmpty()) {
			return;
		}
		for (Mob m : kept) {
			m.discard();
		}
		Map<String, Away> all = new HashMap<>(level.getAttachedOrElse(AWAY, Map.of()));
		all.put(Integer.toString(o.camp), new Away(o.camp, o.kind.name(), now + left, List.copyOf(bodies)));
		level.setAttached(AWAY, Map.copyOf(all));
	}

	/** Outings gone unseen whose time is up: home at the camp's edge, out of sight, with what they went for. */
	private static void comeBack(ServerLevel level, long now) {
		Map<String, Away> all = level.getAttachedOrElse(AWAY, Map.of());
		if (all.isEmpty()) {
			return;
		}
		Map<String, Away> left = new HashMap<>(all);
		boolean changed = false;
		RandomSource random = level.getRandom();
		for (Map.Entry<String, Away> e : all.entrySet()) {
			Away a = e.getValue();
			if (now < a.back()) {
				continue;
			}
			Camps.CampData data = Camps.data(level.getServer(), a.camp());
			Faction f = Factions.get(level.getServer(), a.camp());
			if (data == null || f == null || f.fallen()) {
				left.remove(e.getKey());
				changed = true;
				continue;
			}
			BlockPos fire = data.center();
			if (!level.isPositionEntityTicking(fire)) {
				continue;
			}
			double ang = random.nextDouble() * Math.PI * 2.0, r = CampLayouts.ring(level.getServer(), a.camp()) + 6 + random.nextInt(8);
			BlockPos column = fire.offset((int) Math.round(Math.cos(ang) * r), 0, (int) Math.round(Math.sin(ang) * r));
			if (!level.isPositionEntityTicking(column) || level.getNearestPlayer(column.getX() + 0.5, column.getY(), column.getZ() + 0.5, 16.0, false) != null) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			for (CompoundTag body : a.bodies()) {
				Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
					EntitySpawnReason.LOAD, x -> {
						x.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, x.getYRot(), x.getXRot());
						return x;
					});
				if (loaded instanceof Mob m && level.getEntity(m.getUUID()) == null) {
					level.addFreshEntity(m);
				}
			}
			Kind kind;
			try {
				kind = Kind.valueOf(a.kind());
			} catch (IllegalArgumentException ex) {
				kind = Kind.FORAGE;
			}
			bring(level, f, data, kind);
			left.remove(e.getKey());
			changed = true;
		}
		if (changed) {
			level.setAttached(AWAY, Map.copyOf(left));
		}
	}

	private static void end(Outing o) {
		for (Mob m : o.members) {
			MEMBERS.remove(m);
			m.getNavigation().stop();
			if (m instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
		}
		OUT.remove(o.camp);
	}

	private static void walk(ServerLevel level, Mob m, BlockPos to) {
		BlockPos goal = to;
		if (flat(m.position(), to) > HOP) {
			Vec3 way = Vec3.atBottomCenterOf(to).subtract(m.position());
			goal = BlockPos.containing(m.position().add(new Vec3(way.x, 0.0, way.z).normalize().scale(HOP)));
			if (Loaded.made(level, goal)) {
				goal = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, goal);
			}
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
}
