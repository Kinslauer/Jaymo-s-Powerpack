package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ButterfingersCompat;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The rooftop camps (Andy, 2026-12-18: "everyone should avoid the streets as they easily get overrun, instead they use the
 * buildings for shelter, and encampments on rooftops where it is hardest for zombies to reach"; his picks on the question
 * page: about one camp every {@link #CELL} blocks, three crews of survivors and the Frostborn troopers' outposts).
 * <p>
 * <b>Where.</b> The city is cut into {@link #CELL}-block squares; most ({@link #CHANCE}) have a camp near a spot fixed by
 * the square ({@link #anchor}), whose crew is fixed by it too ({@link #CREW_WEIGHTS}). Once a player comes within
 * {@link #BUILD_NEAR} and the ruins round it are done, the nearest flat roof that will do ({@link #find}: high off the
 * street, big enough, with room to stand) gets the camp, remembered on the spot's chunk ({@link #ROOF}). An old holdout
 * (the ground-floor ones, {@link FutureHoldouts}) gets one over its building too ({@link #overHoldout}).
 * <p>
 * <b>A camp</b> ({@link #build}): a fire (a soul fire for the troopers), a ring of sandbags and scrap round the roof's edge,
 * tarps in the crew's colour over beds, a lookout on a crate with a rifle, rain catchers, crop planters, stores, a radio
 * (a note block with a chain for an aerial), the crew's flag, a rope pulley over the edge, a signal fire lit at night
 * ({@link #keep}), a notice board (a lectern, {@link FutureCampLife#board}), Butterfingers' turrets where there are any,
 * plank, rope and ladder bridges to the roofs round it ({@link #bridges}), the ladder up pulled out of reach of the
 * street, the ground floor's doors and windows barricaded ({@link #barricade}), the top floor lived in (beds, stores, a
 * stove), a stash hidden under a carpet in the roof, and a painted warning or two down on the street walls.
 * <p>
 * <b>Its state</b> ({@link Roof#state}): held by its crew; overrun by the dead (burnt tents, the fire out, the last
 * entries left on the board); or empty, cleared of the dead by a traveller, and taken by the crew that traveller stands
 * best with half a day later ({@link #RESETTLE}). A held camp down to {@link #FEW} people takes in more once a day; one
 * with nobody left becomes the dead's if they are on the roof, else empty. Raids that change hands: {@link FutureRaids}.
 */
public final class FutureRoofs {
	/** A bridge from a camp's roof: where it starts (the first block out from the roof), which way, and how long. */
	public record Bridge(BlockPos from, Direction way, int length) {
		public static final Codec<Bridge> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("from").forGetter(Bridge::from),
			Direction.CODEC.fieldOf("way").forGetter(Bridge::way),
			Codec.INT.fieldOf("length").forGetter(Bridge::length)).apply(i, Bridge::new));

		/** The far end: the first block of the other roof. */
		BlockPos far() {
			return this.from.relative(this.way, this.length);
		}
	}

	/** A camp: its fire (on the roof), the street's height, its roof's bounds, crew, state and when it changed, and its fittings. */
	public record Roof(BlockPos fire, int street, BlockPos min, BlockPos max, String crew, int state, long changed, long refilled,
		BlockPos board, BlockPos radio, BlockPos signal, String claim, List<Bridge> bridges) {
		public static final Codec<Roof> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("fire").forGetter(Roof::fire),
			Codec.INT.fieldOf("street").forGetter(Roof::street),
			BlockPos.CODEC.fieldOf("min").forGetter(Roof::min),
			BlockPos.CODEC.fieldOf("max").forGetter(Roof::max),
			Codec.STRING.fieldOf("crew").forGetter(Roof::crew),
			Codec.INT.fieldOf("state").forGetter(Roof::state),
			Codec.LONG.fieldOf("changed").forGetter(Roof::changed),
			Codec.LONG.fieldOf("refilled").forGetter(Roof::refilled),
			BlockPos.CODEC.fieldOf("board").forGetter(Roof::board),
			BlockPos.CODEC.fieldOf("radio").forGetter(Roof::radio),
			BlockPos.CODEC.fieldOf("signal").forGetter(Roof::signal),
			Codec.STRING.fieldOf("claim").forGetter(Roof::claim),
			Bridge.CODEC.listOf().fieldOf("bridges").forGetter(Roof::bridges)).apply(i, Roof::new));

		public FutureCrews.Crew crewOf() {
			FutureCrews.Crew c = FutureCrews.Crew.of(this.crew);
			return c == null ? FutureCrews.Crew.HOLDOUT : c;
		}

		/** The roof's standing height (the fire's). */
		public int top() {
			return this.fire.getY();
		}

		Roof with(String crew, int state, long changed, String claim) {
			return new Roof(this.fire, this.street, this.min, this.max, crew, state, changed, this.refilled, this.board, this.radio, this.signal, claim, this.bridges);
		}

		Roof refilledAt(long when) {
			return new Roof(this.fire, this.street, this.min, this.max, this.crew, this.state, this.changed, when, this.board, this.radio, this.signal, this.claim, this.bridges);
		}

		Roof cut(List<Bridge> left) {
			return new Roof(this.fire, this.street, this.min, this.max, this.crew, this.state, this.changed, this.refilled, this.board, this.radio, this.signal, this.claim, left);
		}

		/** Whether ({@code x}, {@code z}) is over this roof's bounds. */
		boolean over(double x, double z) {
			return x >= this.min.getX() && x < this.max.getX() + 1 && z >= this.min.getZ() && z < this.max.getZ() + 1;
		}
	}

	public static final int HELD = 0, OVERRUN = 1, EMPTY = 2;

	/** On a square's spot chunk (or an old holdout's): its rooftop camp. */
	public static final AttachmentType<Roof> ROOF = AttachmentRegistry.create(JaymosPowers.id("future_roof"),
		builder -> builder.persistent(Roof.CODEC));
	/** On a square's spot chunk: looked at, and no roof near would do. */
	public static final AttachmentType<Boolean> NONE_FIT = AttachmentRegistry.create(JaymosPowers.id("future_roof_none"),
		builder -> builder.persistent(Codec.BOOL));

	/** The squares' size and the share with a camp; a spot sits this far in from the square's edges. */
	static final int CELL = 128;
	static final float CHANCE = 0.85F;
	static final int MARGIN = 24;
	/** Out of 100: a square's crew. Holdouts, militia, raiders, troopers. */
	static final int[] CREW_WEIGHTS = {35, 25, 25, 15};
	/** Out of 100: camps the dead had already taken before anyone came (traces to find). */
	static final int FOUND_OVERRUN = 15;
	/** A camp is raised once a player is this near its spot (blocks). */
	static final double BUILD_NEAR = 112.0;
	/** How far round the spot a roof is looked for, and how far apart the looks are (blocks). */
	static final int SEARCH = 28, SEARCH_STEP = 3, TRIES = 10;
	/** A roof: this much higher than the street at least, and no more than this; this many standing columns at least; flood-fill cap. */
	static final int MIN_RISE = 7, MAX_RISE = 48, MIN_AREA = 42, MAX_AREA = 900;
	/** Bridges: the most from one camp, the widest gap one spans (blocks), the most a far roof may be off level. */
	static final int MAX_BRIDGES = 3, MAX_GAP = 10, BRIDGE_STEP = 1;
	/** The ladder up stops this far over the street: pulled up, out of the dead's reach. */
	static final int LADDER_CLEAR = 4;
	/** How many live in a camp at first (people; troopers), newcomers when it's down to {@link #FEW}, at most once in {@link #REFILL}. */
	static final int PEOPLE_MIN = 4, PEOPLE_MAX = 6, TROOPS_MIN = 3, TROOPS_MAX = 5, FEW = 1, NEWCOMERS = 2;
	static final long REFILL = 24000L;
	/** People are counted this far round the fire (and this far up and down). */
	static final double COUNT_RANGE = 20.0, COUNT_HEIGHT = 14.0;
	/** An empty camp is taken by the crew that cleared it this long after (ticks): half a day. */
	static final long RESETTLE = 12000L;
	/** A camp's checks with nobody in it, in a row, before it's taken as lost (the checks are 2 s apart). */
	static final int EMPTY_CHECKS = 3;

	/** The loaded camps, by their chunk. */
	private static final Map<Long, Roof> LOADED = new HashMap<>();
	/** Checks in a row a camp has had nobody in it. */
	private static final Map<Long, Integer> NOBODY = new HashMap<>();

	private FutureRoofs() {
	}

	static void init() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (level.dimension() == Future.FUTURE) {
				Roof roof = chunk.getAttached(ROOF);
				if (roof != null) {
					LOADED.put(chunk.getPos().pack(), roof);
				}
			}
		});
		ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
			if (level.dimension() == Future.FUTURE) {
				LOADED.remove(chunk.getPos().pack());
				NOBODY.remove(chunk.getPos().pack());
				FutureCampLife.forget(chunk.getPos().pack());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			NOBODY.clear();
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			// a camp's beds are for its own and those it trusts
			if (!(world instanceof ServerLevel level) || level.dimension() != Future.FUTURE || !(player instanceof ServerPlayer sp)
				|| !(level.getBlockState(hit.getBlockPos()).getBlock() instanceof BedBlock) || sp.isCreative()) {
				return InteractionResult.PASS;
			}
			Roof roof = at(hit.getBlockPos());
			if (roof == null || roof.state() != HELD || !roof.crewOf().people() || FutureCrews.trusted(sp, roof.crewOf())) {
				return InteractionResult.PASS;
			}
			Mob near = nearestPerson(level, roof, sp.position());
			if (near != null) {
				FutureSurvivors.say(level, sp, near, "keep_out");
			}
			return InteractionResult.FAIL;
		});
	}

	// ---------------------------------------------------------------- finding them

	/** The loaded camps. */
	static Collection<Map.Entry<Long, Roof>> loaded() {
		return LOADED.entrySet();
	}

	/** The loaded camp whose bounds (and a little round them) hold {@code pos}, or null. */
	static @Nullable Roof at(BlockPos pos) {
		for (Roof roof : LOADED.values()) {
			if (roof.over(pos.getX() + 0.5, pos.getZ() + 0.5) && pos.getY() >= roof.street() - 2 && pos.getY() <= roof.top() + 6) {
				return roof;
			}
		}
		return null;
	}

	/** The key of the loaded camp whose fire is {@code fire}, or null. */
	static @Nullable Long keyOf(BlockPos fire) {
		for (Map.Entry<Long, Roof> e : LOADED.entrySet()) {
			if (e.getValue().fire().equals(fire)) {
				return e.getKey();
			}
		}
		return null;
	}

	static @Nullable Roof get(long key) {
		return LOADED.get(key);
	}

	/** Saves a camp's new record on its chunk (if loaded) and in the index. */
	static void save(ServerLevel level, long key, Roof roof) {
		ChunkPos pos = ChunkPos.unpack(key);
		if (level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk) {
			chunk.setAttached(ROOF, roof);
			chunk.markUnsaved();
			LOADED.put(key, roof);
		}
	}

	/** The spot of square ({@code cellX}, {@code cellZ}) and its crew, or null if it has no camp. */
	static @Nullable Spot anchor(ServerLevel level, int cellX, int cellZ) {
		long h = level.getSeed() ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL ^ 0x524F4F4653L;
		RandomSource random = RandomSource.create(h);
		if (random.nextFloat() >= CHANCE) {
			return null;
		}
		int x = cellX * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		int z = cellZ * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		int roll = random.nextInt(100), crew = 0;
		for (int sum = CREW_WEIGHTS[0]; roll >= sum && crew < CREW_WEIGHTS.length - 1; sum += CREW_WEIGHTS[++crew]) {
		}
		return new Spot(new BlockPos(x, 0, z), FutureCrews.Crew.values()[crew], random.nextInt(100) < FOUND_OVERRUN);
	}

	record Spot(BlockPos pos, FutureCrews.Crew crew, boolean overrun) {
	}

	/** With the hordes' check (every 2 s for each player in the future): raises the camps near {@code player}, and keeps them. */
	static void check(ServerLevel level, ServerPlayer player) {
		int cx = Math.floorDiv(player.getBlockX(), CELL), cz = Math.floorDiv(player.getBlockZ(), CELL);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				Spot spot = anchor(level, cx + dx, cz + dz);
				if (spot == null || TinkererWorkshop.near(level, spot.pos(), TinkererWorkshop.KEEP_CLEAR)
					|| Mth.square(spot.pos().getX() + 0.5 - player.getX()) + Mth.square(spot.pos().getZ() + 0.5 - player.getZ()) > BUILD_NEAR * BUILD_NEAR) {
					continue;
				}
				ChunkPos pos = ChunkPos.containing(spot.pos());
				if (!(level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk)) {
					continue;
				}
				Roof roof = chunk.getAttached(ROOF);
				if (roof == null && !Boolean.TRUE.equals(chunk.getAttached(NONE_FIT)) && FutureHoldouts.ready(level, pos)) {
					int street = FutureHoldouts.street(level, spot.pos());
					roof = raise(level, chunk, spot.pos(), street, spot.crew(), spot.overrun());
					if (roof == null) {
						chunk.setAttached(NONE_FIT, true);
						chunk.markUnsaved();
					}
				}
			}
		}
		// every loaded camp near this player is looked to
		for (Map.Entry<Long, Roof> e : new ArrayList<>(LOADED.entrySet())) {
			Roof roof = e.getValue();
			if (player.distanceToSqr(Vec3.atCenterOf(roof.fire())) < BUILD_NEAR * BUILD_NEAR) {
				keep(level, e.getKey(), roof, player);
			}
		}
	}

	/** An old holdout ({@link FutureHoldouts}) gets a rooftop camp of its own people over its building, once. */
	static void overHoldout(ServerLevel level, LevelChunk chunk, FutureHoldouts.Holdout holdout) {
		if (chunk.getAttached(ROOF) != null || Boolean.TRUE.equals(chunk.getAttached(NONE_FIT))) {
			return;
		}
		int street = holdout.core().getY();
		if (raise(level, chunk, holdout.core(), street, FutureCrews.Crew.HOLDOUT, false) == null) {
			chunk.setAttached(NONE_FIT, true);
			chunk.markUnsaved();
		}
	}

	// ---------------------------------------------------------------- the roof

	/** A flat roof: its standing height, its columns (packed x/z), and the middle column. */
	record Footprint(int y, Set<Long> columns, BlockPos middle, BlockPos min, BlockPos max) {
		boolean has(int x, int z) {
			return this.columns.contains(col(x, z));
		}
	}

	static long col(int x, int z) {
		return ((long)x << 32) ^ (z & 0xFFFFFFFFL);
	}

	/** Standing room on a roof at height {@code y}: the top there, firm under, two clear over. */
	static boolean stand(ServerLevel level, int x, int y, int z) {
		BlockPos floor = new BlockPos(x, y - 1, z);
		return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) && FutureHoldouts.clear(level, floor.above())
			&& FutureHoldouts.clear(level, floor.above(2));
	}

	static int top(ServerLevel level, int x, int z) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
	}

	/** The nearest roof round {@code spot} that will hold a camp, or null. */
	static @Nullable Footprint find(ServerLevel level, BlockPos spot, int street) {
		List<BlockPos> candidates = new ArrayList<>();
		for (int x = -SEARCH; x <= SEARCH; x += SEARCH_STEP) {
			for (int z = -SEARCH; z <= SEARCH; z += SEARCH_STEP) {
				int wx = spot.getX() + x, wz = spot.getZ() + z;
				int y = top(level, wx, wz);
				if (y >= street + MIN_RISE && y <= street + MAX_RISE && stand(level, wx, y, wz)) {
					candidates.add(new BlockPos(wx, y, wz));
				}
			}
		}
		candidates.sort((a, b) -> Double.compare(a.distSqr(spot.atY(a.getY())), b.distSqr(spot.atY(b.getY()))));
		Set<Long> seen = new HashSet<>();
		int tries = 0;
		for (BlockPos c : candidates) {
			if (seen.contains(col(c.getX(), c.getZ())) || ++tries > TRIES) {
				continue;
			}
			Footprint f = fill(level, c);
			seen.addAll(f.columns());
			if (f.columns().size() >= MIN_AREA && roomy(f)) {
				return f;
			}
		}
		return null;
	}

	/** The roof's columns at {@code start}'s height, joined side to side, with standing room. */
	private static Footprint fill(ServerLevel level, BlockPos start) {
		int y = start.getY();
		Set<Long> cols = new HashSet<>();
		ArrayDeque<long[]> queue = new ArrayDeque<>();
		queue.add(new long[] {start.getX(), start.getZ()});
		cols.add(col(start.getX(), start.getZ()));
		int minX = start.getX(), maxX = minX, minZ = start.getZ(), maxZ = minZ;
		long sx = 0, sz = 0;
		while (!queue.isEmpty() && cols.size() < MAX_AREA) {
			long[] at = queue.poll();
			int x = (int)at[0], z = (int)at[1];
			sx += x;
			sz += z;
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minZ = Math.min(minZ, z);
			maxZ = Math.max(maxZ, z);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				int nx = x + d.getStepX(), nz = z + d.getStepZ();
				long k = col(nx, nz);
				if (!cols.contains(k) && com.jaymospowers.core.Loaded.made(level, nx, nz) && top(level, nx, nz) == y && stand(level, nx, y, nz)) {
					cols.add(k);
					queue.add(new long[] {nx, nz});
				}
			}
		}
		int n = Math.max(1, cols.size());
		BlockPos middle = new BlockPos((int)(sx / n), y, (int)(sz / n));
		// the middle column nearest the average that is on the roof, two in from every side
		BlockPos best = middle;
		double bestD = Double.MAX_VALUE;
		for (long k : cols) {
			int x = (int)(k >> 32), z = (int)k;
			if (!inner(cols, x, z, 2)) {
				continue;
			}
			double d = Mth.square(x - middle.getX()) + Mth.square(z - middle.getZ());
			if (d < bestD) {
				bestD = d;
				best = new BlockPos(x, y, z);
			}
		}
		return new Footprint(y, cols, best, new BlockPos(minX, y, minZ), new BlockPos(maxX, y, maxZ));
	}

	/** {@code r} columns all round ({@code x}, {@code z}) are on the roof. */
	private static boolean inner(Set<Long> cols, int x, int z, int r) {
		for (int a = -r; a <= r; a++) {
			for (int b = -r; b <= r; b++) {
				if (!cols.contains(col(x + a, z + b))) {
					return false;
				}
			}
		}
		return true;
	}

	/** The middle has two clear columns all round it (room for the fire and people round it). */
	private static boolean roomy(Footprint f) {
		return inner(f.columns(), f.middle().getX(), f.middle().getZ(), 2);
	}

	// ---------------------------------------------------------------- raising one

	/** Raises a camp of {@code crew} on the roof nearest {@code spot}, saved on {@code chunk}; null if no roof would do. */
	static @Nullable Roof raise(ServerLevel level, LevelChunk chunk, BlockPos spot, int street, FutureCrews.Crew crew, boolean overrun) {
		Footprint f = find(level, spot, street);
		if (f == null) {
			return null;
		}
		RandomSource random = RandomSource.create(spot.asLong() ^ level.getSeed() ^ 0x524F4F46L);
		Layout layout = new Layout(level, f, crew, random);
		layout.build();
		List<Bridge> bridges = bridges(level, f, random);
		barricade(level, f, street, crew, random);
		layout.ladderUp(street);
		BlockPos floor = layout.livedIn(street);
		warnings(level, f, street, crew, random);
		long now = level.getGameTime();
		Roof roof = new Roof(f.middle(), street, f.min(), f.max(), crew.id, overrun ? OVERRUN : HELD, now, now, layout.board, layout.radio,
			layout.signal, "", bridges);
		chunk.setAttached(ROOF, roof);
		chunk.markUnsaved();
		long key = chunk.getPos().pack();
		LOADED.put(key, roof);
		if (overrun) {
			fall(level, roof, random);
			// and the dead that took it still up there
			int dead = 3 + random.nextInt(3);
			for (int i = 0; i < dead; i++) {
				BlockPos at = layout.free(f.middle().getX() + random.nextInt(7) - 3, f.middle().getZ() + random.nextInt(7) - 3, 3);
				if (at != null) {
					FutureFerals.spawn(level, at.getX(), at.getY(), at.getZ(), level.getRandom());
				}
			}
			return roof;
		}
		garrison(level, roof, floor, layout.lookout, random, crew == FutureCrews.Crew.TROOPERS ? TROOPS_MIN + random.nextInt(TROOPS_MAX - TROOPS_MIN + 1)
			: PEOPLE_MIN + random.nextInt(PEOPLE_MAX - PEOPLE_MIN + 1), true);
		if (crew.people() && ButterfingersCompat.item("sentry_turret") != null) {
			layout.turrets();
		}
		return roof;
	}

	/** The camp's people (or troopers): a leader, a lookout on his crate, one or two on the floor below if lived in, the rest by the fire. */
	static void garrison(ServerLevel level, Roof roof, @Nullable BlockPos floor, @Nullable BlockPos lookout, RandomSource random, int count, boolean leader) {
		FutureCrews.Crew crew = roof.crewOf();
		BlockPos fire = roof.fire();
		for (int i = 0; i < count; i++) {
			BlockPos home = fire;
			Vec3 at = Vec3.atBottomCenterOf(fire).add(random.nextInt(5) - 2, 0.0, random.nextInt(5) - 2);
			if (!FutureHoldouts.clear(level, BlockPos.containing(at)) || !FutureHoldouts.clear(level, BlockPos.containing(at).above())) {
				at = Vec3.atBottomCenterOf(fire.offset(1, 0, 0));
			}
			boolean post = i == 1 && lookout != null;
			if (post) {
				home = lookout;
				at = Vec3.atBottomCenterOf(lookout);
			} else if (i >= 2 && i <= 3 && floor != null && crew.people()) {
				home = floor;
				at = Vec3.atBottomCenterOf(floor);
			}
			Mob man;
			if (crew == FutureCrews.Crew.TROOPERS) {
				man = FutureTroopers.make(level, at, random.nextFloat() * 360.0F);
				if (man != null) {
					man.setPersistenceRequired();
					man.setHomeTo(home, (int)FutureSurvivors.LEASH);
				}
			} else {
				man = FutureSurvivors.make(level, at, random.nextFloat() * 360.0F, home, crew);
			}
			if (man == null) {
				continue;
			}
			if (post) {
				man.addTag(FutureCampLife.LOOKOUT);
				man.setHomeTo(home, 2);
			}
			if (i == 0 && leader && crew.people()) {
				man.addTag(FutureCampLife.LEADER);
			}
		}
	}

	/** The people of {@code roof}'s crew round its fire (living, there). */
	static List<Mob> people(ServerLevel level, Roof roof) {
		FutureCrews.Crew crew = roof.crewOf();
		return level.getEntitiesOfClass(Mob.class, new AABB(roof.fire()).inflate(COUNT_RANGE, COUNT_HEIGHT, COUNT_RANGE),
			m -> m.isAlive() && FutureCrews.of(m) == crew && (FutureSurvivors.tagged(m) || FutureTroopers.is(m)));
	}

	static @Nullable Mob nearestPerson(ServerLevel level, Roof roof, Vec3 to) {
		Mob best = null;
		for (Mob m : people(level, roof)) {
			if (best == null || m.distanceToSqr(to) < best.distanceToSqr(to)) {
				best = m;
			}
		}
		return best;
	}

	/** The dead up on the roof (within reach of the fire, no lower than the roof). */
	static List<Zombie> deadOnRoof(ServerLevel level, Roof roof) {
		return level.getEntitiesOfClass(Zombie.class, new AABB(roof.fire()).inflate(COUNT_RANGE, 6.0, COUNT_RANGE),
			z -> z.isAlive() && z.getY() >= roof.top() - 1.5);
	}

	// ---------------------------------------------------------------- keeping one

	/** A loaded camp near a player: its signal fire, its people topped up, its fall, its clearing and its taking. */
	private static void keep(ServerLevel level, long key, Roof roof, ServerPlayer player) {
		if (!level.isPositionEntityTicking(roof.fire())) {
			return;
		}
		long now = level.getGameTime();
		// the signal fire burns at night
		BlockState signal = level.getBlockState(roof.signal());
		boolean night = FutureStreets.night(level);
		if (signal.getBlock() instanceof CampfireBlock && signal.getValue(CampfireBlock.LIT) != (night && roof.state() == HELD)) {
			level.setBlock(roof.signal(), signal.setValue(CampfireBlock.LIT, night && roof.state() == HELD), Block.UPDATE_ALL);
		}
		switch (roof.state()) {
			case HELD -> {
				if (FutureRaids.raiding(key)) {
					return;
				}
				List<Mob> people = people(level, roof);
				if (!people.isEmpty()) {
					NOBODY.remove(key);
					if (people.size() <= FEW && now - roof.refilled() >= REFILL) {
						garrison(level, roof, null, null, level.getRandom(), NEWCOMERS, false);
						save(level, key, roof.refilledAt(now));
					}
					return;
				}
				if (NOBODY.merge(key, 1, Integer::sum) < EMPTY_CHECKS) {
					return;
				}
				NOBODY.remove(key);
				if (!deadOnRoof(level, roof).isEmpty()) {
					save(level, key, roof.with(roof.crew(), OVERRUN, now, ""));
					fall(level, get(key), level.getRandom());
					FutureCampLife.news(level, "overrun", roof, null);
				} else {
					save(level, key, roof.with(roof.crew(), EMPTY, now, claimant(player)));
					FutureCampLife.news(level, "empty", roof, null);
				}
			}
			case OVERRUN -> {
				// a traveller standing in it with the dead gone off the roof has cleared it
				if (player.isCreative() || !roof.over(player.getX(), player.getZ()) || Math.abs(player.getY() - roof.top()) > 4.0
					|| !deadOnRoof(level, roof).isEmpty()) {
					return;
				}
				save(level, key, roof.with(roof.crew(), EMPTY, now, claimant(player)));
				FutureCampLife.news(level, "cleared", roof, null);
			}
			default -> {
				if (now - roof.changed() < RESETTLE || roof.claim().isEmpty()) {
					return;
				}
				FutureCrews.Crew taker = FutureCrews.Crew.of(roof.claim());
				if (taker == null) {
					return;
				}
				takeOver(level, key, roof, taker);
				FutureCampLife.news(level, "settled", get(key), null);
			}
		}
	}

	/** The crew that will take a camp {@code player} cleared: the one they've joined, else the one that trusts them most (if any does). */
	private static String claimant(ServerPlayer player) {
		FutureCrews.Crew joined = FutureCrews.joined(player);
		if (joined != null) {
			return joined.id;
		}
		FutureCrews.Crew best = null;
		int most = FutureSurvivors.TRUSTED - 1;
		for (FutureCrews.Crew c : FutureCrews.Crew.values()) {
			if (c.people() && FutureCrews.trust(player, c) > most) {
				most = FutureCrews.trust(player, c);
				best = c;
			}
		}
		return best == null ? "" : best.id;
	}

	/** {@code taker} has the camp: its colours go up over the old crew's, and (if nobody of theirs is there) a crew moves in. */
	static void takeOver(ServerLevel level, long key, Roof roof, FutureCrews.Crew taker) {
		FutureCrews.Crew old = roof.crewOf();
		recolour(level, roof, old, taker);
		Roof now = roof.with(taker.id, HELD, level.getGameTime(), "").refilledAt(level.getGameTime());
		save(level, key, now);
		// the fire's lit again
		BlockState fire = level.getBlockState(roof.fire());
		if (fire.getBlock() instanceof CampfireBlock && !fire.getValue(CampfireBlock.LIT)) {
			level.setBlock(roof.fire(), fire.setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL);
		}
		if (people(level, now).isEmpty()) {
			garrison(level, now, null, null, level.getRandom(), taker == FutureCrews.Crew.TROOPERS ? TROOPS_MIN : PEOPLE_MIN, true);
		}
	}

	/** Swaps {@code from}'s banners, tarps and carpets on the roof for {@code to}'s (burnt black ones too). */
	private static void recolour(ServerLevel level, Roof roof, FutureCrews.Crew from, FutureCrews.Crew to) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = roof.min().getX() - 1; x <= roof.max().getX() + 1; x++) {
			for (int z = roof.min().getZ() - 1; z <= roof.max().getZ() + 1; z++) {
				for (int y = roof.top(); y <= roof.top() + 4; y++) {
					at.set(x, y, z);
					BlockState s = level.getBlockState(at);
					Block b = s.getBlock();
					if (b == from.banner || b == Blocks.BANNER.pick(DyeColor.BLACK)) {
						level.setBlock(at, to.banner.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, s.getValueOrElse(BlockStateProperties.ROTATION_16, 0)),
							Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					} else if (b == from.wool || b == Blocks.WOOL.pick(DyeColor.BLACK)) {
						level.setBlock(at, to.wool.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					} else if (b == from.carpet || b == Blocks.CARPET.pick(DyeColor.BLACK)) {
						level.setBlock(at, to.carpet.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
		}
	}

	/**
	 * The dead have it: the fires out, the tarps burnt black, a body or two left where they fell (skulls and bones), the
	 * flag torn down to black, and the board's last entries left as they were.
	 */
	static void fall(ServerLevel level, @Nullable Roof roof, RandomSource random) {
		if (roof == null) {
			return;
		}
		recolour(level, roof, roof.crewOf(), FutureCrews.Crew.HOLDOUT);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = roof.min().getX(); x <= roof.max().getX(); x++) {
			for (int z = roof.min().getZ(); z <= roof.max().getZ(); z++) {
				for (int y = roof.top(); y <= roof.top() + 4; y++) {
					at.set(x, y, z);
					BlockState s = level.getBlockState(at);
					Block b = s.getBlock();
					if (b instanceof CampfireBlock && s.getValue(CampfireBlock.LIT)) {
						level.setBlock(at, s.setValue(CampfireBlock.LIT, false), Block.UPDATE_ALL);
					} else if (b == FutureCrews.Crew.HOLDOUT.wool) {
						level.setBlock(at, (random.nextInt(3) == 0 ? Blocks.AIR : Blocks.WOOL.pick(DyeColor.BLACK)).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					} else if (b == FutureCrews.Crew.HOLDOUT.carpet || b == FutureCrews.Crew.HOLDOUT.banner) {
						level.setBlock(at, (b == FutureCrews.Crew.HOLDOUT.banner ? Blocks.BANNER.pick(DyeColor.BLACK).defaultBlockState()
							.setValue(BlockStateProperties.ROTATION_16, s.getValueOrElse(BlockStateProperties.ROTATION_16, 0)) : Blocks.CARPET.pick(DyeColor.BLACK).defaultBlockState()),
							Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
		}
		// the bodies: a skull and bones where a few of them fell
		int bodies = 2 + random.nextInt(3);
		for (int i = 0; i < bodies; i++) {
			BlockPos spot = roof.fire().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4);
			if (FutureHoldouts.clear(level, spot) && level.getBlockState(spot).isAir() && stand(level, spot.getX(), spot.getY(), spot.getZ())) {
				level.setBlock(spot, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, random.nextInt(16)), Block.UPDATE_ALL);
				BlockPos by = spot.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
				if (level.getBlockState(by).isAir() && stand(level, by.getX(), by.getY(), by.getZ())) {
					level.setBlock(by, Blocks.CARPET.pick(DyeColor.BROWN).defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		FutureCampLife.lastEntries(level, roof);
	}

	// ---------------------------------------------------------------- building

	/** The camp's things, set out round the fire on the roof. */
	private static final class Layout {
		final ServerLevel level;
		final Footprint f;
		final FutureCrews.Crew crew;
		final RandomSource random;
		final int y;
		final Set<Long> used = new HashSet<>();
		BlockPos board, radio, signal, lookout;

		Layout(ServerLevel level, Footprint f, FutureCrews.Crew crew, RandomSource random) {
			this.level = level;
			this.f = f;
			this.crew = crew;
			this.random = random;
			this.y = f.y();
			this.board = this.radio = this.signal = f.middle();
		}

		boolean troopers() {
			return this.crew == FutureCrews.Crew.TROOPERS;
		}

		/** A free roof column near ({@code x}, {@code z}): on the roof, standing room, not yet used, not the fire's ring. */
		@Nullable BlockPos free(int x, int z, int reach) {
			for (int r = 0; r <= reach; r++) {
				for (int a = -r; a <= r; a++) {
					for (int b = -r; b <= r; b++) {
						if (Math.max(Math.abs(a), Math.abs(b)) != r) {
							continue;
						}
						int wx = x + a, wz = z + b;
						if (ok(wx, wz)) {
							return new BlockPos(wx, this.y, wz);
						}
					}
				}
			}
			return null;
		}

		boolean ok(int x, int z) {
			BlockPos m = this.f.middle();
			return this.f.has(x, z) && !this.used.contains(col(x, z)) && Math.max(Math.abs(x - m.getX()), Math.abs(z - m.getZ())) > 1
				&& FutureHoldouts.clear(this.level, new BlockPos(x, this.y, z)) && FutureHoldouts.clear(this.level, new BlockPos(x, this.y + 1, z));
		}

		void take(BlockPos p) {
			this.used.add(col(p.getX(), p.getZ()));
		}

		void set(BlockPos p, BlockState s) {
			this.level.setBlock(p, s, Block.UPDATE_ALL);
			this.take(p);
		}

		/** Sets {@code s} without the neighbours checking it (a post's arm, a hanging chain, a banner on a post). */
		void hang(BlockPos p, BlockState s) {
			this.level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			this.take(p);
		}

		/** A spot out toward the roof's edge in direction {@code d} from the middle (on the roof, free), or null. */
		@Nullable BlockPos toward(Direction d, int out) {
			BlockPos m = this.f.middle();
			for (int k = out; k >= 2; k--) {
				BlockPos p = this.free(m.getX() + d.getStepX() * k, m.getZ() + d.getStepZ() * k, 1);
				if (p != null) {
					return p;
				}
			}
			return null;
		}

		void build() {
			BlockPos m = this.f.middle();
			this.set(m, (this.troopers() ? Blocks.SOUL_CAMPFIRE : Blocks.CAMPFIRE).defaultBlockState());
			int half = Math.max(3, Math.min(this.f.max().getX() - this.f.min().getX(), this.f.max().getZ() - this.f.min().getZ()) / 2 - 1);
			this.edges();
			Direction[] dirs = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
			Direction start = dirs[this.random.nextInt(4)];
			// tarps over beds, one or two
			this.tarp(start, half);
			if (half >= 4) {
				this.tarp(start.getOpposite(), half);
			}
			Direction side = start.getClockWise();
			// the stores
			for (int i = 0; i < 3; i++) {
				BlockPos p = this.toward(side, 2 + i);
				if (p != null) {
					this.set(p, (i == 2 ? Blocks.CHEST : Blocks.BARREL).defaultBlockState());
					stock(this.level, p, this.random, this.troopers());
				}
			}
			// the radio: a note block with a chain for an aerial and its switch
			BlockPos r = this.toward(side.getOpposite(), 2);
			if (r != null) {
				this.set(r, Blocks.NOTE_BLOCK.defaultBlockState());
				this.hang(r.above(), Blocks.IRON_CHAIN.defaultBlockState());
				this.hang(r.above(2), Blocks.IRON_CHAIN.defaultBlockState());
				this.radio = r;
			}
			// the notice board
			BlockPos b = this.toward(side.getOpposite(), 4);
			if (b != null && !this.troopers()) {
				this.set(b, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, side));
				this.board = b;
				FutureCampLife.board(this.level, b, null);
			}
			// the flag on its pole
			BlockPos flag = this.toward(start.getClockWise(), half);
			if (flag != null) {
				this.set(flag, Blocks.SPRUCE_FENCE.defaultBlockState());
				this.hang(flag.above(), Blocks.SPRUCE_FENCE.defaultBlockState());
				this.hang(flag.above(2), this.crew.banner.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, this.random.nextInt(16)));
			}
			// the signal fire, on hay, at a far corner
			BlockPos sig = this.toward(start.getCounterClockWise(), half);
			if (sig != null) {
				this.set(sig, Blocks.HAY_BLOCK.defaultBlockState());
				this.hang(sig.above(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false).setValue(CampfireBlock.SIGNAL_FIRE, true));
				this.signal = sig.above();
			}
			// the lookout's crate
			BlockPos look = this.toward(start, half);
			if (look != null) {
				this.set(look, Blocks.BARREL.defaultBlockState());
				this.lookout = look.above();
			}
			if (!this.troopers()) {
				// rain catchers and planters
				for (int i = 0; i < 2; i++) {
					BlockPos c = this.free(m.getX() + this.random.nextInt(7) - 3, m.getZ() + this.random.nextInt(7) - 3, 2);
					if (c != null) {
						this.set(c, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1 + this.random.nextInt(3)));
					}
				}
				this.planters(start.getCounterClockWise());
			} else {
				// an outpost: plate and a light that doesn't flicker
				for (int i = 0; i < 2; i++) {
					BlockPos c = this.free(m.getX() + this.random.nextInt(7) - 3, m.getZ() + this.random.nextInt(7) - 3, 2);
					if (c != null) {
						this.set(c, (i == 0 ? Blocks.SEA_LANTERN : Blocks.IRON_BLOCK).defaultBlockState());
					}
				}
			}
			this.pulley();
			this.stash();
		}

		/** Sandbags and scrap round the roof's edge, with gaps (the bridges and the ladder take some). */
		void edges() {
			Block[] wall = this.troopers()
				? new Block[] {Blocks.CONCRETE.pick(DyeColor.WHITE), Blocks.IRON_BARS, Blocks.CONCRETE.pick(DyeColor.WHITE), Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY)}
				: new Block[] {Blocks.MUD_BRICK_WALL, Blocks.MUD_BRICK_WALL, Blocks.COBBLESTONE_WALL, Blocks.IRON_BARS, Blocks.COBBLED_DEEPSLATE_WALL, Blocks.MUD_BRICK_WALL};
			int n = 0;
			for (long k : this.f.columns()) {
				int x = (int)(k >> 32), z = (int)k;
				boolean edge = false;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					if (!this.f.has(x + d.getStepX(), z + d.getStepZ())) {
						edge = true;
						break;
					}
				}
				// every seventh edge block left open (a way through, a gap to shoot from)
				if (!edge || Math.floorMod(x * 31 + z * 17, 7) == 0) {
					continue;
				}
				BlockPos p = new BlockPos(x, this.y, z);
				if (this.level.getBlockState(p).isAir() || FutureHoldouts.clear(this.level, p)) {
					this.set(p, wall[n++ % wall.length].defaultBlockState());
				}
			}
		}

		/** A tarp in the crew's colour on four posts, two high, out toward {@code d}, with a bed (or two) under it. */
		void tarp(Direction d, int out) {
			BlockPos c = this.toward(d, Math.min(out, 4));
			if (c == null) {
				return;
			}
			for (int a = -1; a <= 1; a++) {
				for (int b = -1; b <= 1; b++) {
					if (!this.ok(c.getX() + a, c.getZ() + b)) {
						return;
					}
				}
			}
			for (int a = -1; a <= 1; a += 2) {
				for (int b = -1; b <= 1; b += 2) {
					BlockPos post = c.offset(a, 0, b);
					this.set(post, Blocks.SPRUCE_FENCE.defaultBlockState());
					this.hang(post.above(), Blocks.SPRUCE_FENCE.defaultBlockState());
				}
			}
			for (int a = -1; a <= 1; a++) {
				for (int b = -1; b <= 1; b++) {
					this.hang(c.offset(a, 2, b), this.crew.wool.defaultBlockState());
				}
			}
			// the bed under it, along the tarp's line
			Direction lie = d.getClockWise();
			BlockPos foot = c, head = c.relative(lie);
			Block bed = this.troopers() ? Blocks.BED.pick(DyeColor.WHITE) : this.crew == FutureCrews.Crew.RAIDERS ? Blocks.BED.pick(DyeColor.BROWN) : Blocks.BED.pick(DyeColor.GRAY);
			this.hang(foot, bed.defaultBlockState().setValue(BedBlock.FACING, lie).setValue(BedBlock.PART, BedPart.FOOT));
			this.hang(head, bed.defaultBlockState().setValue(BedBlock.FACING, lie).setValue(BedBlock.PART, BedPart.HEAD));
		}

		/** Crop planters: a row of farmland raised on the roof, part grown, a composter at the end. */
		void planters(Direction d) {
			BlockPos s = this.toward(d, 3);
			if (s == null) {
				return;
			}
			Direction along = d.getClockWise();
			CropBlock[] crops = {(CropBlock)Blocks.WHEAT, (CropBlock)Blocks.CARROTS, (CropBlock)Blocks.POTATOES, (CropBlock)Blocks.BEETROOTS};
			CropBlock crop = crops[this.random.nextInt(crops.length)];
			for (int i = -2; i <= 2; i++) {
				BlockPos p = s.relative(along, i);
				if (!this.ok(p.getX(), p.getZ())) {
					continue;
				}
				if (Math.abs(i) == 2) {
					this.set(p, Blocks.COMPOSTER.defaultBlockState());
					continue;
				}
				this.set(p, Blocks.FARMLAND.defaultBlockState());
				this.hang(p.above(), crop.getStateForAge(this.random.nextInt(crop.getMaxAge() + 1)));
			}
		}

		/** A rope pulley over the edge: a post, an arm out over the drop, a chain down with a barrel on it. */
		void pulley() {
			for (long k : this.f.columns()) {
				int x = (int)(k >> 32), z = (int)k;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					int ox = x + d.getStepX(), oz = z + d.getStepZ();
					if (this.f.has(ox, oz) || !this.ok(x, z) || top(this.level, ox, oz) > this.y - 6) {
						continue;
					}
					BlockPos post = new BlockPos(x, this.y, z);
					this.set(post, Blocks.SPRUCE_FENCE.defaultBlockState());
					this.hang(post.above(), Blocks.SPRUCE_FENCE.defaultBlockState());
					BlockPos arm = new BlockPos(ox, this.y + 1, oz);
					this.hang(arm, Blocks.SPRUCE_FENCE.defaultBlockState());
					for (int i = 0; i < 3; i++) {
						this.hang(arm.below(i + 1), Blocks.IRON_CHAIN.defaultBlockState());
					}
					this.hang(arm.below(4), Blocks.BARREL.defaultBlockState());
					return;
				}
			}
		}

		/** A stash hid in the roof: a barrel set into it under a moss carpet, well away from the fire. */
		void stash() {
			BlockPos m = this.f.middle();
			BlockPos best = null;
			double far = 9.0;
			for (long k : this.f.columns()) {
				int x = (int)(k >> 32), z = (int)k;
				double d = Mth.square(x - m.getX()) + Mth.square(z - m.getZ());
				if (d > far && this.ok(x, z) && this.random.nextInt(4) == 0) {
					far = d;
					best = new BlockPos(x, this.y, z);
				}
			}
			if (best == null) {
				return;
			}
			BlockPos box = best.below();
			this.level.setBlock(box, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), Block.UPDATE_ALL);
			if (this.level.getBlockEntity(box) instanceof Container c) {
				ItemStack[] good = {new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.IRON_INGOT, 3 + this.random.nextInt(5)),
					new ItemStack(Items.BREAD, 6), new ItemStack(Items.DIAMOND), new ItemStack(Items.REDSTONE, 12)};
				for (ItemStack s : good) {
					if (this.random.nextInt(2) == 0) {
						c.setItem(this.random.nextInt(c.getContainerSize()), s);
					}
				}
				ItemStack cell = FutureFlashlights.battery(1 + this.random.nextInt(2));
				if (!cell.isEmpty()) {
					c.setItem(this.random.nextInt(c.getContainerSize()), cell);
				}
				ItemStack light = FutureFlashlights.flashlight(false);
				if (!light.isEmpty() && this.random.nextInt(3) == 0) {
					c.setItem(this.random.nextInt(c.getContainerSize()), light);
				}
			}
			this.hang(best, Blocks.MOSS_CARPET.defaultBlockState());
		}

		/** Butterfingers' Sentry Turrets on the edge, two, on the survivors' side. */
		void turrets() {
			int placed = 0;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos p = this.toward(d, 8);
				if (p != null && placed < 2 && ButterfingersCompat.place(this.level, "sentry_turret", p, d)) {
					this.take(p);
					placed++;
				}
			}
		}

		/**
		 * The ladder up: down the outside of the wall from the roof's edge to {@link #LADDER_CLEAR} over the street (pulled
		 * up: a climber can reach it, the dead can't).
		 */
		void ladderUp(int street) {
			for (long k : this.f.columns()) {
				int x = (int)(k >> 32), z = (int)k;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					int ox = x + d.getStepX(), oz = z + d.getStepZ();
					if (this.f.has(ox, oz) || top(this.level, ox, oz) > street + 1) {
						continue;
					}
					// the wall must run solid all the way down under the edge
					boolean wall = true;
					for (int yy = this.y - 1; yy >= street + LADDER_CLEAR && wall; yy--) {
						BlockPos in = new BlockPos(x, yy, z);
						wall = this.level.getBlockState(in).isFaceSturdy(this.level, in, d) && this.level.getBlockState(in.relative(d)).isAir();
					}
					if (!wall) {
						continue;
					}
					BlockPos edge = new BlockPos(x, this.y, z);
					if (!FutureHoldouts.clear(this.level, edge)) {
						this.level.setBlock(edge, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					}
					for (int yy = this.y - 1; yy >= street + LADDER_CLEAR; yy--) {
						this.level.setBlock(new BlockPos(ox, yy, oz), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, d), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
					this.level.setBlock(new BlockPos(ox, this.y, oz), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, d),
						Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					return;
				}
			}
		}

		/**
		 * The top floor under the roof, lived in: beds, stores, a stove and a light, where there's a room with standing
		 * space under the middle of the roof. Returns where its people live, or null with no such floor.
		 */
		@Nullable BlockPos livedIn(int street) {
			BlockPos m = this.f.middle();
			for (int yy = this.y - 3; yy > street + 2; yy--) {
				if (!stand(this.level, m.getX(), yy, m.getZ())) {
					continue;
				}
				BlockPos floor = new BlockPos(m.getX(), yy, m.getZ());
				Block[] things = {Blocks.BED.pick(DyeColor.RED), Blocks.BARREL, Blocks.SMOKER, Blocks.CRAFTING_TABLE, Blocks.BARREL, Blocks.LANTERN};
				int t = 0;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					for (int k = 2; k <= 4 && t < things.length; k++) {
						BlockPos p = floor.relative(d, k);
						if (!stand(this.level, p.getX(), yy, p.getZ())) {
							break;
						}
						if (k < 3) {
							continue;
						}
						if (things[t] == Blocks.BED.pick(DyeColor.RED)) {
							BlockPos head = p.relative(d.getClockWise());
							if (stand(this.level, head.getX(), yy, head.getZ())) {
								this.level.setBlock(p, Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, d.getClockWise()).setValue(BedBlock.PART, BedPart.FOOT),
									Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
								this.level.setBlock(head, Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, d.getClockWise()).setValue(BedBlock.PART, BedPart.HEAD),
									Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
							}
						} else {
							this.level.setBlock(p, things[t].defaultBlockState(), Block.UPDATE_ALL);
							if (things[t] == Blocks.BARREL) {
								stock(this.level, p, this.random, false);
							}
						}
						t++;
						break;
					}
				}
				return floor;
			}
			return null;
		}
	}

	/** A camp's stores: food, scrap, a little ammo for a trooper's outpost's foes to take, now and then a battery. */
	static void stock(ServerLevel level, BlockPos at, RandomSource random, boolean troopers) {
		if (!(level.getBlockEntity(at) instanceof Container box)) {
			return;
		}
		ItemStack[] stock = troopers
			? new ItemStack[] {new ItemStack(Items.IRON_INGOT, 2 + random.nextInt(4)), new ItemStack(Items.REDSTONE, 4 + random.nextInt(8)),
				new ItemStack(Items.SNOWBALL, 4 + random.nextInt(8)), new ItemStack(Items.COPPER_INGOT, 3 + random.nextInt(6))}
			: new ItemStack[] {new ItemStack(Items.BREAD, 2 + random.nextInt(5)), new ItemStack(Items.POTATO, 3 + random.nextInt(6)),
				new ItemStack(Items.WHEAT_SEEDS, 4 + random.nextInt(8)), new ItemStack(Items.STRING, 2 + random.nextInt(6)),
				new ItemStack(Items.IRON_NUGGET, 3 + random.nextInt(9)), new ItemStack(Items.OAK_PLANKS, 6 + random.nextInt(10))};
		for (ItemStack s : stock) {
			if (random.nextInt(3) != 0) {
				box.setItem(random.nextInt(box.getContainerSize()), s);
			}
		}
		if (random.nextInt(4) == 0) {
			ItemStack cell = FutureFlashlights.battery(1);
			if (!cell.isEmpty()) {
				box.setItem(random.nextInt(box.getContainerSize()), cell);
			}
		}
	}

	// ---------------------------------------------------------------- bridges

	/**
	 * Bridges to the roofs round: from the roof's edge straight out over a gap of up to {@link #MAX_GAP} to a roof as high
	 * (or a block off): planks, a rope walk (planks between chain rails), or a ladder laid across. At most one each way.
	 */
	static List<Bridge> bridges(ServerLevel level, Footprint f, RandomSource random) {
		List<Bridge> made = new ArrayList<>();
		int y = f.y();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (made.size() >= MAX_BRIDGES) {
				break;
			}
			Bridge best = null;
			double bestD = Double.MAX_VALUE;
			for (long k : f.columns()) {
				int x = (int)(k >> 32), z = (int)k;
				if (f.has(x + d.getStepX(), z + d.getStepZ())) {
					continue;
				}
				int length = 0;
				boolean gap = true;
				for (int s = 1; s <= MAX_GAP + 1; s++) {
					int cx = x + d.getStepX() * s, cz = z + d.getStepZ() * s;
					if (!com.jaymospowers.core.Loaded.made(level, cx, cz)) {
						gap = false;
						break;
					}
					int t = top(level, cx, cz);
					if (t <= y - 3) {
						continue;
					}
					if (s >= 2 && Math.abs(t - y) <= 1 && stand(level, cx, t, cz)) {
						length = s - 1;
					}
					break;
				}
				if (!gap || length < 1) {
					continue;
				}
				// across the side, the middlemost
				double dd = Mth.square(x - f.middle().getX()) * (d.getAxis() == Direction.Axis.X ? 0.0 : 1.0)
					+ Mth.square(z - f.middle().getZ()) * (d.getAxis() == Direction.Axis.Z ? 0.0 : 1.0);
				if (dd < bestD) {
					bestD = dd;
					best = new Bridge(new BlockPos(x + d.getStepX(), y, z + d.getStepZ()), d, length);
				}
			}
			if (best != null) {
				lay(level, best, random.nextInt(3));
				made.add(best);
			}
		}
		return made;
	}

	/** Lays bridge {@code b}: 0 planks, 1 a rope walk, 2 a ladder laid across. Its surface is the roof's. */
	private static void lay(ServerLevel level, Bridge b, int kind) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		Direction side = b.way().getClockWise();
		for (int i = 0; i < b.length(); i++) {
			BlockPos p = b.from().relative(b.way(), i).below();
			switch (kind) {
				case 0 -> level.setBlock(p, (i % 3 == 1 ? Blocks.OAK_SLAB : Blocks.SPRUCE_SLAB).defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), flags);
				case 1 -> {
					level.setBlock(p, Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), flags);
					for (int s = -1; s <= 1; s += 2) {
						BlockPos rail = p.above().relative(side, s);
						if (level.getBlockState(rail).isAir()) {
							level.setBlock(rail, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, b.way().getAxis()), flags);
						}
					}
				}
				default -> level.setBlock(p, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
					.setValue(TrapDoorBlock.FACING, b.way()), flags);
			}
		}
	}

	/** Cuts {@code b} at the roof's end: the two blocks nearest the roof go, with the noise of it. Returns whether it was there. */
	static boolean cut(ServerLevel level, Bridge b) {
		boolean any = false;
		for (int i = 0; i < Math.min(2, b.length()); i++) {
			BlockPos p = b.from().relative(b.way(), i).below();
			if (!level.getBlockState(p).isAir()) {
				level.destroyBlock(p, false);
				any = true;
			}
		}
		return any;
	}

	// ---------------------------------------------------------------- the building under it

	/**
	 * The ground floor's way in barricaded: every gap at street level round the building's outline (a door, a broken
	 * window) boarded, barred or walled up to three high.
	 */
	static void barricade(ServerLevel level, Footprint f, int street, FutureCrews.Crew crew, RandomSource random) {
		Block[] boards = crew == FutureCrews.Crew.TROOPERS
			? new Block[] {Blocks.IRON_BLOCK, Blocks.CONCRETE.pick(DyeColor.WHITE), Blocks.IRON_BARS}
			: new Block[] {Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, Blocks.COBBLESTONE_WALL, Blocks.IRON_BARS, Blocks.SPRUCE_PLANKS};
		for (long k : f.columns()) {
			int x = (int)(k >> 32), z = (int)k;
			boolean edge = false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (!f.has(x + d.getStepX(), z + d.getStepZ())) {
					edge = true;
					break;
				}
			}
			if (!edge) {
				continue;
			}
			for (int yy = street; yy <= street + 2; yy++) {
				BlockPos p = new BlockPos(x, yy, z);
				BlockState s = level.getBlockState(p);
				if (FutureHoldouts.clear(level, p) || s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) {
					level.setBlock(p, boards[random.nextInt(boards.length)].defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
	}

	/** A painted warning or two on the street walls round the building: a sign at head height, the crew's words. */
	static void warnings(ServerLevel level, Footprint f, int street, FutureCrews.Crew crew, RandomSource random) {
		int made = 0;
		int want = 1 + random.nextInt(2);
		for (long k : f.columns()) {
			if (made >= want || random.nextInt(6) != 0) {
				continue;
			}
			int x = (int)(k >> 32), z = (int)k;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				int ox = x + d.getStepX(), oz = z + d.getStepZ();
				BlockPos wall = new BlockPos(x, street + 1, z);
				BlockPos sign = new BlockPos(ox, street + 1, oz);
				if (f.has(ox, oz) || !level.getBlockState(wall).isFaceSturdy(level, wall, d) || !level.getBlockState(sign).isAir()) {
					continue;
				}
				level.setBlock(sign, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, d), Block.UPDATE_ALL);
				if (level.getBlockEntity(sign) instanceof SignBlockEntity s) {
					String key = "sign.jaymospowers.future_warning." + crew.id + "." + (1 + random.nextInt(3));
					List<Component> lines = new ArrayList<>();
					for (int i = 1; i <= 4; i++) {
						lines.add(Component.translatable(key + "." + i));
					}
					SignText text = new SignText(lines, lines, crew == FutureCrews.Crew.TROOPERS
						? DyeColor.LIGHT_BLUE : DyeColor.RED, true);
					s.setText(text, SignTextSlot.FRONT);
					s.setWaxed(true);
					s.setChanged();
				}
				made++;
				break;
			}
		}
	}

	/** A written book of {@code pages} (lang keys) under {@code title}. */
	static ItemStack book(String title, List<Component> pages) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> all = new ArrayList<>();
		for (Component p : pages) {
			all.add(Filterable.passThrough(p));
		}
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), "~", 0, all, true));
		return book;
	}

	/** Puts {@code book} on the lectern at {@code at}, if one stands there. */
	static void lectern(ServerLevel level, BlockPos at, ItemStack book) {
		BlockState s = level.getBlockState(at);
		if (!(s.getBlock() instanceof LecternBlock) || !(level.getBlockEntity(at) instanceof LecternBlockEntity lectern)) {
			return;
		}
		lectern.setBook(book);
		if (!s.getValue(LecternBlock.HAS_BOOK)) {
			level.setBlock(at, s.setValue(LecternBlock.HAS_BOOK, true), Block.UPDATE_ALL);
		}
		lectern.setChanged();
	}
}
