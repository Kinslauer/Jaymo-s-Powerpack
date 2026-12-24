package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.FireSmog;
import com.jaymoskingdoms.disasters.Storms;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Heavy smoke over big fires, on this side only (Andy, 2026-11-19: a burning forest threw almost no smoke). Any fire
 * counts, a wildfire ({@code Calamities}), an imp's blaze or a player's, but only a big one smokes: a campfire or a lone
 * burning block stays as it was.
 * <ul>
 * <li>Each tick a few columns round the camera are looked at (the top of each, where a burning canopy's fire sits).
 * What burns is tallied in 8x8 cells, which cool off on their own, so each cell knows about how many fires it holds.</li>
 * <li>A cell with enough fire puffs big dark plumes ({@link StormParticle#SMOKE}) that rise, swell, pale and lean
 * downwind as they climb; the bigger the blaze round it, the bigger the puffs and the more of them. All the plumes
 * together share one budget a tick (a third of it in low-end mode, {@code /lowend}), so a whole forest burning costs
 * no more than a few hundred puffs.</li>
 * <li>Over any large flame (a burning house, a burning tree, a forest), a dark bank of smog gathers high up where the
 * plumes end ({@link StormParticle#PALL}): big, slow, dark grey puffs that hang there, drift downwind and linger a minute
 * or two after the fire is out (Andy, 2026-11-20). The server says where the large flames are, out to 512 blocks
 * ({@link FireSmog}), so a pall, and a plume under it, can be seen from afar. The smog shares a budget of its own.</li>
 * <li>Under the column and the high smog, a low bank settles too (Andy, 2026-11-26: "the smoke should settle closer to the
 * ground, and plume out to the maximum of where it is now", then "keep both"): more plume puffs that rise only a little and
 * spread out sideways as they settle ({@link #settle}), and a bank of smog a few blocks over the flames that spreads as wide
 * as the biggest blaze's high smog, round every large flame. Breathing it a long while makes you sick
 * ({@code SmokeSickness}). Each has a budget of its own.</li>
 * <li>On the ground under the flames, whether they burn on the forest floor or up in a canopy, thick black smoke banks
 * up ({@link #smother}): it hardly rises and drifts with the wind, so a big blaze is hidden even seen from outside it.</li>
 * <li>Near a big blaze and out under the sky, the air fills with smoke: the fog closes in and browns
 * ({@link #haze}, read by {@code SkiesFogMixin} with the weather's other fogs).</li>
 * </ul>
 * Not in the Nether: its roof hides the columns' tops, and its fires are everywhere.
 */
public final class FireSmoke {
	/** Columns looked at a tick (and in low-end mode), and how far round the camera (blocks, each way). */
	static final int SAMPLES = 96, LOW_SAMPLES = 40, RANGE = 112;
	/** Cells are 2^CELL blocks across. */
	static final int CELL = 3;
	/** How much of a cell's tally is left after a tick: it forgets a fire that has gone out in about ten seconds. */
	static final float COOL = 0.995F;
	/** A cell smokes once it holds about this many fires; one under half a fire is forgotten. */
	static final float SMOKES_FROM = 6.0F, FORGET = 0.5F;
	/** Puffs a tick for each fire in a cell, and the most a tick for every plume together (normal, low-end). */
	static final float PUFFS_PER_FIRE = 0.012F, BUDGET = 1.2F, LOW_BUDGET = 0.4F;
	/** A puff's size (blocks) for a small blaze and for one of BIG fires or more round it (its cell and the 8 next to it). */
	static final float SIZE_SMALL = 5.0F, SIZE_BIG = 13.0F, BIG = 120.0F;
	/** How long a puff lasts (ticks), how fast it starts rising (blocks a tick), and how much it swells by the end (times). */
	static final int LIFE_MIN = 300, LIFE_MAX = 460;
	static final float RISE_MIN = 0.1F, RISE_MAX = 0.16F, SWELL = 1.6F;
	/** Settling puffs (the low bank's plumes): puffs a tick for each fire in a cell, the most a tick for all of them
	 * (normal, low-end), how fast they start rising, and how fast they spread out sideways by the end of their life (blocks
	 * a tick; least, most; each covers about half that times its life). */
	static final float SETTLE_PER_FIRE = 0.008F, SETTLE_BUDGET = 0.8F, SETTLE_LOW_BUDGET = 0.25F;
	static final float SETTLE_RISE_MIN = 0.045F, SETTLE_RISE_MAX = 0.07F, SPREAD_MIN = 0.04F, SPREAD_MAX = 0.09F;
	/** Its grey (by day) at the foot and the top, and how thick it is at the foot. */
	static final float GREY_FOOT = 0.22F, GREY_TOP = 0.46F, ALPHA = 0.55F;
	/** The plume's black core (one puff in {@link #CORE_EVERY} of the budget): its size, life and rise against a plume
	 * puff's, its grey at the foot and how thick. */
	static final int CORE_EVERY = 3;
	static final float CORE_SIZE = 0.45F, CORE_LIFE = 0.45F, CORE_RISE = 0.6F, CORE_GREY = 0.05F, CORE_ALPHA = 0.85F;
	/** How lit from below by the flames a plume's puff and a ground bank's start out (0..1; {@link StormParticle#lit}). */
	static final float PLUME_LIT = 0.6F, GROUND_LIT = 0.4F;
	/** How fast it leans with the wind once aloft, as a share of the wind's own drift. */
	static final float LEAN = 1.5F;
	/** Smog: puffs a tick for each fire under it, and the most a tick for every pall together (normal, low-end). A pall's
	 * fire counts as big at PALL_BIG fires more than the least the server sends ({@code FireSmog.FROM}). */
	static final float PALL_PER_FIRE = 0.003F, PALL_BUDGET = 0.15F, PALL_LOW_BUDGET = 0.05F, PALL_BIG = 120.0F;
	/** How high over the highest flame it hangs (blocks; a small fire's, a big one's, and how much either way), how far it
	 * spreads from the fire each way and how far downwind (small, big). */
	static final float PALL_HEIGHT = 30.0F, PALL_HEIGHT_BIG = 48.0F, PALL_HEIGHT_SPREAD = 6.0F;
	static final float PALL_SPREAD = 8.0F, PALL_SPREAD_BIG = 18.0F, PALL_DOWNWIND = 8.0F, PALL_DOWNWIND_BIG = 24.0F;
	/** A smog puff's size (blocks) over a small and over a big fire; how much it swells. */
	static final float PALL_SIZE_SMALL = 12.0F, PALL_SIZE_BIG = 28.0F, PALL_SWELL = 0.5F;
	/** The low bank of smog: puffs a tick for each fire under it, the most a tick for all of them (normal, low-end), how
	 * high over the highest flame it hangs (small fire, big, how much either way), and how far it spreads each way and
	 * downwind (the high smog's widest, for every fire). Its puffs are the high smog's size, life and grey. */
	static final float BANK_PER_FIRE = 0.003F, BANK_BUDGET = 0.15F, BANK_LOW_BUDGET = 0.05F;
	static final float BANK_HEIGHT = 7.0F, BANK_HEIGHT_BIG = 11.0F, BANK_HEIGHT_SPREAD = 3.0F;
	static final float BANK_SPREAD = PALL_SPREAD_BIG, BANK_DOWNWIND = PALL_DOWNWIND_BIG;
	/** How long a smog puff lasts (ticks; over a big fire, and a small one's share of that), how fast it drifts as a share of
	 * the wind, its grey by day (a big fire's is darker) and how thick it is. */
	static final int PALL_LIFE_MIN = 1400, PALL_LIFE_MAX = 2200;
	static final float PALL_LIFE_SMALL = 0.65F, PALL_DRIFT = 0.5F, PALL_GREY = 0.27F, PALL_GREY_BIG = 0.18F, PALL_ALPHA = 0.62F;
	/** A large flame further off than the columns looked at here still sends up a plume: puffs a tick for each fire, and the
	 * most a tick for all of them (normal, low-end). */
	static final float FAR_PER_FIRE = 0.01F, FAR_BUDGET = 0.5F, FAR_LOW_BUDGET = 0.15F;
	/** The smoky air: fires within HAZE_RANGE blocks count (the nearer the more), HAZE_FULL of them at the camera's
	 * door make it full; how fast it comes and goes (a tick). Indoors only what seeps in through a gap or an open door upwind
	 * ({@link CalamitiesClient#exposure}) comes in, this much of itself; shut in, none. */
	static final double HAZE_RANGE = 48.0;
	static final float HAZE_FULL = 60.0F, HAZE_EASE = 0.004F, INDOORS = 0.35F;
	/** How far you can see in full smoke (blocks), and its colour by day. {@code SkiesFogMixin} reads both. */
	public static final float HAZE_SIGHT = 36.0F;
	public static final float[] HAZE_COLOUR = {0.47F, 0.39F, 0.33F};
	/** How thick the smoky air is at the camera, 0..1 (eased). */
	public static float haze;
	/** Smoke on the ground (Andy, 2026-11-23: "the thick black smoke should generate at ground level, right overtop the
	 * flames, to show reduced visibility even from outside the fire"): puffs for each burning block a look finds in a big
	 * enough blaze, and the most a tick (normal, low-end). */
	static final int GROUND_PER_FIRE = 2;
	static final float GROUND_BUDGET = 4.0F, GROUND_LOW_BUDGET = 1.5F;
	/** A ground puff's size (blocks, small and big blaze), its life (ticks), how slowly it rises, how much it swells, its
	 * near-black grey at the foot and top, and how thick it is. */
	static final float GROUND_SIZE_SMALL = 3.5F, GROUND_SIZE_BIG = 7.0F;
	static final int GROUND_LIFE_MIN = 160, GROUND_LIFE_MAX = 260;
	static final float GROUND_RISE_MIN = 0.015F, GROUND_RISE_MAX = 0.035F, GROUND_SWELL = 0.9F;
	static final float GROUND_GREY_FOOT = 0.05F, GROUND_GREY_TOP = 0.13F, GROUND_ALPHA = 0.8F;
	/** Where a ground puff starts (Andy, 2026-11-24: "still too high, make it start just above ground level, not the
	 * flames"): on the ground under the fire, not up at a burning canopy, and up to this much over it (blocks); the
	 * deepest a column is walked down to find that ground. */
	static final float GROUND_LIFT = 0.5F;
	static final int GROUND_DEPTH = 48;
	/** How often low-end mode is asked about (ticks). */
	static final int LOW_CHECK = 40;

	private static final class Cell {
		/** Fires found, each worth the columns one sample stands for, cooling every tick. */
		float tally;
		/** The height of the last fire found in it, and the puffs owed (plume, settling). */
		int top;
		float carry, settleCarry;

		float fires() {
			return this.tally * (1.0F - COOL);
		}
	}

	private static final Long2ObjectOpenHashMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();
	/** The large flames the server last told of, and the smog and far plume puffs owed to each (by where it is). */
	private static List<FireSmog.Source> sources = List.of();
	private static final Long2FloatOpenHashMap PALL_OWED = new Long2FloatOpenHashMap(), FAR_OWED = new Long2FloatOpenHashMap(),
		BANK_OWED = new Long2FloatOpenHashMap();
	private static boolean low;
	private static int clock;
	/** Whose screen the smoke was last made for: a lore film's, or null for the world's own ({@code LoreFilmClient#screen}). */
	private static @org.jspecify.annotations.Nullable Object screen;

	private FireSmoke() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(FireSmog.Sync.TYPE, (payload, context) -> context.client().execute(() -> heard(payload.sources())));
	}

	static void clear() {
		CELLS.clear();
		haze = 0.0F;
		heard(List.of());
	}

	/** The server's new list: what's owed to a fire no longer on it is dropped. */
	private static void heard(List<FireSmog.Source> now) {
		sources = now;
		if (PALL_OWED.isEmpty() && FAR_OWED.isEmpty() && BANK_OWED.isEmpty()) {
			return;
		}
		LongOpenHashSet keep = new LongOpenHashSet();
		for (FireSmog.Source src : now) {
			keep.add(BlockPos.asLong(src.x(), 0, src.z()));
		}
		PALL_OWED.keySet().removeIf(k -> !keep.contains(k));
		FAR_OWED.keySet().removeIf(k -> !keep.contains(k));
		BANK_OWED.keySet().removeIf(k -> !keep.contains(k));
	}

	static void tick(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		if (level.dimension() == Level.NETHER) {
			if (!CELLS.isEmpty()) {
				CELLS.clear();
			}
			haze = Math.max(0.0F, haze - HAZE_EASE * 4.0F);
			return;
		}
		if (clock++ % LOW_CHECK == 0) {
			low = CloudDecks.lowEnd();
		}
		// A lore film's sky is its own, and so is the world's: when a film begins or ends, the fires counted for the other
		// are forgotten here, and the smoke already hung for them goes out (StormParticle#tick). While a film plays only
		// the fires of its own set are counted (look), and the large flames the world tells of hang nothing.
		Object now = com.jaymoskingdoms.client.films.LoreFilmClient.screen();
		if (now != screen) {
			screen = now;
			CELLS.clear();
			PALL_OWED.clear();
			FAR_OWED.clear();
			BANK_OWED.clear();
			haze = 0.0F;
		}
		look(minecraft, level, eye, random);
		float near = cool(eye);
		float open = CalamitiesClient.exposure(level, eye);
		float target = Mth.clamp(near / HAZE_FULL, 0.0F, 1.0F) * (open >= 1.0F ? 1.0F : open > 0.0F ? INDOORS : 0.0F);
		haze = haze < target ? Math.min(target, haze + HAZE_EASE) : Math.max(target, haze - HAZE_EASE);
		if (!CELLS.isEmpty()) {
			puff(minecraft, level, random);
		}
		if (!sources.isEmpty() && screen == null) {
			pall(minecraft, level, eye, random);
		}
	}

	/** Looks at a few columns round the camera, at the top (a burning canopy) and at the ground under any leaves, tallies
	 * the fires found, and puts ground smoke right over each one in a big enough blaze. */
	private static void look(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		int samples = low ? LOW_SAMPLES : SAMPLES;
		float worth = (float)((RANGE * 2 + 1) * (RANGE * 2 + 1)) / samples;
		float ground = low ? GROUND_LOW_BUDGET : GROUND_BUDGET;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int cx = Mth.floor(eye.x), cz = Mth.floor(eye.z);
		for (int i = 0; i < samples; i++) {
			int x = cx + random.nextInt(RANGE * 2 + 1) - RANGE, z = cz + random.nextInt(RANGE * 2 + 1) - RANGE;
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			int floor = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			boolean top = level.getBlockState(at.set(x, y, z)).is(BlockTags.FIRE) && (screen == null || com.jaymoskingdoms.client.films.LoreFilmClient.own(at));
			boolean under = floor != y && level.getBlockState(at.set(x, floor, z)).is(BlockTags.FIRE)
				&& (screen == null || com.jaymoskingdoms.client.films.LoreFilmClient.own(at));
			if (!top && !under) {
				continue;
			}
			Cell cell = CELLS.computeIfAbsent(BlockPos.asLong(x >> CELL, 0, z >> CELL), k -> new Cell());
			cell.tally += worth;
			cell.top = top ? y : floor;
			if (ground >= 1.0F && cell.fires() >= SMOKES_FROM && StormsClient.cloudSprites != null) {
				float blaze = Mth.clamp(round(x >> CELL, z >> CELL) / BIG, 0.0F, 1.0F);
				int foot = floorUnder(level, at, x, under ? floor : y, z);
				for (int n = 0; n < GROUND_PER_FIRE && ground >= 1.0F; n++, ground -= 1.0F) {
					smother(minecraft, level, random, x + random.nextDouble(), foot + GROUND_LIFT * random.nextDouble(), z + random.nextDouble(), blaze);
				}
			}
		}
	}

	/** The ground under a fire at (x, y, z): down through the leaves, logs, air and plants of a burning wood to the first
	 * other block (or water), at most GROUND_DEPTH down. */
	private static int floorUnder(ClientLevel level, BlockPos.MutableBlockPos at, int x, int y, int z) {
		int bottom = Math.max(level.getMinY(), y - GROUND_DEPTH);
		while (y > bottom) {
			BlockState below = level.getBlockState(at.set(x, y - 1, z));
			if (!below.getFluidState().isEmpty() || !below.isAir() && !below.canBeReplaced() && !below.is(BlockTags.LEAVES) && !below.is(BlockTags.LOGS) && !below.is(BlockTags.FIRE)) {
				break;
			}
			y--;
		}
		return y;
	}

	/** One puff of thick black smoke at (x, y, z), on the ground under a flame, in a blaze of {@code blaze} (0..1): it hardly rises,
	 * spreads and drifts with the wind, so a burning wood is hidden behind it even seen from outside. */
	private static void smother(Minecraft minecraft, ClientLevel level, RandomSource random, double x, double y, double z, float blaze) {
		float size = Mth.lerp(blaze, GROUND_SIZE_SMALL, GROUND_SIZE_BIG) * (0.8F + random.nextFloat() * 0.4F);
		int life = Mth.nextInt(random, GROUND_LIFE_MIN, GROUND_LIFE_MAX);
		float rise = Mth.lerp(random.nextFloat(), GROUND_RISE_MIN, GROUND_RISE_MAX);
		double wx = Math.cos(Storms.clientWindAngle) * Storms.clientWindSpeed, wz = Math.sin(Storms.clientWindAngle) * Storms.clientWindSpeed;
		minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.SMOKE, 0, size, life,
			GROUND_GREY_FOOT, GROUND_GREY_FOOT, GROUND_GREY_FOOT, GROUND_ALPHA).smoke(rise, wx, wz, GROUND_SWELL, GROUND_GREY_FOOT, GROUND_GREY_TOP).lit(GROUND_LIT));
	}

	/** Every cell cools, the cold or far ones are forgotten; how many fires are near the camera (the nearer the more). */
	private static float cool(Vec3 eye) {
		float near = 0.0F;
		double far = (RANGE + 16.0) * (RANGE + 16.0);
		for (Iterator<Long2ObjectMap.Entry<Cell>> it = CELLS.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
			Long2ObjectMap.Entry<Cell> e = it.next();
			Cell cell = e.getValue();
			cell.tally *= COOL;
			double x = ((BlockPos.getX(e.getLongKey()) << CELL) + 4.0) - eye.x, z = ((BlockPos.getZ(e.getLongKey()) << CELL) + 4.0) - eye.z;
			double d2 = x * x + z * z;
			if (cell.fires() < FORGET || d2 > far) {
				it.remove();
				continue;
			}
			if (d2 < HAZE_RANGE * HAZE_RANGE && Math.abs(cell.top - eye.y) < HAZE_RANGE) {
				near += cell.fires() * (float)(1.0 - Math.sqrt(d2) / HAZE_RANGE);
			}
		}
		return near;
	}

	/** Each cell that holds a big enough fire puffs its share of this tick's budget. */
	private static void puff(Minecraft minecraft, ClientLevel level, RandomSource random) {
		if (StormsClient.cloudSprites == null) {
			return;
		}
		float wanted = 0.0F;
		for (Cell cell : CELLS.values()) {
			if (cell.fires() >= SMOKES_FROM) {
				wanted += cell.fires() * PUFFS_PER_FIRE;
			}
		}
		if (wanted <= 0.0F) {
			return;
		}
		float share = Math.min(1.0F, (low ? LOW_BUDGET : BUDGET) / wanted);
		float settleShare = Math.min(1.0F, (low ? SETTLE_LOW_BUDGET : SETTLE_BUDGET) / (wanted / PUFFS_PER_FIRE * SETTLE_PER_FIRE));
		double drift = Storms.clientWindSpeed * LEAN;
		double wx = Math.cos(Storms.clientWindAngle) * drift, wz = Math.sin(Storms.clientWindAngle) * drift;
		for (Long2ObjectMap.Entry<Cell> e : CELLS.long2ObjectEntrySet()) {
			Cell cell = e.getValue();
			if (cell.fires() < SMOKES_FROM) {
				continue;
			}
			cell.carry += cell.fires() * PUFFS_PER_FIRE * share;
			cell.settleCarry += cell.fires() * SETTLE_PER_FIRE * settleShare;
			int n = (int)cell.carry, m = (int)cell.settleCarry;
			cell.carry -= n;
			cell.settleCarry -= m;
			if (n == 0 && m == 0) {
				continue;
			}
			int gx = BlockPos.getX(e.getLongKey()), gz = BlockPos.getZ(e.getLongKey());
			float blaze = Mth.clamp(round(gx, gz) / BIG, 0.0F, 1.0F);
			for (int i = 0; i < n; i++) {
				if (i % CORE_EVERY == CORE_EVERY - 1) {
					// every third puff of the budget is the plume's black core, low over the flames
					core(minecraft, level, random, (gx << CELL) + random.nextDouble() * (1 << CELL), cell.top + 0.5 + random.nextDouble(),
						(gz << CELL) + random.nextDouble() * (1 << CELL), blaze, wx, wz);
					continue;
				}
				plume(minecraft, level, random, (gx << CELL) + random.nextDouble() * (1 << CELL), cell.top + 1.0 + random.nextDouble() * 2.0,
					(gz << CELL) + random.nextDouble() * (1 << CELL), blaze, wx, wz);
			}
			for (int i = 0; i < m; i++) {
				settle(minecraft, level, random, (gx << CELL) + random.nextDouble() * (1 << CELL), cell.top + 1.0 + random.nextDouble() * 2.0,
					(gz << CELL) + random.nextDouble() * (1 << CELL), blaze, wx, wz);
			}
		}
	}

	/** One puff of a plume at (x, y, z), over a blaze of {@code blaze} (0..1), leaning into (wx, wz) aloft. */
	private static void plume(Minecraft minecraft, ClientLevel level, RandomSource random, double x, double y, double z, float blaze, double wx, double wz) {
		float size = Mth.lerp(blaze, SIZE_SMALL, SIZE_BIG) * (0.8F + random.nextFloat() * 0.4F);
		int life = Mth.nextInt(random, LIFE_MIN, LIFE_MAX);
		float rise = Mth.lerp(random.nextFloat(), RISE_MIN, RISE_MAX) * (0.85F + 0.3F * blaze);
		minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.SMOKE, 0, size, life,
			GREY_FOOT, GREY_FOOT * 0.95F, GREY_FOOT * 0.92F, ALPHA).smoke(rise, wx, wz, SWELL, GREY_FOOT, GREY_TOP).lit(PLUME_LIT));
	}

	/**
	 * One puff of a plume's dense, dark core at (x, y, z) (Andy's smoke picks, 2026-12-02): smaller and nearly black,
	 * lit orange by the flames under it, rising slower and paling to the plume's grey as it climbs and spreads.
	 */
	private static void core(Minecraft minecraft, ClientLevel level, RandomSource random, double x, double y, double z, float blaze, double wx, double wz) {
		float size = Mth.lerp(blaze, SIZE_SMALL, SIZE_BIG) * CORE_SIZE * (0.8F + random.nextFloat() * 0.4F);
		int life = (int)(Mth.nextInt(random, LIFE_MIN, LIFE_MAX) * CORE_LIFE);
		float rise = Mth.lerp(random.nextFloat(), RISE_MIN, RISE_MAX) * CORE_RISE;
		minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.SMOKE, 0, size, life,
			CORE_GREY, CORE_GREY * 0.95F, CORE_GREY * 0.92F, CORE_ALPHA).smoke(rise, wx * 0.5, wz * 0.5, SWELL * 1.5F, CORE_GREY, GREY_TOP).lit(1.0F));
	}

	/** One settling puff at (x, y, z), over a blaze of {@code blaze} (0..1): a plume puff that rises only a little and
	 * spreads out sideways as it settles. */
	private static void settle(Minecraft minecraft, ClientLevel level, RandomSource random, double x, double y, double z, float blaze, double wx, double wz) {
		float size = Mth.lerp(blaze, SIZE_SMALL, SIZE_BIG) * (0.8F + random.nextFloat() * 0.4F);
		int life = Mth.nextInt(random, LIFE_MIN, LIFE_MAX);
		float rise = Mth.lerp(random.nextFloat(), SETTLE_RISE_MIN, SETTLE_RISE_MAX) * (0.85F + 0.3F * blaze);
		float way = random.nextFloat() * Mth.TWO_PI, out = Mth.lerp(random.nextFloat(), SPREAD_MIN, SPREAD_MAX);
		minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.SMOKE, 0, size, life,
			GREY_FOOT, GREY_FOOT * 0.95F, GREY_FOOT * 0.92F, ALPHA).smoke(rise, wx, wz, SWELL, GREY_FOOT, GREY_TOP)
			.spread(Mth.cos(way) * out, Mth.sin(way) * out).lit(PLUME_LIT));
	}

	/** Each large flame the server told of gathers its share of this tick's smog high above it; one further off than the
	 * columns looked at here also sends up its plume. */
	private static void pall(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		if (StormsClient.cloudSprites == null) {
			return;
		}
		double near = (RANGE - 8.0) * (RANGE - 8.0);
		float wanted = 0.0F, wantedFar = 0.0F;
		for (FireSmog.Source src : sources) {
			wanted += src.fires() * PALL_PER_FIRE;
			if (away2(src, eye) > near) {
				wantedFar += src.fires() * FAR_PER_FIRE;
			}
		}
		float share = Math.min(1.0F, (low ? PALL_LOW_BUDGET : PALL_BUDGET) / wanted);
		float bankShare = Math.min(1.0F, (low ? BANK_LOW_BUDGET : BANK_BUDGET) / (wanted / PALL_PER_FIRE * BANK_PER_FIRE));
		float shareFar = wantedFar <= 0.0F ? 0.0F : Math.min(1.0F, (low ? FAR_LOW_BUDGET : FAR_BUDGET) / wantedFar);
		double ca = Math.cos(Storms.clientWindAngle), sa = Math.sin(Storms.clientWindAngle);
		double drift = Storms.clientWindSpeed * PALL_DRIFT, lean = Storms.clientWindSpeed * LEAN;
		for (FireSmog.Source src : sources) {
			long key = BlockPos.asLong(src.x(), 0, src.z());
			float blaze = Mth.clamp((src.fires() - FireSmog.FROM) / PALL_BIG, 0.0F, 1.0F);
			float half = 1 << (FireSmog.CELL - 1);
			if (shareFar > 0.0F && away2(src, eye) > near) {
				float owed = FAR_OWED.get(key) + src.fires() * FAR_PER_FIRE * shareFar;
				int n = (int)owed;
				FAR_OWED.put(key, owed - n);
				for (int i = 0; i < n; i++) {
					plume(minecraft, level, random, src.x() + (random.nextDouble() * 2.0 - 1.0) * half, src.top() + 1.0 + random.nextDouble() * 2.0,
						src.z() + (random.nextDouble() * 2.0 - 1.0) * half, blaze, ca * lean, sa * lean);
				}
			}
			float owed = PALL_OWED.get(key) + src.fires() * PALL_PER_FIRE * share;
			int n = (int)owed;
			PALL_OWED.put(key, owed - n);
			float spread = Mth.lerp(blaze, PALL_SPREAD, PALL_SPREAD_BIG), downwind = Mth.lerp(blaze, PALL_DOWNWIND, PALL_DOWNWIND_BIG);
			for (int i = 0; i < n; i++) {
				double down = random.nextDouble() * downwind;
				double x = src.x() + (random.nextDouble() * 2.0 - 1.0) * spread + ca * down;
				double z = src.z() + (random.nextDouble() * 2.0 - 1.0) * spread + sa * down;
				double y = src.top() + Mth.lerp(blaze, PALL_HEIGHT, PALL_HEIGHT_BIG) + (random.nextDouble() * 2.0 - 1.0) * PALL_HEIGHT_SPREAD;
				float size = Mth.lerp(blaze, PALL_SIZE_SMALL, PALL_SIZE_BIG) * (0.8F + random.nextFloat() * 0.4F);
				int life = (int)(Mth.nextInt(random, PALL_LIFE_MIN, PALL_LIFE_MAX) * Mth.lerp(blaze, PALL_LIFE_SMALL, 1.0F));
				float grey = Mth.lerp(blaze, PALL_GREY, PALL_GREY_BIG) * (0.9F + random.nextFloat() * 0.2F);
				minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.PALL, 0, size, life,
					grey, grey * 0.97F, grey * 0.95F, PALL_ALPHA).pall(ca * drift, sa * drift, PALL_SWELL));
			}
			owed = BANK_OWED.get(key) + src.fires() * BANK_PER_FIRE * bankShare;
			n = (int)owed;
			BANK_OWED.put(key, owed - n);
			for (int i = 0; i < n; i++) {
				double down = random.nextDouble() * BANK_DOWNWIND;
				double x = src.x() + (random.nextDouble() * 2.0 - 1.0) * BANK_SPREAD + ca * down;
				double z = src.z() + (random.nextDouble() * 2.0 - 1.0) * BANK_SPREAD + sa * down;
				double y = src.top() + Mth.lerp(blaze, BANK_HEIGHT, BANK_HEIGHT_BIG) + (random.nextDouble() * 2.0 - 1.0) * BANK_HEIGHT_SPREAD;
				smog(minecraft, level, random, x, y, z, blaze, ca * drift, sa * drift);
			}
		}
	}

	/** One big, slow puff of smog at (x, y, z) over a blaze of {@code blaze} (0..1), drifting (dx, dz) a tick. */
	private static void smog(Minecraft minecraft, ClientLevel level, RandomSource random, double x, double y, double z, float blaze, double dx, double dz) {
		float size = Mth.lerp(blaze, PALL_SIZE_SMALL, PALL_SIZE_BIG) * (0.8F + random.nextFloat() * 0.4F);
		int life = (int)(Mth.nextInt(random, PALL_LIFE_MIN, PALL_LIFE_MAX) * Mth.lerp(blaze, PALL_LIFE_SMALL, 1.0F));
		float grey = Mth.lerp(blaze, PALL_GREY, PALL_GREY_BIG) * (0.9F + random.nextFloat() * 0.2F);
		minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.PALL, 0, size, life,
			grey, grey * 0.97F, grey * 0.95F, PALL_ALPHA).pall(dx, dz, PALL_SWELL));
	}

	private static double away2(FireSmog.Source src, Vec3 eye) {
		double dx = src.x() - eye.x, dz = src.z() - eye.z;
		return dx * dx + dz * dz;
	}

	/** How many fires burn in the cell at (gx, gz) and the eight round it. */
	private static float round(int gx, int gz) {
		float sum = 0.0F;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				Cell c = CELLS.get(BlockPos.asLong(gx + dx, 0, gz + dz));
				if (c != null) {
					sum += c.fires();
				}
			}
		}
		return sum;
	}
}
