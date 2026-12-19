package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The hives the future's dead come out of (Andy, 2026-12-03: "the feral dead should spawn in waves, they spawn too
 * frequently and everywhere, there should be areas like hives where they come from and roam from there"; his yes to
 * Claude's five picks the same day).
 * <ul>
 * <li><b>Where.</b> About one city square in three ({@link #CHANCE}; the holdouts' {@link FutureHoldouts#CELL}-block
 * squares) has one, near a spot fixed by the square ({@link #anchor}), in the gutted ground floor of the building nearest it,
 * never near a holdout ({@link #CLEAR_OF}) or the Tinkerer's workshop. Raised once, the first time a player comes within
 * {@link #NEAR}, and kept on the spot's chunk ({@link #HIVE}).</li>
 * <li><b>The look</b>, from the game's own blocks: the doorway smashed out, cobwebs, bone, mud, dried blood soaked
 * into the floor, torn bedding, and in the middle a black hole down to the basement ringed by the nest (hay and rotten
 * bedding round its mouth).</li>
 * <li><b>Waves.</b> While anyone is within {@link #NEAR}, a hive sends out {@link #WAVE_MIN}-{@link #WAVE_MAX} of the dead
 * (half as many again at night) every {@link #WAVE_EVERY_MIN}-{@link #WAVE_EVERY_MAX} ticks, out of the hole, with no more
 * than {@link #OUT_CAP} of its own about. Its dead remember it ({@link #HOME}) and roam the streets within {@link #ROAM}
 * of it, drawn by noise as before ({@link FutureFerals}). Nothing comes out of thin air.</li>
 * <li><b>Clearing.</b> Kill everything inside ({@link #INSIDE}) and set the nest burning, and the hive goes quiet for
 * {@link #QUIET} (two days); then its nest is back and it fills up again.</li>
 * <li><b>Blood moon.</b> Every hive near a player sends a wave the moment the blood moon is up (once a night).</li>
 * </ul>
 */
public final class FutureHives {
	/** A raised hive: its heart (the hole's mouth), its next wave and the end of a quiet spell (game time), its last blood-moon wave (day). */
	public record Hive(BlockPos heart, long next, long quietUntil, long bloodDay) {
		public static final Codec<Hive> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("heart").forGetter(Hive::heart),
			Codec.LONG.fieldOf("next").forGetter(Hive::next),
			Codec.LONG.optionalFieldOf("quiet_until", 0L).forGetter(Hive::quietUntil),
			Codec.LONG.optionalFieldOf("blood_day", -1L).forGetter(Hive::bloodDay)).apply(i, Hive::new));

		Hive next(long when) {
			return new Hive(heart, when, quietUntil, bloodDay);
		}
	}

	/** On a square's spot chunk: its hive once raised. */
	public static final AttachmentType<Hive> HIVE = AttachmentRegistry.create(JaymosPowers.id("future_hive"),
		builder -> builder.persistent(Hive.CODEC));
	/** On a square's spot chunk: looked at, and no building there would do. */
	public static final AttachmentType<Boolean> NONE_FIT = AttachmentRegistry.create(JaymosPowers.id("future_hive_none"),
		builder -> builder.persistent(Codec.BOOL));
	/** On one of the dead: the hive it came out of. */
	public static final AttachmentType<BlockPos> HOME = AttachmentRegistry.create(JaymosPowers.id("future_hive_home"),
		builder -> builder.persistent(BlockPos.CODEC));

	/** The share of squares with a hive. */
	static final float CHANCE = 1.0F / 3.0F;
	/** Its spot is this far from any holdout's spot or the workshop at least (blocks). */
	static final double CLEAR_OF = 96.0;
	/** A hive is raised and sends waves while a player is this near (blocks). */
	static final double NEAR = 150.0;
	/** Its dead roam this far from it (blocks). */
	public static final double ROAM = 100.0;
	/** A wave: this many (x {@link #NIGHT} at night), this often (ticks: 3 to 5 minutes), no more than this many of its own out. */
	static final int WAVE_MIN = 6, WAVE_MAX = 12, OUT_CAP = 30;
	static final float NIGHT = 1.5F;
	static final int WAVE_EVERY_MIN = 3600, WAVE_EVERY_MAX = 6000;
	/** "Inside": the dead this near the heart (blocks). */
	static final double INSIDE = 8.0;
	/** Cleared, it stays quiet this long (ticks): two days. */
	static final long QUIET = 48000L;
	/** How far round the heart the look is laid (blocks), and how deep the hole goes. */
	static final int REACH = 4, DEPTH = 7;
	/** How often the hives are seen to (ticks). */
	static final int EVERY = 40;

	private FutureHives() {
	}

	// ---------------------------------------------------------------- where

	/**
	 * Where a world's hives may be: its squares' size and margin (blocks), the share of them with a hive, a salt for its spots,
	 * whether a spot is clear of what keeps the dead off (a holdout, the workshop), and whether the ground round a spot's chunk is
	 * ready to be built on. Los Perrito's ({@link #FUTURE_GRID}) and, with Z Fighter's Maw, the ground under the broken world's
	 * ({@link MawHoldouts#HIVES}).
	 */
	record Grid(int cell, int margin, float chance, long salt, java.util.function.BiPredicate<ServerLevel, BlockPos> clear,
		java.util.function.BiPredicate<ServerLevel, ChunkPos> ready,
		java.util.function.@Nullable BiFunction<Integer, Integer, @Nullable BlockPos> fixed) {
		/** (Spots at random in each square; with {@code fixed}, a square's spot is the one it gives, or none: the Strand's.) */
		Grid(int cell, int margin, float chance, long salt, java.util.function.BiPredicate<ServerLevel, BlockPos> clear,
			java.util.function.BiPredicate<ServerLevel, ChunkPos> ready) {
			this(cell, margin, chance, salt, clear, ready, null);
		}
	}

	/** Los Perrito's: the holdouts' squares, never near a holdout's spot or the workshop, on ground the ruins have had. */
	static final Grid FUTURE_GRID = new Grid(FutureHoldouts.CELL, FutureHoldouts.MARGIN, CHANCE, 0x48495645L, FutureHives::clearInFuture,
		(level, pos) -> (FutureCities.LOADED || LosPerrito.covers(pos)) && FutureHoldouts.ready(level, pos));

	/** The spot of the square ({@code cellX}, {@code cellZ}) on {@code grid}, or null if that square has no hive. */
	static @Nullable BlockPos anchor(ServerLevel level, Grid grid, int cellX, int cellZ) {
		if (grid.fixed() != null) {
			BlockPos fixed = grid.fixed().apply(cellX, cellZ);
			return fixed != null && grid.clear().test(level, fixed) ? fixed : null;
		}
		long h = level.getSeed() ^ cellX * 0x632BE59BD9B4E019L ^ cellZ * 0x85157AF5L ^ grid.salt();
		RandomSource random = RandomSource.create(h);
		if (random.nextFloat() >= grid.chance()) {
			return null;
		}
		int cell = grid.cell(), margin = grid.margin();
		int x = cellX * cell + margin + random.nextInt(cell - 2 * margin);
		int z = cellZ * cell + margin + random.nextInt(cell - 2 * margin);
		BlockPos spot = new BlockPos(x, 0, z);
		return grid.clear().test(level, spot) ? spot : null;
	}

	/**
	 * (The rooftops' "clear a hive" job) The nearest hive spot to {@code at} in the future within {@code range}, skipping
	 * squares already looked at and found to have none; null if there's none.
	 */
	static @Nullable BlockPos nearestSpot(ServerLevel level, BlockPos at, double range) {
		int cell = FUTURE_GRID.cell(), reach = Mth.ceil(range / cell);
		int cx = Math.floorDiv(at.getX(), cell), cz = Math.floorDiv(at.getZ(), cell);
		BlockPos best = null;
		double bestD = range * range;
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				BlockPos spot = anchor(level, FUTURE_GRID, cx + dx, cz + dz);
				if (spot == null) {
					continue;
				}
				ChunkPos pos = ChunkPos.containing(spot);
				if (level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk) {
					if (Boolean.TRUE.equals(chunk.getAttached(NONE_FIT))) {
						continue;
					}
					Hive hive = chunk.getAttached(HIVE);
					if (hive != null) {
						spot = hive.heart();
					}
				}
				double d = Mth.square(spot.getX() - at.getX()) + Mth.square(spot.getZ() - at.getZ());
				if (d < bestD) {
					bestD = d;
					best = spot;
				}
			}
		}
		return best;
	}

	/** Whether the hive of the square holding {@code spot} has been cleared (and is quiet now): only known with its chunk loaded. */
	static boolean cleared(ServerLevel level, BlockPos spot) {
		ChunkPos pos = ChunkPos.containing(spot);
		if (!(level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk)) {
			return false;
		}
		Hive hive = chunk.getAttached(HIVE);
		if (hive == null) {
			// the spot was this square's anchor; the hive's chunk is the anchor's
			BlockPos anchor = anchor(level, FUTURE_GRID, Math.floorDiv(spot.getX(), FUTURE_GRID.cell()), Math.floorDiv(spot.getZ(), FUTURE_GRID.cell()));
			if (anchor == null) {
				return false;
			}
			ChunkPos a = ChunkPos.containing(anchor);
			if (!(level.getChunkSource().getChunkNow(a.x(), a.z()) instanceof LevelChunk ac) || (hive = ac.getAttached(HIVE)) == null) {
				return false;
			}
		}
		return hive.quietUntil() > level.getGameTime();
	}

	/** In the future: never near a holdout's spot (this square's or a neighbour's) or the workshop. */
	static boolean clearInFuture(ServerLevel level, BlockPos spot) {
		int cellX = Math.floorDiv(spot.getX(), FutureHoldouts.CELL), cellZ = Math.floorDiv(spot.getZ(), FutureHoldouts.CELL);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos holdout = FutureHoldouts.anchor(level, cellX + dx, cellZ + dz);
				if (holdout != null && flat(holdout, spot) < CLEAR_OF * CLEAR_OF) {
					return false;
				}
			}
		}
		return !TinkererWorkshop.near(level, spot, CLEAR_OF);
	}

	private static double flat(BlockPos a, BlockPos b) {
		return Mth.square(a.getX() - b.getX()) + Mth.square(a.getZ() - b.getZ());
	}

	/** The hive {@code feral} came out of, or null. */
	static @Nullable BlockPos home(Entity feral) {
		return feral.getAttached(HOME);
	}

	// ---------------------------------------------------------------- each check

	/** With the hordes' check: raises the hives near players, sends their waves, and sees whether any were cleared. */
	static void tick(ServerLevel level) {
		tick(level, FUTURE_GRID);
	}

	/** The same, for the hives on {@code grid}. */
	static void tick(ServerLevel level, Grid grid) {
		if (level.getServer().getTickCount() % EVERY != 0) {
			return;
		}
		List<ServerPlayer> players = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive()) {
				players.add(p);
			}
		}
		if (players.isEmpty()) {
			return;
		}
		boolean blood = ZFighterKingdoms.bloodMoon(level.getServer()) && level.isDarkOutside();
		long day = level.getOverworldClockTime() / 24000L;
		java.util.Set<Long> seen = new java.util.HashSet<>();
		int reach = Mth.ceil(NEAR / grid.cell());
		for (ServerPlayer player : players) {
			int cx = Math.floorDiv(player.getBlockX(), grid.cell()), cz = Math.floorDiv(player.getBlockZ(), grid.cell());
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					if (!seen.add(((long)(cx + dx) << 32) ^ ((cz + dz) & 0xFFFFFFFFL))) {
						continue;
					}
					BlockPos spot = anchor(level, grid, cx + dx, cz + dz);
					if (spot != null) {
						see(level, grid, spot, players, blood, day);
					}
				}
			}
		}
	}

	private static void see(ServerLevel level, Grid grid, BlockPos spot, List<ServerPlayer> players, boolean blood, long day) {
		ChunkPos pos = ChunkPos.containing(spot);
		if (!(level.getChunkSource().getChunkNow(pos.x(), pos.z()) instanceof LevelChunk chunk)) {
			return;
		}
		Hive hive = chunk.getAttached(HIVE);
		BlockPos at = hive != null ? hive.heart() : spot;
		// (someone in survival near it before anyone in creative: a creative player alone brings no waves, but doesn't stop them)
		ServerPlayer near = null;
		for (ServerPlayer p : players) {
			if (Mth.square(at.getX() + 0.5 - p.getX()) + Mth.square(at.getZ() + 0.5 - p.getZ()) < NEAR * NEAR
				&& (near == null || near.isCreative() && !p.isCreative())) {
				near = p;
			}
		}
		if (near == null) {
			return;
		}
		if (hive == null) {
			if (!Boolean.TRUE.equals(chunk.getAttached(NONE_FIT)) && grid.ready().test(level, pos)) {
				raise(level, chunk, spot);
			}
			return;
		}
		keep(level, chunk, hive, near.isCreative() ? null : near, blood, day);
	}

	/** Raises the hive of the square whose spot is {@code spot}, or marks the square as having none that fits. */
	private static void raise(ServerLevel level, LevelChunk chunk, BlockPos spot) {
		int street = FutureHoldouts.street(level, spot);
		BlockPos core = FutureHoldouts.core(level, spot, street);
		Direction out = core == null ? null : TinkererWorkshop.door(level, core, street);
		if (core == null || out == null) {
			chunk.setAttached(NONE_FIT, true);
			chunk.markUnsaved();
			return;
		}
		RandomSource random = RandomSource.create(core.asLong() ^ level.getSeed() ^ 0x48495645L);
		build(level, core, out, street, random);
		long now = level.getGameTime();
		// (the first wave comes soon after it's found)
		chunk.setAttached(HIVE, new Hive(core, now + 200L + random.nextInt(400), 0L, -1L));
		chunk.markUnsaved();
	}

	/** A raised hive near a player: cleared?, quiet?, refilled?, and its wave when it's due (or the blood moon's). */
	private static void keep(ServerLevel level, LevelChunk chunk, Hive hive, @Nullable ServerPlayer player, boolean blood, long day) {
		long now = level.getGameTime();
		BlockPos heart = hive.heart();
		if (!Loaded.made(level, heart)) {
			return;
		}
		if (hive.quietUntil() > now) {
			return;
		}
		if (hive.quietUntil() > 0L) {
			// the quiet spell is over: the nest is back, and it fills up again
			nest(level, heart);
			hive = new Hive(heart, now + 200L, 0L, hive.bloodDay());
			save(chunk, hive);
		}
		List<Zombie> own = level.getEntitiesOfClass(Zombie.class, new AABB(heart).inflate(ROAM + 32.0, 64.0, ROAM + 32.0),
			z -> z.isAlive() && heart.equals(z.getAttached(HOME)));
		int inside = 0;
		for (Zombie z : own) {
			if (z.distanceToSqr(Vec3.atBottomCenterOf(heart)) < INSIDE * INSIDE) {
				inside++;
			}
		}
		// cleared: nothing of its own inside, and its nest burning (or burnt away)
		if (inside == 0 && burning(level, heart)) {
			save(chunk, new Hive(heart, hive.next(), now + QUIET, hive.bloodDay()));
			level.playSound(null, heart, net.minecraft.sounds.SoundEvents.ZOMBIE_VILLAGER_CURE, net.minecraft.sounds.SoundSource.HOSTILE, 0.6F, 0.5F);
			return;
		}
		if (player == null) {
			return;
		}
		boolean bloodWave = blood && hive.bloodDay() != day;
		if (now < hive.next() && !bloodWave) {
			return;
		}
		RandomSource random = level.getRandom();
		int count = WAVE_MIN + random.nextInt(WAVE_MAX - WAVE_MIN + 1);
		if (level.isDarkOutside()) {
			count = Math.round(count * NIGHT);
		}
		count = Math.min(count, OUT_CAP - own.size());
		wave(level, heart, count, random);
		save(chunk, new Hive(heart, now + WAVE_EVERY_MIN + random.nextInt(WAVE_EVERY_MAX - WAVE_EVERY_MIN + 1), 0L, bloodWave ? day : hive.bloodDay()));
	}

	private static void save(LevelChunk chunk, Hive hive) {
		chunk.setAttached(HIVE, hive);
		chunk.markUnsaved();
	}

	/** {@code count} of the dead climb out of the hole and stand round it. */
	private static void wave(ServerLevel level, BlockPos heart, int count, RandomSource random) {
		int made = 0;
		for (int tries = 0; made < count && tries < count * 4; tries++) {
			int x = heart.getX() + random.nextInt(REACH * 2 + 1) - REACH;
			int z = heart.getZ() + random.nextInt(REACH * 2 + 1) - REACH;
			if (!FutureHoldouts.inside(level, x, z, heart.getY()) && !FutureHoldouts.open(level, x, z, heart.getY())) {
				continue;
			}
			Zombie feral = FutureFerals.spawn(level, x, heart.getY(), z, random);
			if (feral != null) {
				feral.setAttached(HOME, heart);
				made++;
			}
		}
		if (made > 0) {
			level.playSound(null, heart, net.minecraft.sounds.SoundEvents.ZOMBIE_AMBIENT, net.minecraft.sounds.SoundSource.HOSTILE, 1.5F, 0.6F);
		}
	}

	// ---------------------------------------------------------------- the look

	/** The nest round the hole's mouth: hay and rotten bedding on the four sides. */
	private static void nest(ServerLevel level, BlockPos heart) {
		BlockState[] stuff = {Blocks.HAY_BLOCK.defaultBlockState(), Blocks.WOOL.pick(DyeColor.BROWN).defaultBlockState()};
		int n = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			for (int s = 0; s <= 1; s++) {
				BlockPos at = heart.relative(d, 2).relative(d.getClockWise(), s);
				if (FutureHoldouts.clear(level, at)) {
					set(level, at, stuff[n++ % stuff.length]);
				}
			}
		}
	}

	/**
	 * Whether the nest is burning, or has burnt away: of its spots ({@link #nest}), more stand empty than still hold it.
	 * A spot it never could take (a wall, bone, a carpet) counts neither way, so a small nest in a cramped room isn't
	 * taken for a burnt one.
	 */
	private static boolean burning(ServerLevel level, BlockPos heart) {
		for (BlockPos at : BlockPos.betweenClosed(heart.offset(-3, -1, -3), heart.offset(3, 2, 3))) {
			if (level.getBlockState(at).getBlock() instanceof BaseFireBlock) {
				return true;
			}
		}
		int nest = 0, gone = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			for (int s = 0; s <= 1; s++) {
				BlockPos at = heart.relative(d, 2).relative(d.getClockWise(), s);
				BlockState state = level.getBlockState(at);
				if (state.is(Blocks.HAY_BLOCK) || state.is(Blocks.WOOL.pick(DyeColor.BROWN))) {
					nest++;
				} else if (FutureHoldouts.clear(level, at)) {
					gone++;
				}
			}
		}
		return gone > nest;
	}

	private static void build(ServerLevel level, BlockPos core, Direction out, int street, RandomSource random) {
		Direction side = out.getClockWise();
		// the doorway smashed out, two wide, a web caught in it
		for (int i = 1; i <= TinkererWorkshop.DOOR_SEARCH; i++) {
			BlockPos at = core.relative(out, i);
			if (FutureHoldouts.open(level, at.getX(), at.getZ(), street)) {
				break;
			}
			if (!FutureHoldouts.inside(level, at.getX(), at.getZ(), street)) {
				for (int w = 0; w <= 1; w++) {
					for (int h = 0; h <= 1; h++) {
						set(level, at.relative(side, w).above(h), Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		// the floor: mud, dried blood soaked in, bone, torn bedding, webs under the ceiling
		for (int x = -REACH - 2; x <= REACH + 2; x++) {
			for (int z = -REACH - 2; z <= REACH + 2; z++) {
				BlockPos at = core.offset(x, 0, z);
				if (!FutureHoldouts.inside(level, at.getX(), at.getZ(), street)) {
					continue;
				}
				int roll = random.nextInt(12);
				BlockPos floor = at.below();
				if (roll < 3) {
					set(level, floor, Blocks.MUD.defaultBlockState());
				} else if (roll < 5) {
					set(level, floor, (random.nextBoolean() ? Blocks.DYED_TERRACOTTA.pick(DyeColor.RED) : Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN)).defaultBlockState());
				}
				if (!FutureHoldouts.clear(level, at)) {
					continue;
				}
				int top = random.nextInt(14);
				if (top == 0) {
					set(level, at, Blocks.BONE_BLOCK.defaultBlockState());
				} else if (top < 3) {
					set(level, at, Blocks.CARPET.pick(random.nextBoolean() ? DyeColor.WHITE : DyeColor.LIGHT_GRAY).defaultBlockState());
				} else if (top < 5) {
					for (int h = 4; h >= 2; h--) {
						if (FutureHoldouts.clear(level, at.above(h)) && !FutureHoldouts.clear(level, at.above(h + 1))) {
							set(level, at.above(h), Blocks.COBWEB.defaultBlockState());
							break;
						}
					}
				}
			}
		}
		// the hole: two by two, black, down to the basement, with the nest round its mouth
		for (int x = 0; x <= 1; x++) {
			for (int z = 0; z <= 1; z++) {
				for (int d = 0; d <= 1; d++) {
					set(level, core.offset(x, d, z), Blocks.AIR.defaultBlockState());
				}
				for (int d = 1; d <= DEPTH; d++) {
					BlockPos at = core.offset(x, -d, z);
					set(level, at, d == DEPTH ? Blocks.SOUL_SOIL.defaultBlockState() : Blocks.AIR.defaultBlockState());
				}
			}
		}
		// its sides, so the hole stays a hole
		for (int d = 1; d < DEPTH; d++) {
			for (int x = -1; x <= 2; x++) {
				for (int z = -1; z <= 2; z++) {
					if (x >= 0 && x <= 1 && z >= 0 && z <= 1) {
						continue;
					}
					BlockPos at = core.offset(x, -d, z);
					if (FutureHoldouts.clear(level, at)) {
						set(level, at, (random.nextBoolean() ? Blocks.MUD : Blocks.PACKED_MUD).defaultBlockState());
					}
				}
			}
		}
		set(level, core.offset(0, -DEPTH + 1, 0), Blocks.BONE_BLOCK.defaultBlockState());
		nest(level, core);
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_ALL);
	}
}
