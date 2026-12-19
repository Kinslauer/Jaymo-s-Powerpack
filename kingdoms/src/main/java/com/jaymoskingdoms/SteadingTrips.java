package com.jaymoskingdoms;

import com.jaymoskingdoms.money.PurseContents;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Market days for the farmsteads (Andy's pick g1, 2026-12-10): "Every few days one of the household walks (or rides, if
 * they have a horse) to the nearest town with their goods, sells to its storehouse and stallholders for coin, buys what
 * they lack (bread, tools, bottles), and walks home; a town short of wood, leather, honey or dye counts on them first."
 * <p>One grown member of a {@link Steadings steading} with a trade sets off every {@link #HOME_DAYS_MIN} to
 * {@link #HOME_DAYS_MAX} days, by day and only while nobody is near enough to see them go, with what the household
 * makes ({@link HomesteadTrades#goods}) out of its chests. If the farmstead keeps a horse nobody owns, they saddle it and
 * ride. Now and then (one trip in {@link #VISIT_ONE_IN}) it's a call on the nearest other farmstead instead, with a
 * small gift (w2: visits to the nearest neighbours).
 * <p>The road is the travelling elders' ({@link Elders}): unseen, the trip goes on in a record ({@link Road}) along the
 * {@link Roads King's Roads} at {@link #WALK_PACE} (or {@link #RIDE_PACE}); within {@link #APPEAR} of a player they're put
 * back in the world (the same villager, the same horse) and walk or ride on for real, to be met and hailed. At the town
 * they sell: to a realm's storehouse what it's short of first ({@link StockOrders}) at a better price, then the rest to
 * the storehouse or its stallholders, paid in the town's coin from its treasury; at a village without a realm, to its
 * stallholders. They buy bread if the larder at home is low and the one thing their trade wants, then go home, where it
 * all goes in the chests.
 */
final class SteadingTrips {
	/** Days at home between trips. */
	static final int HOME_DAYS_MIN = 2, HOME_DAYS_MAX = 4;
	/** The nearest town within this (blocks), and no nearer than this (that's next door: they walk over on any day). */
	static final int FAR_MAX = 1200, FAR_MIN = 48;
	/** A call on a neighbouring farmstead: one trip in this many, if one is within {@link #VISIT_MAX}. */
	static final int VISIT_ONE_IN = 3, VISIT_MAX = 400;
	/** Nobody within this may see them set off (blocks). */
	static final double UNSEEN = 64.0;
	/** On the road: put in the world when a player is this close, taken out when none is this close. */
	static final double APPEAR = 80.0, LEAVE = 112.0;
	/** Unseen pace (blocks a tick): on foot, on horseback. */
	static final double WALK_PACE = 0.12, RIDE_PACE = 0.4;
	static final double ARRIVE = 10.0;
	static final int STUCK_TICKS = 240;
	static final double HOP = 6.0;
	/** Seen at the town after selling, they stay this long (ticks) before heading home. */
	static final long STAY = 1200L;
	/** They set off only between these times of day. */
	static final long LEAVE_FROM = 1000L, LEAVE_TO = 5000L;
	static final long RETRY = 6000L, DAY = 24000L;
	/** At most this many things taken to market. */
	static final int GOODS_MOST = 32;
	/** Thousandths of an emerald a thing fetches; one a town is short of fetches more. A thing bought costs {@link #BUY_PRICE}. */
	static final long SELL_PRICE = 120L, SHORT_PRICE = 200L, BUY_PRICE = 250L;
	/** Bought: this much bread when the larder at home has under {@link #LARDER_LOW} food. */
	static final int BREAD = 4, LARDER_LOW = 8;
	static final int CHECK_EVERY = 20;
	static final int LINES = 3;
	static final double SPEECH_RANGE = 12.0;
	static final String HORSE_TAG = "jaymoskingdoms_steading_horse";

	public static final int HOME = 0, AWAY = 1, ROAD = 2;

	/**
	 * A farmstead member's trips: {@code home} the farmstead's middle, {@code steading} its id, where they're going or
	 * have gone ({@code away}, named {@code place}; {@code visit}: a neighbour's), their phase and until when it lasts, and
	 * {@code goods}: what they carry (to sell going, what they bought coming home).
	 */
	public record Trip(BlockPos home, int steading, BlockPos away, String place, boolean visit, int phase, long until, List<ItemStack> goods) {
		static final Codec<Trip> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("home").forGetter(Trip::home),
			Codec.INT.fieldOf("steading").forGetter(Trip::steading),
			BlockPos.CODEC.fieldOf("away").forGetter(Trip::away),
			Codec.STRING.fieldOf("place").forGetter(Trip::place),
			Codec.BOOL.optionalFieldOf("visit", false).forGetter(Trip::visit),
			Codec.INT.fieldOf("phase").forGetter(Trip::phase),
			Codec.LONG.fieldOf("until").forGetter(Trip::until),
			ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Trip::goods)).apply(i, Trip::new));

		Trip phase(int phase, long until) {
			return new Trip(this.home, this.steading, this.away, this.place, this.visit, phase, until, this.goods);
		}

		Trip goods(List<ItemStack> goods) {
			return new Trip(this.home, this.steading, this.away, this.place, this.visit, this.phase, this.until, List.copyOf(goods));
		}
	}

	/** Someone on the road: where they've got to, making for {@code goal} ({@code back}: home); their saved self and horse while unseen. */
	record Road(UUID walker, int steading, BlockPos at, BlockPos goal, boolean back, CompoundTag body, CompoundTag horse) {
		static final Codec<Road> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("walker").forGetter(Road::walker),
			Codec.INT.fieldOf("steading").forGetter(Road::steading),
			BlockPos.CODEC.fieldOf("at").forGetter(Road::at),
			BlockPos.CODEC.fieldOf("goal").forGetter(Road::goal),
			Codec.BOOL.fieldOf("back").forGetter(Road::back),
			CompoundTag.CODEC.fieldOf("body").forGetter(Road::body),
			CompoundTag.CODEC.optionalFieldOf("horse", new CompoundTag()).forGetter(Road::horse)).apply(i, Road::new));

		Road at(BlockPos at) {
			return new Road(this.walker, this.steading, at, this.goal, this.back, this.body, this.horse);
		}

		Road saved(CompoundTag body, CompoundTag horse) {
			return new Road(this.walker, this.steading, this.at, this.goal, this.back, body, horse);
		}

		boolean out() {
			return !this.body.isEmpty();
		}

		boolean riding() {
			return !this.horse.isEmpty();
		}
	}

	/** On a farmstead member: their trips. Saved. */
	public static final AttachmentType<Trip> TRIP = AttachmentRegistry.create(JaymosKingdoms.id("steading_trip"),
		builder -> builder.persistent(Trip.CODEC));
	/** On the Overworld: everyone on the road to market and back, by id. Saved. */
	static final AttachmentType<Map<String, Road>> ROADS = AttachmentRegistry.create(JaymosKingdoms.id("steading_roads"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Road.CODEC)));

	private static final Set<Villager> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Set<Entity> STALE = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<UUID, double[]> PROGRESS = new HashMap<>();
	private static final Set<UUID> TAKING = new HashSet<>();

	private SteadingTrips() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(SteadingTrips::loaded);
		ServerEntityEvents.ENTITY_UNLOAD.register(SteadingTrips::unloaded);
		ServerTickEvents.END_SERVER_TICK.register(SteadingTrips::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			STALE.clear();
			PROGRESS.clear();
			TAKING.clear();
		});
	}

	/** (Hails) What {@code mob} says it's about while on a trip: off to market or a neighbour's, or on the way home; else null. */
	static @Nullable Component line(ServerLevel level, Mob mob) {
		Trip j = mob.getAttached(TRIP);
		if (j == null || j.phase() == HOME) {
			return null;
		}
		Road road = road(level.getServer(), mob.getUUID());
		String what = road != null && road.back() ? "home" : j.visit() ? "visit" : j.phase() == AWAY ? "there" : "market";
		return Component.translatable("hail.jaymoskingdoms.doing.trip." + what + "." + level.getRandom().nextInt(LINES), j.place());
	}

	/** {@code v} is out on a trip (on the road or at the town), so not about the farmstead's day. */
	static boolean away(Villager v) {
		Trip j = v.getAttached(TRIP);
		return j != null && j.phase() != HOME;
	}

	// ---- the record -------------------------------------------------------------------------------------------------

	private static Map<String, Road> roads(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(ROADS, Map.of());
	}

	private static @Nullable Road road(MinecraftServer server, UUID walker) {
		return roads(server).get(walker.toString());
	}

	private static void put(MinecraftServer server, Road road) {
		Map<String, Road> all = new HashMap<>(roads(server));
		all.put(road.walker().toString(), road);
		Factions.level(server).setAttached(ROADS, Map.copyOf(all));
	}

	private static void drop(MinecraftServer server, UUID walker) {
		Map<String, Road> all = new HashMap<>(roads(server));
		if (all.remove(walker.toString()) != null) {
			Factions.level(server).setAttached(ROADS, Map.copyOf(all));
		}
	}

	// ---- in and out of the world --------------------------------------------------------------------------------------

	private static void loaded(Entity entity, ServerLevel level) {
		if (entity instanceof AbstractHorse horse && horse.entityTags().contains(HORSE_TAG) && !horse.isVehicle()
			&& horse.level() == Factions.level(level.getServer()) && riderOnRoad(level, horse)) {
			// (a copy of a horse that's gone on along the road in the record)
			STALE.add(horse);
			return;
		}
		if (!(entity instanceof Villager v) || !v.hasAttached(TRIP)) {
			return;
		}
		Road road = road(level.getServer(), v.getUUID());
		if (road != null && road.out()) {
			STALE.add(v);
			return;
		}
		LOADED.add(v);
	}

	/** {@code horse}'s rider is on a road in the record with a horse of their own (so this one is a copy left in its chunk). */
	private static boolean riderOnRoad(ServerLevel level, AbstractHorse horse) {
		for (Road r : roads(level.getServer()).values()) {
			if (r.out() && r.riding() && r.horse().getIntArray("UUID").map(a -> UUIDUtil.uuidFromIntArray(a).equals(horse.getUUID())).orElse(false)) {
				return true;
			}
		}
		return false;
	}

	private static void unloaded(Entity entity, ServerLevel level) {
		if (!(entity instanceof Villager v) || !LOADED.remove(v) || TAKING.contains(v.getUUID())) {
			return;
		}
		Trip j = v.getAttached(TRIP);
		if (j == null || j.phase() == HOME) {
			return;
		}
		if (v.getRemovalReason() == Entity.RemovalReason.KILLED) {
			drop(level.getServer(), v.getUUID());
			return;
		}
		if (v.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK) {
			return;
		}
		Road road = road(level.getServer(), v.getUUID());
		if (j.phase() == AWAY) {
			// (left at the town with nobody about: they head home in the record)
			road = new Road(v.getUUID(), j.steading(), v.blockPosition(), j.home(), true, new CompoundTag(), new CompoundTag());
			v.setAttached(TRIP, j.phase(ROAD, 0L));
		}
		if (road == null || road.out()) {
			return;
		}
		CompoundTag horse = new CompoundTag();
		if (v.getVehicle() instanceof AbstractHorse h && h.entityTags().contains(HORSE_TAG)) {
			CompoundTag saved = save(level, h);
			horse = saved == null ? horse : saved;
		}
		CompoundTag body = save(level, v);
		if (body != null) {
			put(level.getServer(), road.at(v.blockPosition()).saved(body, horse));
		}
	}

	private static @Nullable CompoundTag save(ServerLevel level, Entity e) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		return e.saveAsPassenger(out) ? out.buildResult() : null;
	}

	/** Takes {@code v} (and the horse they ride) out of the world into the record of their road. */
	private static void takeOut(ServerLevel level, Villager v, Road road) {
		CompoundTag horse = new CompoundTag();
		Entity mount = v.getVehicle();
		v.stopRiding();
		if (mount instanceof AbstractHorse h && h.entityTags().contains(HORSE_TAG)) {
			CompoundTag saved = save(level, h);
			if (saved != null) {
				horse = saved;
				h.discard();
			}
		}
		CompoundTag body = save(level, v);
		if (body == null) {
			return;
		}
		put(level.getServer(), road.at(v.blockPosition()).saved(body, horse));
		TAKING.add(v.getUUID());
		LOADED.remove(v);
		PROGRESS.remove(v.getUUID());
		v.discard();
		TAKING.remove(v.getUUID());
	}

	/** Puts the walker on {@code road} back in the world at {@code at} (on their horse, if they ride); them, or null. */
	private static @Nullable Villager putBack(ServerLevel level, Road road, BlockPos at) {
		if (level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null) {
			level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(at), 0);
			return null;
		}
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		Villager v;
		if (level.getEntity(road.walker()) instanceof Villager there && !there.isRemoved()) {
			STALE.remove(there);
			there.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			v = there;
		} else {
			Entity loaded = load(level, road.body(), ground);
			if (!(loaded instanceof Villager walker)) {
				return null;
			}
			put(level.getServer(), road.at(ground).saved(new CompoundTag(), new CompoundTag()));
			if (!level.addFreshEntity(walker)) {
				put(level.getServer(), road);
				return null;
			}
			v = walker;
		}
		if (road.riding()) {
			Entity horse = load(level, road.horse(), ground);
			if (horse instanceof AbstractHorse h && level.addFreshEntity(h)) {
				v.startRiding(h);
			}
		}
		put(level.getServer(), road.at(ground).saved(new CompoundTag(), new CompoundTag()));
		LOADED.add(v);
		return v;
	}

	private static @Nullable Entity load(ServerLevel level, CompoundTag body, BlockPos ground) {
		return EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
			EntitySpawnReason.LOAD, e -> {
				e.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, e.getYRot(), e.getXRot());
				return e;
			});
	}

	// ---- the days -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (Entity stale : new ArrayList<>(STALE)) {
			if (!stale.isRemoved()) {
				TAKING.add(stale.getUUID());
				stale.discard();
				TAKING.remove(stale.getUUID());
			}
		}
		STALE.clear();
		enlist(level);
		for (Villager v : new ArrayList<>(LOADED)) {
			if (v.isRemoved() || !v.isAlive()) {
				LOADED.remove(v);
				continue;
			}
			if (v.level() == level) {
				step(level, v);
			}
		}
		for (Road road : List.copyOf(roads(server).values())) {
			if (road.out()) {
				travel(level, road);
			}
		}
	}

	/** Every grown member of a steading with a trade has trips from now on. */
	private static void enlist(ServerLevel level) {
		if (level.getServer().getTickCount() % (CHECK_EVERY * 10L) != 0) {
			return;
		}
		for (Steadings.Steading s : Steadings.all()) {
			for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
				if (!v.isBaby() && !v.hasAttached(TRIP) && trade(v)) {
					v.setAttached(TRIP, new Trip(s.faction().seat(), s.faction().id(), s.faction().seat(), "", false, HOME,
						level.getGameTime() + days(v, 1, HOME_DAYS_MAX), List.of()));
					LOADED.add(v);
				}
			}
		}
	}

	private static boolean trade(Villager v) {
		return !v.getVillagerData().profession().is(VillagerProfession.NONE) && !v.getVillagerData().profession().is(VillagerProfession.NITWIT);
	}

	private static long days(Entity e, int min, int max) {
		return (min + e.getRandom().nextInt(max - min + 1)) * DAY;
	}

	private static void step(ServerLevel level, Villager v) {
		Trip j = v.getAttached(TRIP);
		if (j == null) {
			return;
		}
		long now = level.getGameTime();
		if (j.phase() == ROAD) {
			walk(level, v, j);
			return;
		}
		if (now < j.until() || Downed.isDowned(v) || v.isSleeping() || v.isPassenger() || McaCompat.following(v) != null) {
			return;
		}
		if (j.phase() == AWAY) {
			// (their business done and their stay over: home)
			v.setAttached(TRIP, j.phase(ROAD, 0L));
			put(level.getServer(), new Road(v.getUUID(), j.steading(), v.blockPosition(), j.home(), true, new CompoundTag(), new CompoundTag()));
			return;
		}
		long t = Royals.timeOfDay(level);
		if (t < LEAVE_FROM || t >= LEAVE_TO || near(level, v.position(), UNSEEN) || Routines.busy(v) || Meals.eating(v)) {
			return;
		}
		Steadings.Steading home = Steadings.get(j.steading());
		if (home == null || someoneAway(level, home, v)) {
			v.setAttached(TRIP, j.phase(HOME, now + RETRY));
			return;
		}
		RandomSource random = v.getRandom();
		Place to = random.nextInt(VISIT_ONE_IN) == 0 ? neighbour(home) : null;
		if (to == null) {
			to = town(level, home.faction().seat());
		}
		if (to == null) {
			v.setAttached(TRIP, j.phase(HOME, now + RETRY));
			return;
		}
		List<ItemStack> goods = to.visit() ? gift(level, home, random) : pack(level, home, v, to);
		if (goods.isEmpty() && !to.visit() && NpcPockets.purse(level, v) < BUY_PRICE) {
			// (nothing to sell and nothing to buy with: another day)
			v.setAttached(TRIP, j.phase(HOME, now + days(v, 1, 2)));
			return;
		}
		mount(level, home, v);
		v.setAttached(TRIP, new Trip(home.faction().seat(), home.faction().id(), to.pos(), to.name(), to.visit(), ROAD, 0L, goods));
		put(level.getServer(), new Road(v.getUUID(), home.faction().id(), v.blockPosition(), to.pos(), false, new CompoundTag(), new CompoundTag()));
	}

	/** Another of {@code home}'s household is out on a trip just now (only one goes at a time). */
	private static boolean someoneAway(ServerLevel level, Steadings.Steading home, Villager v) {
		int id = home.faction().id();
		for (Road r : roads(level.getServer()).values()) {
			if (r.steading() == id && !r.walker().equals(v.getUUID())) {
				return true;
			}
		}
		for (Villager o : LOADED) {
			Trip t = o.getAttached(TRIP);
			if (o != v && t != null && t.steading() == id && t.phase() != HOME) {
				return true;
			}
		}
		return false;
	}

	/** The farmstead's horse, nobody's own, saddled for the road (Andy: "or rides, if they have a horse"). */
	private static void mount(ServerLevel level, Steadings.Steading home, Villager v) {
		List<AbstractHorse> horses = level.getEntitiesOfClass(AbstractHorse.class, AABB.of(home.box()).inflate(Steadings.REACH),
			h -> h.isAlive() && !h.isBaby() && !h.isVehicle() && !h.isLeashed() && h.getOwnerReference() == null);
		if (horses.isEmpty()) {
			return;
		}
		AbstractHorse h = horses.getFirst();
		h.setTamed(true);
		if (h.getItemBySlot(EquipmentSlot.SADDLE).isEmpty()) {
			h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			h.setDropChance(EquipmentSlot.SADDLE, 0.0F);
		}
		h.addTag(HORSE_TAG);
		h.teleportTo(v.getX(), v.getY(), v.getZ());
		v.startRiding(h);
	}

	/** On their way in the world: on along the road, out of it if nobody's about, or arrived. */
	private static void walk(ServerLevel level, Villager v, Trip j) {
		Road road = road(level.getServer(), v.getUUID());
		if (road == null) {
			v.setAttached(TRIP, j.phase(HOME, level.getGameTime() + RETRY));
			return;
		}
		if (!near(level, v.position(), LEAVE) && McaCompat.following(v) == null) {
			takeOut(level, v, road);
			return;
		}
		put(level.getServer(), road.at(v.blockPosition()));
		Vec3 goal = Vec3.atBottomCenterOf(road.goal());
		double d = Math.hypot(v.getX() - goal.x, v.getZ() - goal.z);
		if (d <= ARRIVE) {
			arrived(level, v, j, road);
			return;
		}
		if (McaCompat.following(v) != null || Downed.isDowned(v) || v.isSleeping()) {
			return;
		}
		long now = level.getGameTime();
		double[] best = PROGRESS.computeIfAbsent(v.getUUID(), id -> new double[] {Double.MAX_VALUE, now});
		if (d < best[0] - 1.0) {
			best[0] = d;
			best[1] = now;
		}
		if (now - (long) best[1] > STUCK_TICKS) {
			Vec3 here = v.position();
			Vec3 hop = here.add(goal.subtract(here).multiply(1.0, 0.0, 1.0).normalize().scale(HOP));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(hop));
			Entity mover = v.getVehicle() != null ? v.getVehicle() : v;
			mover.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			best[1] = now;
			return;
		}
		if (level.getServer().getTickCount() % 20 == 0 || v.getNavigation().isDone()) {
			// (on foot or in the saddle, by the King's Roads where they run: as the couriers go)
			Couriers.walk(level, v, null, goal, d);
		}
	}

	/** A road in the record: on along it, back in the world if someone's near, or arrived. */
	private static void travel(ServerLevel level, Road road) {
		if (level.getEntity(road.walker()) instanceof Villager copy && !copy.isRemoved()) {
			STALE.add(copy);
		}
		Vec3 at = Vec3.atBottomCenterOf(road.at());
		Vec3 goal = Vec3.atBottomCenterOf(road.goal());
		double d = Math.hypot(at.x - goal.x, at.z - goal.z);
		if (d <= ARRIVE) {
			Villager v = putBack(level, road, road.goal());
			Trip j = v == null ? null : v.getAttached(TRIP);
			if (v != null && j != null) {
				arrived(level, v, j, road);
			}
			return;
		}
		if (near(level, at, APPEAR) && level.isPositionEntityTicking(road.at())) {
			putBack(level, road, road.at());
			return;
		}
		double step = (road.riding() ? RIDE_PACE : WALK_PACE) * CHECK_EVERY;
		Vec3 ahead = Roads.ahead(level, at, road.goal(), step);
		Vec3 next = ahead != null ? ahead : at.add(goal.subtract(at).multiply(1.0, 0.0, 1.0).scale(Math.min(1.0, step / d)));
		put(level.getServer(), road.at(BlockPos.containing(next)));
	}

	/** Got where they were going: the market or the neighbour's, then a stay (if seen) and home; or home, and it all put away. */
	private static void arrived(ServerLevel level, Villager v, Trip j, Road road) {
		long now = level.getGameTime();
		drop(level.getServer(), v.getUUID());
		PROGRESS.remove(v.getUUID());
		v.getNavigation().stop();
		if (road.back()) {
			home(level, v, j);
			v.setAttached(TRIP, new Trip(j.home(), j.steading(), j.home(), "", false, HOME, now + days(v, HOME_DAYS_MIN, HOME_DAYS_MAX), List.of()));
			return;
		}
		List<ItemStack> carried = j.visit() ? call(level, v, j) : market(level, v, j);
		Trip there = j.goods(carried);
		if (near(level, v.position(), LEAVE)) {
			// (seen: a while at the town before heading home)
			v.setAttached(TRIP, there.phase(AWAY, now + STAY));
		} else {
			v.setAttached(TRIP, there.phase(ROAD, 0L));
			put(level.getServer(), new Road(v.getUUID(), j.steading(), v.blockPosition(), j.home(), true, new CompoundTag(), new CompoundTag()));
		}
	}

	/** Home: off the horse (it stays at the farmstead), and what they bought into the chests. */
	private static void home(ServerLevel level, Villager v, Trip j) {
		if (v.getVehicle() instanceof AbstractHorse h) {
			v.stopRiding();
			h.removeTag(HORSE_TAG);
		}
		Steadings.Steading s = Steadings.get(j.steading());
		for (ItemStack stack : j.goods()) {
			ItemStack left = s != null && Storage.loaded(level, s.faction()) ? Storage.put(level, s.faction(), stack.copy()) : stack.copy();
			if (!left.isEmpty()) {
				NpcPockets.give(level, v, left);
			}
		}
	}

	// ---- buying and selling --------------------------------------------------------------------------------------------

	/** Somewhere to go: a town (with its realm's id, or 0 for an MCA village) or a neighbour's farmstead. */
	private record Place(BlockPos pos, String name, int realm, boolean visit) {
	}

	/** The nearest town to {@code home}: an MCA village or a standing realm's seat, within {@link #FAR_MIN} to {@link #FAR_MAX}. */
	private static @Nullable Place town(ServerLevel level, BlockPos home) {
		Place best = null;
		double bestD = Double.MAX_VALUE;
		List<Place> places = new ArrayList<>();
		for (McaCompat.Town town : McaCompat.towns(level)) {
			Faction f = Factions.around(level.getServer(), level, town.center(), Routines.WATCHED);
			places.add(new Place(town.center(), town.name(), f != null && f.type().isRealm() ? f.id() : 0, false));
		}
		for (Faction f : Factions.all(level.getServer())) {
			if (f.type().isRealm() && !f.fallen()) {
				places.add(new Place(f.seat(), f.name(), f.id(), false));
			}
		}
		for (Place p : places) {
			double d = Math.sqrt(p.pos().distSqr(home));
			if (d >= FAR_MIN && d <= FAR_MAX && d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** The nearest other farmstead known just now, within {@link #VISIT_MAX}. */
	private static @Nullable Place neighbour(Steadings.Steading home) {
		Place best = null;
		double bestD = VISIT_MAX;
		for (Steadings.Steading s : Steadings.all()) {
			double d = Math.sqrt(s.faction().seat().distSqr(home.faction().seat()));
			if (s != home && d >= FAR_MIN / 2.0 && d < bestD) {
				best = new Place(s.faction().seat(), "", s.faction().id(), true);
				bestD = d;
			}
		}
		return best;
	}

	/** What goes to market from {@code home}'s chests: what the town is short of first, then their make, up to {@link #GOODS_MOST}. */
	private static List<ItemStack> pack(ServerLevel level, Steadings.Steading home, Villager v, Place to) {
		Faction s = home.faction();
		if (!Storage.loaded(level, s)) {
			return List.of();
		}
		HomesteadTrades trade = HomesteadTrades.of(v);
		Predicate<ItemStack> make = trade != null ? trade.goods() : SteadingTrips::farmGoods;
		// (a ready-made mill's miller grinds the grain brought home last time, and takes the flour: ReadySteadings)
		Item flour = ReadySteadings.millersFlour(v);
		if (flour != null) {
			ReadySteadings.grind(level, s, v, flour);
			make = x -> x.is(flour);
		}
		List<ItemStack> goods = new ArrayList<>();
		int room = GOODS_MOST;
		Faction realm = to.realm() > 0 ? Factions.get(level.getServer(), to.realm()) : null;
		if (realm != null && trade != null) {
			for (Item item : trade.townShort()) {
				int want = Math.min(room, StockOrders.shortfall(level, realm, item));
				if (want > 0) {
					ItemStack got = Storage.take(level, s, item, want);
					if (!got.isEmpty()) {
						goods.add(got);
						room -= got.getCount();
					}
				}
			}
		}
		while (room > 0) {
			ItemStack got = Storage.take(level, s, make, room);
			if (got.isEmpty()) {
				break;
			}
			goods.add(got);
			room -= got.getCount();
		}
		return goods;
	}

	/** A farm's own make, for a household of another trade (a farmer's barn): crops, eggs, wool. */
	private static boolean farmGoods(ItemStack s) {
		return s.is(Items.WHEAT) || s.is(Items.POTATO) || s.is(Items.CARROT) || s.is(Items.BEETROOT) || s.is(Items.EGG)
			|| s.is(net.minecraft.tags.ItemTags.WOOL) || s.is(Items.PUMPKIN) || s.is(Items.MELON_SLICE);
	}

	/** A small gift for the neighbours (bread or what the house has to spare). */
	private static List<ItemStack> gift(ServerLevel level, Steadings.Steading home, RandomSource random) {
		if (!Storage.loaded(level, home.faction())) {
			return List.of();
		}
		ItemStack g = HomeErrands.gift(level, home.faction(), random);
		return g.isEmpty() ? List.of() : List.of(g);
	}

	/** At the market: sold, paid in the town's coin; bread and their trade's want bought. What they carry home. */
	private static List<ItemStack> market(ServerLevel level, Villager v, Trip j) {
		Faction realm = null;
		for (Faction f : Factions.all(level.getServer())) {
			if (f.type().isRealm() && !f.fallen() && f.seat().distSqr(j.away()) <= Routines.WATCHED * Routines.WATCHED) {
				realm = f;
				break;
			}
		}
		Currency coin = Currencies.at(level, j.away());
		if (coin == Currency.EMERALD) {
			coin = Currency.SILVER;
		}
		HomesteadTrades trade = HomesteadTrades.of(v);
		long earned = 0L;
		// ((f2) a forager's dyes go first to the town's dyer or tailor, paid from their own purse)
		Villager dyer = trade == HomesteadTrades.FORAGER ? Foragers.dyer(level, j.away()) : null;
		for (ItemStack stack : j.goods()) {
			if (dyer != null && Foragers.dye(stack)) {
				long owed = SHORT_PRICE * stack.getCount();
				if (NpcPockets.purse(level, dyer) >= owed && NpcPockets.pay(level, dyer, v, owed) > 0) {
					if (!NpcPockets.give(level, dyer, stack.copy())) {
						ErrandWork.stow(level, dyer, ErrandWork.homeChest(level, dyer), stack.copy());
					}
					dyer.getLookControl().setLookAt(v);
					continue;
				}
			}
			boolean shortItem = realm != null && StockOrders.shortfall(level, realm, stack.getItem()) > 0;
			long price = (shortItem ? SHORT_PRICE : SELL_PRICE) * stack.getCount();
			if (realm != null) {
				Faction r = realm;
				// (the storehouse takes it, paid from the treasury; with the treasury bare, the stallholders buy it)
				ItemStack left = Storage.loaded(level, r) ? Storage.put(level, r, stack.copy()) : stack.copy();
				long whole = price / com.jaymoskingdoms.money.Money.UNIT;
				if (left.isEmpty() && whole > 0 && r.treasury() >= whole) {
					Factions.update(level.getServer(), r.id(), x -> x.withTreasury(x.treasury() - whole));
				}
			}
			earned += price;
		}
		// ((p3) a prospector sells word of a good seam near the town, for its builders to mine: Seams)
		if (trade == HomesteadTrades.PROSPECTOR) {
			earned += Seams.sell(level, v, j.away());
		}
		if (earned > 0) {
			NpcPockets.receive(level, v, PurseContents.contentsOf(coin, earned));
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.7F, 1.0F);
		}
		List<ItemStack> bought = new ArrayList<>();
		// (a ready-made mill's miller takes home the grain of a town with no mill of its own, to grind: ReadySteadings)
		if (ReadySteadings.millersFlour(v) != null && realm != null && !Mills.has(level.getServer(), realm) && Storage.loaded(level, realm)) {
			int spare = Math.min(GOODS_MOST, Storage.count(level, realm, Items.WHEAT) - Millers.WHEAT_KEEP);
			ItemStack grain = spare > 0 ? Storage.take(level, realm, Items.WHEAT, spare) : ItemStack.EMPTY;
			if (!grain.isEmpty()) {
				bought.add(grain);
			}
		}
		Steadings.Steading home = Steadings.get(j.steading());
		boolean lowLarder = home == null || !Storage.loaded(level, home.faction()) || Storage.food(level, home.faction()) < LARDER_LOW;
		if (lowLarder) {
			buy(level, v, realm, new ItemStack(Items.BREAD, BREAD), bought);
		}
		Item want = trade == null ? null : switch (trade) {
			case LUMBERJACK -> Items.IRON_AXE;
			case TRAPPER -> Items.STRING;
			case BEEKEEPER -> Beekeepers.wantsHive(v) ? Items.BEEHIVE : Items.GLASS_BOTTLE;
			case PROSPECTOR -> Items.IRON_PICKAXE;
			case FORAGER -> Items.BONE_MEAL;
		};
		if (want != null) {
			int n = want == Items.GLASS_BOTTLE || want == Items.STRING || want == Items.BONE_MEAL ? 4 : 1;
			buy(level, v, realm, new ItemStack(want, n), bought);
		}
		Speech.say(level, v, Component.translatable("steading.jaymoskingdoms.sold." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		return bought;
	}

	/** {@code stack} bought with their own coin (from the storehouse if it has it, to the treasury; else a stallholder's). */
	private static void buy(ServerLevel level, Villager v, @Nullable Faction realm, ItemStack stack, List<ItemStack> into) {
		long price = BUY_PRICE * stack.getCount() * (stack.is(Items.IRON_AXE) || stack.is(Items.IRON_PICKAXE) || stack.is(Items.BEEHIVE) ? 8 : 1);
		if (NpcPockets.purse(level, v) < price) {
			return;
		}
		if (realm != null && Storage.loaded(level, realm)) {
			ItemStack got = Storage.take(level, realm, stack.getItem(), stack.getCount());
			if (got.isEmpty()) {
				return;
			}
			long paid = NpcPockets.take(level, v, price).value();
			long whole = paid / com.jaymoskingdoms.money.Money.UNIT;
			if (whole > 0) {
				Factions.update(level.getServer(), realm.id(), x -> x.withTreasury(x.treasury() + whole));
			}
			into.add(got);
			return;
		}
		NpcPockets.take(level, v, price);
		into.add(stack);
	}

	/** At a neighbour's: the gift left in their chests (or with one of them), a word, a little warmer between the houses. */
	private static List<ItemStack> call(ServerLevel level, Villager v, Trip j) {
		Steadings.Steading there = Steadings.get(neighbourId(j));
		for (ItemStack g : j.goods()) {
			ItemStack left = there != null && Storage.loaded(level, there.faction()) ? Storage.put(level, there.faction(), g.copy()) : g.copy();
			if (!left.isEmpty()) {
				NpcPockets.give(level, v, left);
			}
		}
		if (there != null) {
			for (Villager o : Steadings.folk(level, there.faction(), 0.0)) {
				if (!o.isBaby()) {
					Neighbours.shift(v, o, 1);
					Neighbours.shift(o, v, 1);
				}
			}
		}
		Speech.say(level, v, Component.translatable("steading.jaymoskingdoms.visit." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		return List.of();
	}

	/** The id of the steading {@code j} went to call on (whose seat is its {@code away}). */
	private static int neighbourId(Trip j) {
		for (Steadings.Steading s : Steadings.all()) {
			if (s.faction().seat().equals(j.away())) {
				return s.faction().id();
			}
		}
		return 0;
	}

	/** Whether a player is within {@code range} of {@code at} (across the land). */
	private static boolean near(ServerLevel level, Vec3 at, double range) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && Math.hypot(p.getX() - at.x, p.getZ() - at.z) < range) {
				return true;
			}
		}
		return false;
	}
}
