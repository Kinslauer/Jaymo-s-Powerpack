package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.NpcEyes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a villager sees round it that it could do something with (Andy, 2026-12-03: "have the npcs cast rays out the same way
 * the arms do, but instead their rays analyze the situation for any way they could possibly interact, always taking into
 * account their temperament and needs"). The Octo Core's arms find something to grab by casting a ray out from the body each
 * way round it (RigOctoWalk's probes: the 26 ways out of a cube); a villager does the same from its eyes, with a finer ring
 * at eye level ({@link #RAYS}), and notes everything along each ray it could use or should keep clear of ({@link Kind}):
 * a job block, food, water, a bed, a door, a chest or barrel, another villager, an animal, a stranger, a fire or a monster.
 * <p>
 * It costs little because it's spread out and held back:
 * <ul>
 * <li>only villagers within {@link #NEAR_PLAYER} blocks of a player are scanned, and only while nothing has them and they
 * aren't already about one of their routines ({@link Routines#idle}, {@link Routines#busy}): when they're about to pick what
 * to do next;</li>
 * <li>a sweep is cast a few rays at a time ({@link #RAYS_PER_TURN}), each villager taking turns, with no more than
 * {@link #RAYS_PER_TICK} rays a tick across the whole server; whoever is left waits for the next tick;</li>
 * <li>a finished sweep is kept and used again for {@link #FRESH} ticks, or until the villager has walked
 * {@link #MOVED} blocks from where it looked.</li>
 * </ul>
 * Each thing seen is scored by who's looking ({@link #score}): their needs ({@link Needs}: hunger draws them to food, thirst to
 * water, boredom to people, animals and chores), their temperament ({@link Temperaments}: the kindhearted to animals and
 * neighbours, the suspicious to strangers and open doors at dusk, the timid away from fires and monsters, the greedy to
 * stores), the hour, who they get on with ({@link Neighbours#regard}) and how far it is. A fire or a monster scores against
 * everything near it. The best few ({@link #TOP}) are what {@link Routines} picks from when they're free, and the worst
 * danger seen is what the timid step away from.
 * <p>
 * The dev view ({@link View}): a spectator who is an operator (or in a dev game, as {@link NpcEyes}' view) is sent the sweeps
 * of the villagers round them, drawn by {@code ScanViewClient}: the rays, what each hit and its score, and what the scanner
 * cost the server in the last second. No command, nothing for players.
 */
public final class Surroundings {
	/** How far a ray reaches (blocks), and its step along the way (blocks; a block is looked at once however many steps fall in it). */
	static final double REACH = 10.0, STEP = 0.35;
	/** The most rays cast in one tick across the server, and in one villager's turn. */
	static final int RAYS_PER_TICK = 96, RAYS_PER_TURN = 6;
	/** Only villagers this near a player are scanned (blocks). */
	static final double NEAR_PLAYER = 48.0;
	/** A finished sweep is used again for this long (ticks), unless they've walked this far (blocks) from where they looked. */
	static final long FRESH = 200L;
	static final double MOVED = 4.0;
	/** The best this many things seen are kept to pick from; a danger scoring under this is one to keep clear of. */
	static final int TOP = 4;
	static final float DANGER = -3F;
	/** Something within this of a fire or a monster seen (blocks) is marked down by the danger's own score times this. */
	static final double DANGER_NEAR = 3.0;
	static final float DANGER_SPILL = 0.6F;
	/** Distance takes the score down: at this many blocks it's halved (a fire's or a cactus's, which only harm up close, sooner). */
	static final double HALF_AT = 6.0, HAZARD_HALF_AT = 2.0;
	/** What something seen must score before anyone goes to it. */
	static final float WORTH = 1F;
	/** Who is gone over for a turn (ticks); a sweep not looked at for this long is forgotten. */
	static final int GATHER_EVERY = 20;
	static final long FORGET = 1200L;
	/** The dev view: sent this often (ticks), the villagers this near the viewer, at most this many. */
	static final int VIEW_EVERY = 5, VIEW_MOST = 8;
	static final double VIEW_RANGE = 24.0;

	/** What a ray can find. */
	public enum Kind {
		WORKSTATION, FOOD, WATER, BED, DOOR, CONTAINER, PERSON, ANIMAL, STRANGER, HAZARD, FOE;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		boolean danger() {
			return this == HAZARD || this == FOE;
		}
	}

	/** Ways out from the eyes: the 26 ways out of a cube (the arms' probes), and a finer ring at eye level between them. */
	public static final Vec3[] RAYS = rays();

	/** One thing seen: what, where (a block, or a being: {@code entity}), how far, and what it's worth to the one looking. */
	public static final class Seen {
		final Kind kind;
		final BlockPos pos;
		final Vec3 at;
		final @Nullable Entity entity;
		final double distance;
		float score;

		Seen(Kind kind, BlockPos pos, Vec3 at, @Nullable Entity entity, double distance) {
			this.kind = kind;
			this.pos = pos;
			this.at = at;
			this.entity = entity;
			this.distance = distance;
		}

		public Kind kind() {
			return this.kind;
		}

		public BlockPos pos() {
			return this.pos;
		}

		public @Nullable Entity entity() {
			return this.entity;
		}

		public float score() {
			return this.score;
		}
	}

	/** One villager's sweep: where it looked from, how far along, what each ray reached, what it saw, and what it made of it. */
	static final class Scan {
		Vec3 eye = Vec3.ZERO;
		long started = -1L, done = -1L, lastWanted;
		int next;
		final float[] lengths = new float[RAYS.length];
		final Map<Long, Seen> blocks = new LinkedHashMap<>();
		final Map<Integer, Seen> beings = new LinkedHashMap<>();
		List<Entity> around = List.of();
		/** Everything seen once the sweep is done, best first; the best few; the worst danger. */
		List<Seen> all = List.of();
		List<Seen> top = List.of();
		@Nullable Seen danger;

		boolean finished() {
			return this.done >= 0L;
		}

		void restart(Vec3 eye, long now) {
			this.eye = eye;
			this.started = now;
			this.done = -1L;
			this.next = 0;
			this.blocks.clear();
			this.beings.clear();
			this.around = List.of();
			java.util.Arrays.fill(this.lengths, 0F);
		}
	}

	/** What the scanner cost: rays cast and time spent (nanoseconds) this second and the last, the longest tick, sweeps, waits. */
	static final class Stats {
		int rays, ticks, sweeps, waited, scanning;
		long nanos, worst;
		int lastRays, lastSweeps, lastWaited, lastScanning;
		long lastNanos, lastWorst;
		int lastTicks = 1;

		void roll() {
			this.lastRays = this.rays;
			this.lastNanos = this.nanos;
			this.lastWorst = this.worst;
			this.lastSweeps = this.sweeps;
			this.lastWaited = this.waited;
			this.lastScanning = this.scanning;
			this.lastTicks = Math.max(1, this.ticks);
			this.rays = this.ticks = this.sweeps = this.waited = 0;
			this.nanos = this.worst = 0L;
		}
	}

	private static final Map<UUID, Scan> SCANS = new HashMap<>();
	/** Whose turn it is: villagers mid-sweep, in turn order. */
	private static final Deque<Villager> TURNS = new ArrayDeque<>();
	private static final Set<UUID> QUEUED = new HashSet<>();
	private static final Stats STATS = new Stats();
	private static final Set<UUID> VIEWING = new HashSet<>();

	private Surroundings() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Surroundings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SCANS.clear();
			TURNS.clear();
			QUEUED.clear();
			VIEWING.clear();
		});
	}

	// ---- what others ask -----------------------------------------------------------------------------------------------

	/** The best few things {@code v} last saw round it, best first (empty without a fresh sweep). */
	static List<Seen> top(Villager v) {
		Scan s = fresh(v);
		return s == null ? List.of() : s.top;
	}

	/** Everything {@code v} last saw round it, best first (empty without a fresh sweep). */
	static List<Seen> all(Villager v) {
		Scan s = fresh(v);
		return s == null ? List.of() : s.all;
	}

	/** The worst danger {@code v} last saw (a fire, a monster) if it's one to keep clear of, else null. */
	static @Nullable Seen danger(Villager v) {
		Scan s = fresh(v);
		return s == null ? null : s.danger;
	}

	private static @Nullable Scan fresh(Villager v) {
		Scan s = SCANS.get(v.getUUID());
		if (s == null || !s.finished() || v.level().getGameTime() - s.done > FRESH * 2) {
			return null;
		}
		return s;
	}

	// ---- the sweeps ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long began = System.nanoTime();
		if (server.getTickCount() % GATHER_EVERY == 0) {
			gather(server);
		}
		int budget = RAYS_PER_TICK, turns = TURNS.size();
		while (budget > 0 && turns-- > 0) {
			Villager v = TURNS.pollFirst();
			if (v == null) {
				break;
			}
			Scan s = SCANS.get(v.getUUID());
			if (s == null || !v.isAlive() || v.isRemoved() || !(v.level() instanceof ServerLevel level) || !Routines.idle(v)) {
				QUEUED.remove(v.getUUID());
				if (s != null && !s.finished()) {
					// (taken up by something mid-sweep: what it saw so far is dropped, it looks again when it's free)
					s.started = -1L;
				}
				continue;
			}
			int cast = Math.min(Math.min(RAYS_PER_TURN, budget), RAYS.length - s.next);
			for (int i = 0; i < cast; i++) {
				ray(level, v, s, s.next++);
			}
			budget -= cast;
			STATS.rays += cast;
			if (s.next >= RAYS.length) {
				finish(level, v, s);
				QUEUED.remove(v.getUUID());
				STATS.sweeps++;
			} else {
				TURNS.addLast(v);
			}
		}
		// (whoever's turn didn't come this tick waits for the next)
		STATS.waited += TURNS.size() > 0 && budget <= 0 ? TURNS.size() : 0;
		STATS.scanning = Math.max(STATS.scanning, TURNS.size());
		long spent = System.nanoTime() - began;
		STATS.nanos += spent;
		STATS.worst = Math.max(STATS.worst, spent);
		STATS.ticks++;
		if (server.getTickCount() % 20 == 0) {
			STATS.roll();
		}
		if (server.getTickCount() % VIEW_EVERY == 0) {
			view(server);
		}
	}

	/** The villagers round players who are free to look about and haven't a fresh sweep: their turn comes. */
	private static void gather(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			long now = level.getGameTime();
			Set<UUID> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(NEAR_PLAYER), Villager::isAlive)) {
					if (!seen.add(v.getUUID()) || QUEUED.contains(v.getUUID())) {
						continue;
					}
					Scan s = SCANS.computeIfAbsent(v.getUUID(), id -> new Scan());
					s.lastWanted = now;
					if (!Routines.idle(v) || Routines.busy(v)) {
						continue;
					}
					Vec3 eye = v.getEyePosition();
					boolean stale = !s.finished() || now - s.done > FRESH || s.eye.distanceToSqr(eye) > MOVED * MOVED;
					if (stale) {
						s.restart(eye, now);
						QUEUED.add(v.getUUID());
						TURNS.addLast(v);
					}
				}
			}
		}
		long now = server.overworld().getGameTime();
		SCANS.entrySet().removeIf(e -> now - e.getValue().lastWanted > FORGET && !QUEUED.contains(e.getKey()));
	}

	/** One ray of {@code v}'s sweep, from where it looked: each block along it once, till something solid stops it. */
	private static void ray(ServerLevel level, Villager v, Scan s, int index) {
		if (index == 0) {
			s.around = level.getEntities(v, new AABB(s.eye, s.eye).inflate(REACH),
				e -> e.isAlive() && !e.isSpectator() && (e instanceof net.minecraft.world.entity.LivingEntity || e instanceof ItemEntity));
		}
		Vec3 dir = RAYS[index];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		long last = Long.MIN_VALUE;
		double reached = REACH;
		for (double d = STEP; d <= REACH; d += STEP) {
			Vec3 p = s.eye.add(dir.scale(d));
			at.set(p.x, p.y, p.z);
			long key = at.asLong();
			if (key == last) {
				continue;
			}
			last = key;
			// (made, not just loaded: isLoaded is also true of a chunk still generating, and reading that waited on it)
			if (!Loaded.made(level, at)) {
				reached = d;
				break;
			}
			BlockState state = level.getBlockState(at);
			Kind kind = kindOf(level, at, state);
			if (kind != null && !s.blocks.containsKey(key)) {
				BlockPos pos = at.immutable();
				s.blocks.put(key, new Seen(kind, pos, Vec3.atCenterOf(pos), null, s.eye.distanceTo(Vec3.atCenterOf(pos))));
			}
			if (state.isCollisionShapeFullBlock(level, at) || kind == Kind.DOOR && !open(state)) {
				reached = d;
				break;
			}
		}
		s.lengths[index] = (float) reached;
		Vec3 end = s.eye.add(dir.scale(reached));
		for (Entity e : s.around) {
			if (s.beings.containsKey(e.getId()) || !e.isAlive()) {
				continue;
			}
			Kind kind = kindOf(e);
			if (kind != null && e.getBoundingBox().inflate(0.25).clip(s.eye, end).isPresent()) {
				s.beings.put(e.getId(), new Seen(kind, e.blockPosition(), e.position(), e, s.eye.distanceTo(e.position())));
			}
		}
	}

	/** The sweep's done: everything seen is scored for {@code v}, best first, and the best few and the worst danger noted. */
	private static void finish(ServerLevel level, Villager v, Scan s) {
		s.done = level.getGameTime();
		s.around = List.of();
		List<Seen> all = new ArrayList<>(s.blocks.values());
		all.addAll(s.beings.values());
		Ctx c = new Ctx(level, v);
		for (Seen seen : all) {
			seen.score = score(c, seen);
		}
		// (a fire or a monster seen sours whatever is near it)
		for (Seen danger : all) {
			if (!danger.kind.danger() || danger.score >= 0F) {
				continue;
			}
			for (Seen other : all) {
				if (other != danger && !other.kind.danger() && other.score > 0F && other.at.distanceToSqr(danger.at) < DANGER_NEAR * DANGER_NEAR) {
					other.score += danger.score * DANGER_SPILL;
				}
			}
		}
		all.sort(Comparator.comparingDouble((Seen x) -> -x.score));
		s.all = all;
		List<Seen> top = new ArrayList<>();
		Seen worst = null;
		for (Seen seen : all) {
			if (seen.score > 0F && top.size() < TOP && !seen.kind.danger()) {
				top.add(seen);
			}
			if (seen.kind.danger() && seen.score < DANGER && (worst == null || seen.score < worst.score)) {
				worst = seen;
			}
		}
		s.top = top;
		s.danger = worst;
	}

	// ---- what a ray finds ------------------------------------------------------------------------------------------------

	/** What the block at {@code p} is to a villager, or null if nothing. */
	static @Nullable Kind kindOf(ServerLevel level, BlockPos p, BlockState s) {
		if (s.isAir()) {
			return null;
		}
		if (s.getFluidState().is(FluidTags.LAVA) || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS)
			|| s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.TNT)) {
			return Kind.HAZARD;
		}
		if (s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource() || s.is(Blocks.WATER_CAULDRON)) {
			return Kind.WATER;
		}
		if (s.getBlock() instanceof BedBlock) {
			return Kind.BED;
		}
		if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER || s.getBlock() instanceof FenceGateBlock) {
			return Kind.DOOR;
		}
		if (s.getBlock() instanceof SweetBerryBushBlock && s.getValue(SweetBerryBushBlock.AGE) >= 2 || CaveVines.hasGlowBerries(s)
			|| s.getBlock() instanceof CakeBlock) {
			return Kind.FOOD;
		}
		if (PoiTypes.hasPoi(s) && PoiTypes.forState(s).map(h -> h.is(PoiTypeTags.ACQUIRABLE_JOB_SITE)).orElse(false)) {
			return Kind.WORKSTATION;
		}
		if (s.getBlock() instanceof ChestBlock || s.getBlock() instanceof BarrelBlock) {
			return Kind.CONTAINER;
		}
		return null;
	}

	/** What a being is to a villager, or null if nothing. */
	static @Nullable Kind kindOf(Entity e) {
		if (e instanceof ItemEntity item) {
			return item.getItem().has(DataComponents.FOOD) ? Kind.FOOD : null;
		}
		if (e instanceof Villager) {
			return Kind.PERSON;
		}
		if (e instanceof ServerPlayer p) {
			return p.isCreative() || p.isInvisible() ? null : Kind.STRANGER;
		}
		if (e instanceof Enemy) {
			return Kind.FOE;
		}
		return e instanceof Animal ? Kind.ANIMAL : null;
	}

	private static boolean open(BlockState s) {
		return s.hasProperty(BlockStateProperties.OPEN) && s.getValue(BlockStateProperties.OPEN);
	}

	// ---- what it's worth -------------------------------------------------------------------------------------------------

	/** Who's looking: their nature, needs (0 to 1), the hour, their own bed and job block, and the realm they live in. */
	private static final class Ctx {
		final ServerLevel level;
		final Villager v;
		final Temperaments.@Nullable Temperament t;
		final float hunger, thirst, boredom;
		final long time;
		final boolean evening;
		final @Nullable BlockPos home, job;
		final @Nullable Faction realm;

		Ctx(ServerLevel level, Villager v) {
			this.level = level;
			this.v = v;
			this.t = Temperaments.of(v);
			this.hunger = Needs.get(v, Needs.Need.HUNGER) / 100F;
			this.thirst = Needs.get(v, Needs.Need.THIRST) / 100F;
			this.boredom = Needs.get(v, Needs.Need.BOREDOM) / 100F;
			this.time = Royals.timeOfDay(level);
			this.evening = this.time >= Routines.EVENING && this.time < 23000L;
			GlobalPos home = McaCompat.home(v).orElse(null);
			if (home == null) {
				Optional<GlobalPos> bed = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
				home = bed != null ? bed.orElse(null) : null;
			}
			this.home = home != null && home.dimension() == level.dimension() ? home.pos() : null;
			Optional<GlobalPos> job = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE);
			this.job = job != null && job.isPresent() && job.get().dimension() == level.dimension() ? job.get().pos() : null;
			this.realm = Factions.realmNear(level.getServer(), v.blockPosition(), Routines.WATCHED);
		}

		boolean is(Temperaments.Temperament which) {
			return this.t == which;
		}
	}

	/**
	 * What {@code seen} is worth to the one looking: above nothing, something they'd go and do; below, something to keep clear
	 * of. Each kind starts from the need or the hour that draws them to it, their temperament adds or takes away, and the
	 * farther it is the less it counts ({@link #HALF_AT}).
	 */
	private static float score(Ctx c, Seen seen) {
		float s = switch (seen.kind) {
			case FOOD -> c.hunger * 10F + (c.is(Temperaments.Temperament.GREEDY) ? 1.5F : 0F) - (c.is(Temperaments.Temperament.PROUD) && seen.entity != null ? 3F : 0F);
			case WATER -> c.thirst * 10F + (near(c.home, seen.pos, 8.0) ? 1F : 0F);
			case PERSON -> person(c, seen);
			case ANIMAL -> c.boredom * 4F + switch (c.t == null ? Temperaments.Temperament.DUTIFUL : c.t) {
				case KINDHEARTED -> 3F;
				case CHEERFUL -> 1.5F;
				case PROUD, SPITEFUL -> -2F;
				default -> 0F;
			} - (seen.entity instanceof net.minecraft.world.entity.animal.equine.AbstractHorse h && h.isTamed() ? 10F : 0F);
			case STRANGER -> stranger(c, seen);
			case CONTAINER -> c.boredom * 3F + (c.is(Temperaments.Temperament.GREEDY) ? 2F : 0F) + (c.is(Temperaments.Temperament.DUTIFUL) ? 1F : 0F)
				+ (near(c.home, seen.pos, 8.0) ? 1F : -1F);
			case WORKSTATION -> seen.pos.equals(c.job) ? (c.time >= Routines.WORK_FROM && c.time < Routines.WORK_TO ? 8F : 1F)
				+ (c.is(Temperaments.Temperament.DUTIFUL) ? 2F : 0F) - (c.is(Temperaments.Temperament.GLOOMY) ? 1F : 0F)
				: c.boredom * 2.5F + (near(c.home, seen.pos, 8.0) ? 1F : 0F)
					+ (c.level.getBlockState(seen.pos).is(Blocks.LECTERN) && (c.is(Temperaments.Temperament.DEVOUT) || c.is(Temperaments.Temperament.GLOOMY)) ? 2F : 0F);
			case BED -> !near(c.home, seen.pos, 2.5) ? 0F : c.evening ? 3F + (c.is(Temperaments.Temperament.GLOOMY) ? 3F : 0F)
				+ (c.is(Temperaments.Temperament.TIMID) ? 1F : 0F) : c.is(Temperaments.Temperament.GLOOMY) ? 1F : 0F;
			case DOOR -> {
				BlockState st = c.level.getBlockState(seen.pos);
				// (a door left open at dusk: the careful shut it)
				yield !c.evening || !open(st) ? 0F : 2F + (c.is(Temperaments.Temperament.SUSPICIOUS) ? 4F : 0F)
					+ (c.is(Temperaments.Temperament.DUTIFUL) || c.is(Temperaments.Temperament.TIMID) ? 2F : 0F);
			}
			case HAZARD -> hazard(c, seen);
			case FOE -> -8F + (Temperaments.fearless(c.v) ? 5F : 0F) + (c.is(Temperaments.Temperament.HOTHEADED) ? 2F : 0F)
				- (c.is(Temperaments.Temperament.TIMID) ? 5F : 0F);
		};
		return (float) (s / (1.0 + seen.distance / (seen.kind == Kind.HAZARD ? HAZARD_HALF_AT : HALF_AT)));
	}

	/** Fire, lava and powder kegs badly; a cactus, a wither rose, powder snow or a magma block only a little; the timid more, the fearless less. */
	private static float hazard(Ctx c, Seen seen) {
		BlockState st = c.level.getBlockState(seen.pos);
		float bad = st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE) || st.is(Blocks.TNT) || st.getFluidState().is(FluidTags.LAVA) ? 6F : 2F;
		if (c.is(Temperaments.Temperament.TIMID)) {
			bad *= 1.8F;
		} else if (Temperaments.fearless(c.v)) {
			bad *= 0.5F;
		}
		return -bad;
	}

	/** Another villager: boredom draws them to company, and who it is: a friend more, one they can't stand not at all. */
	private static float person(Ctx c, Seen seen) {
		if (!(seen.entity instanceof Villager other) || other.isSleeping() || Routines.busy(other)) {
			return 0F;
		}
		int regard = Neighbours.regard(c.v, other);
		if (regard <= Neighbours.DISLIKE) {
			return c.is(Temperaments.Temperament.HOTHEADED) || c.is(Temperaments.Temperament.SPITEFUL) ? -1F : 0F;
		}
		float s = c.boredom * 6F + regard / 25F;
		if (c.t != null) {
			s += switch (c.t) {
				case CHEERFUL -> 2.5F;
				case KINDHEARTED -> 1.5F;
				case GLOOMY -> -2F;
				case SUSPICIOUS -> -0.5F;
				case SPITEFUL -> regard >= Neighbours.LIKE ? 0F : -2F;
				default -> 0F;
			};
		}
		return s;
	}

	/** A player: a stranger to their realm is eyed by the suspicious and avoided by the timid; one they know is nothing to them. */
	private static float stranger(Ctx c, Seen seen) {
		if (!(seen.entity instanceof ServerPlayer p) || c.realm == null || Reputation.get(p, c.realm.id()) >= Routines.STRANGER_REP) {
			return 0F;
		}
		return c.boredom * 2F + (c.t == null ? 0F : switch (c.t) {
			case SUSPICIOUS -> 5F;
			case PROUD, DUTIFUL -> 1.5F;
			case CHEERFUL -> 1F;
			case TIMID -> -4F;
			default -> 0F;
		});
	}

	private static boolean near(@Nullable BlockPos a, BlockPos b, double within) {
		return a != null && a.closerThan(b, within);
	}

	// ---- the rays ------------------------------------------------------------------------------------------------------

	private static Vec3[] rays() {
		List<Vec3> out = new ArrayList<>();
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					if (x != 0 || y != 0 || z != 0) {
						out.add(new Vec3(x, y, z).normalize());
					}
				}
			}
		}
		// (and between the cube's eight ways round at eye level, eight more: most of what they use is at their own height)
		for (int i = 0; i < 8; i++) {
			double a = Math.PI / 8.0 + i * Math.PI / 4.0;
			out.add(new Vec3(Math.cos(a), 0.0, Math.sin(a)));
		}
		return out.toArray(new Vec3[0]);
	}

	// ---- the dev view --------------------------------------------------------------------------------------------------

	/** Each viewer is sent the sweeps of the villagers round them, and the cost; one who stops viewing is sent an empty view. */
	private static void view(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!NpcEyes.mayView(player)) {
				if (VIEWING.remove(player.getUUID())) {
					ServerPlayNetworking.send(player, View.EMPTY);
				}
				continue;
			}
			VIEWING.add(player.getUUID());
			List<Npc> npcs = new ArrayList<>();
			List<Villager> round = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(VIEW_RANGE), Villager::isAlive);
			round.sort(Comparator.comparingDouble(player::distanceToSqr));
			// (the one they're spectating or have locked the view onto first, however far)
			Villager held = player.getCamera() instanceof Villager c && c.isAlive() ? c : NpcEyes.focused(player) instanceof Villager f ? f : null;
			if (held != null) {
				round.remove(held);
				round.add(0, held);
			}
			for (Villager v : round) {
				Scan s = SCANS.get(v.getUUID());
				if (s == null || s.started < 0L) {
					continue;
				}
				List<Hit> hits = new ArrayList<>();
				List<Seen> shown = s.finished() ? s.all : new ArrayList<>(s.blocks.values());
				if (!s.finished()) {
					shown.addAll(s.beings.values());
				}
				for (Seen seen : shown) {
					Vec3 at = seen.entity != null ? seen.entity.position().add(0.0, seen.entity.getBbHeight() + 0.3, 0.0) : seen.at;
					hits.add(new Hit(seen.kind.ordinal(), (float) at.x, (float) at.y, (float) at.z, seen.score, s.top.contains(seen)));
				}
				String room = Homemaking.doing(v);
				if (room == null) {
					room = Pleas.doing(v);
				}
				String why = room != null ? room : !s.finished() ? "" : s.top.isEmpty() ? (s.danger != null ? "-" + s.danger.kind.key() : "")
					: s.top.get(0).kind.key();
				npcs.add(new Npc(v.getId(), (float) s.eye.x, (float) s.eye.y, (float) s.eye.z, s.lengths.clone(), s.next, s.finished(), hits, why));
				if (npcs.size() >= VIEW_MOST) {
					break;
				}
			}
			ServerPlayNetworking.send(player, new View(npcs, STATS.lastRays, STATS.lastTicks, STATS.lastNanos, STATS.lastWorst, STATS.lastSweeps,
				STATS.lastWaited, STATS.lastScanning, RAYS_PER_TICK));
		}
	}

	/** A thing seen in the dev view: its kind (ordinal of {@link Kind}), where, its score, and whether it's among the best few. */
	public record Hit(int kind, float x, float y, float z, float score, boolean top) {
	}

	/** A villager's sweep in the dev view: who, its eyes, how far each ray reached (0: not cast yet), how far along, what it saw, its pick. */
	public record Npc(int id, float x, float y, float z, float[] lengths, int cast, boolean done, List<Hit> hits, String pick) {
	}

	/**
	 * Server → an operator spectator (or anyone in a dev game): the sweeps round them, and the scanner's cost in the last
	 * second: rays, ticks, time (nanoseconds), its longest tick, sweeps finished, turns that waited on the budget, the most
	 * villagers mid-sweep at once, and the budget a tick.
	 */
	public record View(List<Npc> npcs, int rays, int ticks, long nanos, long worst, int sweeps, int waited, int scanning, int budget)
		implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(JaymosKingdoms.id("scan_view"));
		public static final View EMPTY = new View(List.of(), 0, 1, 0L, 0L, 0, 0, 0, RAYS_PER_TICK);
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = CustomPacketPayload.codec(View::write, View::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(this.npcs.size());
			for (Npc n : this.npcs) {
				buf.writeVarInt(n.id());
				buf.writeFloat(n.x());
				buf.writeFloat(n.y());
				buf.writeFloat(n.z());
				buf.writeVarInt(n.lengths().length);
				for (float l : n.lengths()) {
					buf.writeFloat(l);
				}
				buf.writeVarInt(n.cast());
				buf.writeBoolean(n.done());
				buf.writeVarInt(n.hits().size());
				for (Hit h : n.hits()) {
					buf.writeVarInt(h.kind());
					buf.writeFloat(h.x());
					buf.writeFloat(h.y());
					buf.writeFloat(h.z());
					buf.writeFloat(h.score());
					buf.writeBoolean(h.top());
				}
				buf.writeUtf(n.pick());
			}
			buf.writeVarInt(this.rays);
			buf.writeVarInt(this.ticks);
			buf.writeVarLong(this.nanos);
			buf.writeVarLong(this.worst);
			buf.writeVarInt(this.sweeps);
			buf.writeVarInt(this.waited);
			buf.writeVarInt(this.scanning);
			buf.writeVarInt(this.budget);
		}

		private static View read(RegistryFriendlyByteBuf buf) {
			int count = buf.readVarInt();
			List<Npc> npcs = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				int id = buf.readVarInt();
				float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat();
				float[] lengths = new float[buf.readVarInt()];
				for (int j = 0; j < lengths.length; j++) {
					lengths[j] = buf.readFloat();
				}
				int cast = buf.readVarInt();
				boolean done = buf.readBoolean();
				int hitCount = buf.readVarInt();
				List<Hit> hits = new ArrayList<>(hitCount);
				for (int j = 0; j < hitCount; j++) {
					hits.add(new Hit(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean()));
				}
				npcs.add(new Npc(id, x, y, z, lengths, cast, done, hits, buf.readUtf()));
			}
			return new View(npcs, buf.readVarInt(), buf.readVarInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(),
				buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}
}
