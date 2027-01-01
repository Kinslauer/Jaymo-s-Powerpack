package com.jaymospowers.client.wet;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.sound.ImmersiveSounds;
import com.jaymospowers.core.wet.PuddleBlock;
import com.jaymospowers.core.wet.Puddles;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Lays the puddles on this client, as blocks only it has (the way Puddles &amp; Floods does; MIT, pigcart,
 * {@code licenses/puddles-floods}): they are baked into the ground's own mesh, so a lying puddle costs nothing each frame.
 * <ul>
 * <li><b>Rain</b>: a chunk a tick is gone over ({@link #sweep}), the nearest ones twice as often, and its puddles laid and
 * taken up all at once by {@link Puddles#lies}, so one chunk is redrawn once however many it gets. As the server's
 * {@link Puddles.Height} sinks they dry from their edges in.</li>
 * <li><b>Other water</b>: under a drip that fell a way (an icicle, a leaf), where snow melted, round a spilled cauldron.</li>
 * <li><b>Colours</b>: where a potion broke, and blood once enough of it has gathered ({@link BloodPools}).</li>
 * </ul>
 */
public final class PuddlesClient {
	/** Chunks around the player puddles are laid in, and in low-end mode. */
	static final int CHUNKS = 6, CHUNKS_LOW = 3, NEAR = 1;
	/** How long the others lie (ticks), and the most of them at once. */
	static final int DRIP_LIFE = 800, MELT_LIFE = 1800, SPILL_LIFE = 1800, POTION_LIFE = 2400, MOST = 160, MOST_LOW = 60;
	/** A drop has to have fallen this far to leave one (blocks: more than a wet body's own drips do), and the chance it does. */
	public static final double DRIP_FELL = 1.6;
	static final float DRIP_CHANCE = 0.25F, MELT_CHANCE = 0.5F, POTION_BESIDE = 0.45F;
	/** Snow melts by itself where the light is over this (as the game has it). */
	static final int MELT_LIGHT = 11;
	/** (KNOWN_SHAPE: no other block is told; a client's own puddles are none of their business) */
	private static final int QUIET = 16;
	static final float STEP_VOLUME = 0.3F, RUN_VOLUME = 0.45F;
	/** What a tinted puddle with no colour kept shows, and water's (a water bottle's splash). */
	private static final int PLAIN = 0x3F76E4, WATER_BOTTLE = 0x385DC6;

	/** One that isn't rain's: when it goes, and whether it's blood (which {@link BloodPools} takes up itself). */
	private record Other(long until, boolean blood) {
	}

	private record Later(long at, Runnable what) {
	}

	private static Puddles.@Nullable Height told;
	private static @Nullable ClientLevel in;
	/** Rain's puddles by chunk. */
	private static final Long2ObjectOpenHashMap<LongOpenHashSet> RAIN = new Long2ObjectOpenHashMap<>();
	private static final Long2ObjectOpenHashMap<Other> OTHER = new Long2ObjectOpenHashMap<>();
	/** (read by the threads that mesh the ground) */
	private static final Map<Long, Integer> TINTS = new ConcurrentHashMap<>();
	/** Puddles that lost their floor or were built into: seen to next tick, never in the middle of the game's own change. */
	private static final LongArrayList CHANGED = new LongArrayList();
	private static final List<Later> LATER = new ArrayList<>();
	/** Snow somebody dug just now (it didn't melt). */
	private static final LongOpenHashSet DUG = new LongOpenHashSet();
	private static final List<int[]> ROUND = around(CHUNKS), ROUND_LOW = around(CHUNKS_LOW), CLOSE = around(NEAR);
	private static int turn, closeTurn;
	private static boolean ours;

	private PuddlesClient() {
	}

	public static void init() {
		BlockColorRegistry.register(List.of(BlockTintSources.water()), Puddles.WATER);
		BlockColorRegistry.register(List.of(new BlockTintSource() {
			@Override
			public int color(BlockState state) {
				return 0xFF000000 | PLAIN;
			}

			@Override
			public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				return 0xFF000000 | TINTS.getOrDefault(pos.asLong(), PLAIN);
			}
		}), Puddles.TINTED);
		ClientPlayNetworking.registerGlobalReceiver(Puddles.Height.TYPE, (payload, context) -> told = payload);
		ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> unloaded(chunk.getPos()));
		ClientTickEvents.END_CLIENT_TICK.register(PuddlesClient::tick);
	}

	private static void unloaded(ChunkPos chunk) {
		RAIN.remove(chunk.pack());
		OTHER.keySet().removeIf((long cell) -> {
			if (BlockPos.getX(cell) >> 4 != chunk.x() || BlockPos.getZ(cell) >> 4 != chunk.z()) {
				return false;
			}
			TINTS.remove(cell);
			BloodPools.gone(BlockPos.of(cell));
			return true;
		});
	}

	private static List<int[]> around(int chunks) {
		List<int[]> list = new ArrayList<>();
		for (int x = -chunks; x <= chunks; x++) {
			for (int z = -chunks; z <= chunks; z++) {
				if (x * x + z * z <= chunks * chunks + 1) {
					list.add(new int[] {x, z});
				}
			}
		}
		list.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
		return List.copyOf(list);
	}

	/** How high the rain water stands here. */
	static int height(ClientLevel level) {
		Puddles.Height height = told;
		return height == null || height.world() != level.dimension().identifier().hashCode() ? 0 : height.height();
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level != in) {
			RAIN.clear();
			OTHER.clear();
			TINTS.clear();
			CHANGED.clear();
			LATER.clear();
			DUG.clear();
			BloodPools.clear();
			in = level;
		}
		if (level == null || minecraft.player == null || minecraft.isPaused()) {
			return;
		}
		long now = level.getGameTime();
		if (!CHANGED.isEmpty()) {
			long[] changed = CHANGED.toLongArray();
			CHANGED.clear();
			for (long cell : changed) {
				check(level, BlockPos.of(cell));
			}
		}
		if (!LATER.isEmpty()) {
			List<Later> due = new ArrayList<>();
			LATER.removeIf(later -> later.at() <= now && due.add(later));
			due.forEach(later -> later.what().run());
			if (LATER.isEmpty()) {
				DUG.clear();
			}
		}
		if (now % 20 == 0) {
			dry(level, now);
			BloodPools.tick(level, now);
		}
		int height = height(level);
		if (height > 0 || !RAIN.isEmpty()) {
			List<int[]> round = LowEndMode.on() ? ROUND_LOW : ROUND;
			int[] at = (now & 1) == 0 ? CLOSE.get(closeTurn++ % CLOSE.size()) : round.get(turn++ % round.size());
			sweep(level, height, (minecraft.player.getBlockX() >> 4) + at[0], (minecraft.player.getBlockZ() >> 4) + at[1]);
		}
	}

	// ---- rain ----

	/** Goes over one chunk: takes up what has dried or lost its ground, lays what the water has reached. */
	private static void sweep(ClientLevel level, int height, int cx, int cz) {
		long key = ChunkPos.pack(cx, cz);
		if (!level.hasChunk(cx, cz)) {
			RAIN.remove(key);
			return;
		}
		LongOpenHashSet lying = RAIN.get(key);
		LongArrayList changed = new LongArrayList();
		if (lying != null) {
			for (LongIterator cells = lying.iterator(); cells.hasNext();) {
				long cell = cells.nextLong();
				BlockPos pos = BlockPos.of(cell);
				if (!level.getBlockState(pos).is(Puddles.WATER)) {
					cells.remove();
				} else if (!OTHER.containsKey(cell) && !Puddles.lies(level, pos, height)) {
					cells.remove();
					set(level, pos, Blocks.AIR.defaultBlockState());
					changed.add(cell);
				}
			}
		}
		if (height > 0) {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int x = cx << 4; x < (cx << 4) + 16; x++) {
				for (int z = cz << 4; z < (cz << 4) + 16; z++) {
					if (!Puddles.gathers(x, z, height)) {
						continue;
					}
					pos.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
					if (level.getBlockState(pos).isAir() && Puddles.lies(level, pos, height)) {
						if (lying == null) {
							lying = new LongOpenHashSet();
							RAIN.put(key, lying);
						}
						set(level, pos, Puddles.WATER.defaultBlockState());
						lying.add(pos.asLong());
						changed.add(pos.asLong());
					}
				}
			}
		}
		if (lying != null && lying.isEmpty()) {
			RAIN.remove(key);
		}
		for (long cell : changed.toLongArray()) {
			join(level, BlockPos.of(cell));
		}
	}

	// ---- the others ----

	/** Lays water at {@code pos} for {@code life} ticks (or keeps what lies there that much longer). */
	static void water(ClientLevel level, BlockPos pos, int life) {
		long cell = pos.asLong();
		Other known = OTHER.get(cell);
		if (known != null && known.blood()) {
			return;
		}
		BlockState there = level.getBlockState(pos);
		if (!there.isAir() && !there.is(Puddles.WATER) || !Puddles.flat(level, pos) || known == null && full()) {
			return;
		}
		OTHER.put(cell, new Other(level.getGameTime() + life, false));
		if (there.isAir()) {
			set(level, pos, Puddles.WATER.defaultBlockState());
			join(level, pos);
		}
	}

	/** Lays a puddle of this colour at {@code pos}, over any water there; {@code blood}: till it's taken up. Returns whether it lies. */
	static boolean tinted(ClientLevel level, BlockPos pos, int colour, int life, boolean blood) {
		long cell = pos.asLong();
		BlockState there = level.getBlockState(pos);
		boolean puddle = there.getBlock() instanceof PuddleBlock;
		if (!there.isAir() && !puddle || !Puddles.flat(level, pos) || !OTHER.containsKey(cell) && full()) {
			return false;
		}
		OTHER.put(cell, new Other(blood ? Long.MAX_VALUE : level.getGameTime() + life, blood));
		Integer was = TINTS.put(cell, colour & 0xFFFFFF);
		if (!there.is(Puddles.TINTED)) {
			LongOpenHashSet rain = RAIN.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
			if (rain != null) {
				rain.remove(cell);
			}
			set(level, pos, Puddles.TINTED.defaultBlockState());
			join(level, pos);
		} else if (was == null || was != (colour & 0xFFFFFF)) {
			int x = SectionPos.blockToSectionCoord(pos.getX()), y = SectionPos.blockToSectionCoord(pos.getY()), z = SectionPos.blockToSectionCoord(pos.getZ());
			level.setSectionRangeDirty(x, y, z, x, y, z);
		}
		return true;
	}

	/** Takes up a puddle that isn't rain's (the next sweep lays the rain's again, if there was some). */
	static void takeUp(ClientLevel level, BlockPos pos) {
		long cell = pos.asLong();
		OTHER.remove(cell);
		TINTS.remove(cell);
		if (level.getBlockState(pos).getBlock() instanceof PuddleBlock) {
			LongOpenHashSet rain = RAIN.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
			if (rain == null || !rain.contains(cell)) {
				set(level, pos, Blocks.AIR.defaultBlockState());
				join(level, pos);
			}
		}
	}

	private static boolean full() {
		return OTHER.size() >= (LowEndMode.on() ? MOST_LOW : MOST);
	}

	private static void dry(ClientLevel level, long now) {
		LongArrayList gone = new LongArrayList();
		OTHER.long2ObjectEntrySet().forEach(entry -> {
			// (its time is up, or the server sent the ground here afresh and it went with it)
			if (entry.getValue().until() <= now || !(level.getBlockState(BlockPos.of(entry.getLongKey())).getBlock() instanceof PuddleBlock)) {
				gone.add(entry.getLongKey());
			}
		});
		for (long cell : gone.toLongArray()) {
			BloodPools.gone(BlockPos.of(cell));
			takeUp(level, BlockPos.of(cell));
		}
	}

	/** (mixin) A drop of water landed after falling {@code fell} blocks. */
	public static void dripped(ClientLevel level, double x, double y, double z, double fell) {
		if (fell >= DRIP_FELL && level.getRandom().nextFloat() < DRIP_CHANCE) {
			water(level, BlockPos.containing(x, y + 0.1, z), DRIP_LIFE);
		}
	}

	/** (mixin) The server took a block away or changed it: snow that melted leaves a puddle, as often as not. */
	public static void serverSet(ClientLevel level, BlockPos pos, BlockState state) {
		if (!state.isAir() || !level.getBlockState(pos).is(Blocks.SNOW)) {
			return;
		}
		boolean warm = level.getBrightness(LightLayer.BLOCK, pos) > MELT_LIGHT
			|| level.getBiome(pos).value().getPrecipitationAt(pos, level.getSeaLevel()) != Biome.Precipitation.SNOW;
		if (warm && level.getRandom().nextFloat() < MELT_CHANCE) {
			BlockPos at = pos.immutable();
			later(level, () -> {
				if (!DUG.contains(at.asLong())) {
					water(level, at, MELT_LIFE);
				}
			});
		}
	}

	/** (mixin) Something broke here: a splash potion (2002, 2007: its colour) or a block (2001: which). */
	public static void levelEvent(ClientLevel level, int type, BlockPos where, int data) {
		BlockPos pos = where.immutable();
		if (type == 2002 || type == 2007) {
			// (it breaks against the ground, or a little over it)
			BlockPos lies = Puddles.floor(level, pos.below()) != Puddles.NONE ? pos : Puddles.floor(level, pos) != Puddles.NONE ? pos.above() : pos.below();
			spill(level, lies, (data & 0xFFFFFF) == WATER_BOTTLE ? -1 : data & 0xFFFFFF, POTION_LIFE, POTION_BESIDE);
		} else if (type == 2001) {
			BlockState broken = Block.stateById(data);
			if (broken.is(Blocks.SNOW)) {
				DUG.add(pos.asLong());
				later(level, () -> {
				});
			} else if (broken.is(Blocks.WATER_CAULDRON)) {
				int full = broken.getValue(LayeredCauldronBlock.LEVEL);
				// (the cauldron itself is still standing there now)
				later(level, () -> spill(level, pos, -1, SPILL_LIFE, full / 3.0F));
			}
		}
	}

	/** A splash at {@code pos} and, by this chance each, on the four sides of it ({@code colour} -1: water). */
	private static void spill(ClientLevel level, BlockPos pos, int colour, int life, float beside) {
		pour(level, pos, colour, life);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (level.getRandom().nextFloat() < beside) {
				pour(level, pos.relative(side), colour, life);
			}
		}
	}

	private static void pour(ClientLevel level, BlockPos pos, int colour, int life) {
		if (colour < 0) {
			water(level, pos, life);
		} else if (!BloodPools.lies(pos)) {
			tinted(level, pos, colour, life, false);
		}
	}

	private static void later(ClientLevel level, Runnable what) {
		LATER.add(new Later(level.getGameTime() + 3, what));
	}

	// ---- the block itself ----

	private static void set(ClientLevel level, BlockPos pos, BlockState state) {
		ours = true;
		try {
			level.setBlock(pos, state, QUIET);
		} finally {
			ours = false;
		}
	}

	/** The puddle at {@code pos} and those beside it get the edges they should have. */
	private static void join(ClientLevel level, BlockPos pos) {
		shape(level, pos);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			shape(level, pos.relative(side));
		}
	}

	private static void shape(ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof PuddleBlock puddle) {
			BlockState should = puddle.at(level, pos);
			if (should != state) {
				set(level, pos, should);
			}
		}
	}

	/** (mixin) Any block here was set, by the server or the player's own hand: puddles in it, on it and beside it are looked at. */
	public static void changed(ClientLevel level, BlockPos pos) {
		if (ours || level != in || RAIN.isEmpty() && OTHER.isEmpty()) {
			return;
		}
		// (or one of ours the game put back, undoing something the player did: nobody has it on their list any more)
		if (known(pos) || level.getBlockState(pos).getBlock() instanceof PuddleBlock) {
			CHANGED.add(pos.asLong());
		}
		BlockPos above = pos.above();
		if (known(above)) {
			CHANGED.add(above.asLong());
		}
	}

	private static boolean known(BlockPos pos) {
		long cell = pos.asLong();
		LongOpenHashSet rain = RAIN.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
		return rain != null && rain.contains(cell) || OTHER.containsKey(cell);
	}

	private static void check(ClientLevel level, BlockPos pos) {
		long cell = pos.asLong();
		boolean puddle = level.getBlockState(pos).getBlock() instanceof PuddleBlock;
		if (puddle && known(pos) && Puddles.flat(level, pos)) {
			shape(level, pos);
			return;
		}
		LongOpenHashSet rain = RAIN.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
		if (rain != null) {
			rain.remove(cell);
		}
		OTHER.remove(cell);
		TINTS.remove(cell);
		BloodPools.gone(pos);
		if (puddle) {
			set(level, pos, Blocks.AIR.defaultBlockState());
		}
		join(level, pos);
	}

	// ---- feet ----

	/** (Footfalls) {@code walker} put a foot down here: in a puddle it splashes. */
	public static void step(ClientLevel level, LivingEntity walker, double x, double y, double z, float quiet) {
		BlockState in = level.getBlockState(Puddles.feet(walker));
		if (!(in.getBlock() instanceof PuddleBlock)) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean running = walker.isSprinting();
		ImmersiveSounds.play(level, x, y, z, "step.puddle", walker.getSoundSource(), (running ? RUN_VOLUME : STEP_VOLUME) * quiet,
			0.9F + random.nextFloat() * 0.2F);
		if (in.is(Puddles.WATER) && quiet >= 1.0F) {
			for (int i = running ? 5 : 2; i > 0; i--) {
				level.addParticle(ParticleTypes.SPLASH, x + (random.nextDouble() - 0.5) * 0.5, y + 0.05, z + (random.nextDouble() - 0.5) * 0.5, 0.0, 0.0, 0.0);
			}
		}
	}

	/** How many lie here now: rain's, and the others (the F3 line). */
	public static String debugLine() {
		int rain = 0;
		for (Iterator<LongOpenHashSet> sets = RAIN.values().iterator(); sets.hasNext();) {
			rain += sets.next().size();
		}
		ClientLevel level = in;
		return "Puddles: water " + (level == null ? 0 : height(level)) + ", rain " + rain + ", others " + OTHER.size() + ", blood " + BloodPools.count();
	}
}
