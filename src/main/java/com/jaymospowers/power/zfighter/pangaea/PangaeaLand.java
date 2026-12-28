package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.incursion.FallingWorldFeature;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.jspecify.annotations.Nullable;

/**
 * Lays the joined land a chunk at a time. Each column belongs to one piece ({@link PangaeaPlan}); its ground is that world's
 * own ({@link PangaeaSource}), a whole column of it moved up or down so that every piece comes to the same height at a seam
 * ({@link PangaeaPlan#line}). So the worlds stand torn against each other, cracked open in places, but you can walk across.
 * <p>
 * The Nether's pieces lie open under the sky for the most part, with stretches where the roof held; its lava lies level with
 * the sea. The Aether came down: its ground is under your feet, and what of it stayed up hangs low over it. The world that fell
 * is broken ground. The Maw's ruins and Los Perrito stand as they do in the Maw, cut off along the seams ({@link PangaeaCut}).
 * Round it all is one sea.
 */
public final class PangaeaLand {
	/** How far from a seam, and from the shore, a piece's ground is drawn to the common line (blocks). */
	private static final double SEAM = 72.0, SHORE = 90.0;
	/** How far down the seams' cracks go, at worst. */
	private static final int CRACK = 26;
	/** The Nether's open ground: how high over its lava it may stand before it's cut away, and its roof where that held. */
	private static final int OPEN = 26, ROOF = 101;

	private final PangaeaPlan plan;
	private final Map<World, PangaeaSource> sources;
	/** The height of its sea; how much higher than its own the Overworld's land stands in this level; and the heights it fills ({min, max exclusive}). */
	private final int sea, up;
	private final int[] heights;
	private final @Nullable PangaeaKept kept;
	private final Holder<Biome> deep, fell;
	final int @Nullable [] city;
	private final BlockState holystone = block("jaymospowers:holystone", Blocks.STONE);
	private final BlockState aetherGrass = block("jaymospowers:aether_grass_block", Blocks.GRASS_BLOCK), aetherDirt = block("jaymospowers:aether_dirt", Blocks.DIRT);

	PangaeaLand(PangaeaPlan plan, Map<World, PangaeaSource> sources, @Nullable PangaeaKept kept, int sea, int up, int[] heights, Holder<Biome> deep, Holder<Biome> fell) {
		this.plan = plan;
		this.sources = sources;
		this.kept = kept;
		this.sea = sea + up;
		this.up = up;
		this.heights = heights;
		this.deep = deep;
		this.fell = fell;
		this.city = this.city();
	}

	/** Where the fallen world's city stands: the chunk in the thick of its piece (x, z), and the height of its streets; null if it has no piece. */
	private int @Nullable [] city() {
		int[] best = null;
		double most = 0.0;
		for (Map.Entry<Long, World> piece : this.plan.pieces().entrySet()) {
			if (piece.getValue() != World.FELL) {
				continue;
			}
			int cellX = (int) (piece.getKey() >> 32), cellZ = piece.getKey().intValue();
			double[] heart = this.plan.heart(cellX, cellZ);
			for (int x = (int) heart[0] - 640 >> 5; x <= (int) heart[0] + 640 >> 5; x++) {
				for (int z = (int) heart[1] - 640 >> 5; z <= (int) heart[1] + 640 >> 5; z++) {
					Spot spot = this.plan.at((x << 5) + 8, (z << 5) + 8);
					double room = Math.min(spot.seam(), spot.shore());
					if (spot.cellX() == cellX && spot.cellZ() == cellZ && room > most) {
						most = room;
						best = new int[] {x << 1, z << 1, this.sea + (int) this.plan.line((x << 5) + 8, (z << 5) + 8)};
					}
				}
			}
		}
		return best;
	}

	PangaeaPlan plan() {
		return this.plan;
	}

	/** The world whose ground lies at (x, z), as it could be made here: one that's missing gives way to the Overworld. */
	private World world(Spot spot) {
		return spot.world() == World.FELL || this.sources.containsKey(spot.world()) ? spot.world() : World.OVERWORLD;
	}

	/** What lies at each column of a chunk (z times 16, plus x): the plan's pieces, and round what was kept its own country. */
	Spot[] spots(ChunkPos pos) {
		Spot[] out = new Spot[256];
		long[] near = this.kept == null ? new long[0] : this.kept.near(pos);
		for (int i = 0; i < 256; i++) {
			int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
			Spot spot = this.plan.at(x, z);
			out[i] = near.length == 0 ? spot : PangaeaKept.at(near, spot, x, z);
		}
		return out;
	}

	/** What lies at one place: as {@link #spots}, for a single column. */
	Spot spot(int x, int z) {
		Spot spot = this.plan.at(x, z);
		long[] near = this.kept == null ? new long[0] : this.kept.near(new ChunkPos(x >> 4, z >> 4));
		return near.length == 0 ? spot : PangaeaKept.at(near, spot, x, z);
	}

	@Nullable PangaeaSource source(World world) {
		return this.sources.get(world);
	}

	/** The worlds with ground in this chunk (the sea counts as the Overworld's), for what grows and lies on it. */
	Set<World> worlds(ChunkPos pos) {
		Set<World> out = EnumSet.noneOf(World.class);
		Spot[] spots = this.spots(pos);
		for (int i = 0; i < 256; i += 5) {
			out.add(spots[i].land() ? this.world(spots[i]) : World.OVERWORLD);
		}
		return out;
	}

	int sea() {
		return this.sea;
	}

	int up() {
		return this.up;
	}

	/** About how high the ground is at (x, z), or the bed of the sea there, without making it: for looking at from far off. */
	int bed(int x, int z) {
		Spot spot = this.spot(x, z);
		if (spot.land() || PangaeaKept.own(spot)) {
			return this.about(x, z);
		}
		return (int) Math.max(this.sea - 34.0, this.sea + spot.shore() * 0.3);
	}

	/** The biome at (x, z), {@code qy} quarters up in the Overworld's own heights; {@code resolvers} reads a world's own biomes. */
	Holder<Biome> biome(int x, int z, int qy, java.util.function.Function<PangaeaSource, net.minecraft.world.level.biome.BiomeResolver> resolvers) {
		Spot spot = this.spot(x, z);
		if (!spot.land() && !PangaeaKept.own(spot)) {
			return this.deep;
		}
		World world = this.world(spot);
		PangaeaSource source = this.sources.get(world);
		if (source == null) {
			return this.fell;
		}
		if (source.air != null) {
			return source.air;
		}
		int[] from = source.from(this.plan, spot.cellX(), spot.cellZ());
		return resolvers.apply(source).getNoiseBiome((x >> 2) + from[0] * 4, world == World.AETHER ? 16 : qy - (source.rise - this.up >> 2), (z >> 2) + from[1] * 4);
	}

	/** Which worlds' ground could be read, so could go in. */
	Set<World> there() {
		return this.sources.keySet();
	}

	/** About how high the ground is at (x, z), without making it. */
	int about(int x, int z) {
		Spot spot = this.plan.at(x, z);
		return spot.land() ? this.sea + 1 + (int) ((this.plan.line(x, z) - 1.0) * ease(spot.shore() / SHORE)) : this.sea;
	}

	/** What grows and lies on this chunk: each world with ground here lays its own, where its own biomes are. */
	public void dress(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
		Set<World> worlds = this.worlds(chunk.getPos());
		for (World world : worlds) {
			PangaeaSource source = this.sources.get(world);
			if (world.maw()) {
				// (all there is on it is in the cut)
				continue;
			}
			if (source != null && source.ground.generator() instanceof NoiseBasedChunkGenerator) {
				PangaeaHeights.during(source.rise, () -> source.ground.generator().applyBiomeDecoration(level, chunk, structures));
			} else if (world == World.FELL && this.city != null) {
				FallingWorldFeature.city(level, this.city[0], this.city[1], this.plan.seed(), false, chunk.getPos().x(), chunk.getPos().z(), this.city[2]);
			}
		}
		if (worlds.size() > 1) {
			this.snows(level, chunk.getPos());
		}
	}

	/**
	 * Snow and ice where it's cold, column by column: the game lays a chunk's all at once or not at all, by what's at its corner, and
	 * along a seam that can be somebody else's.
	 */
	private void snows(WorldGenLevel level, ChunkPos pos) {
		for (int i = 0; i < 256; i++) {
			int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z), under = at.below();
			Biome biome = level.getBiome(at).value();
			if (biome.shouldFreeze(level, under, false)) {
				level.setBlock(under, Blocks.ICE.defaultBlockState(), 2);
			}
			if (biome.shouldSnow(level, at)) {
				level.setBlock(at, Blocks.SNOW.defaultBlockState(), 2);
				BlockState ground = level.getBlockState(under);
				if (ground.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY)) {
					level.setBlock(under, ground.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY, true), 2);
				}
			}
		}
	}

	/** Makes the whole of this chunk's ground and says what biomes it has. */
	public CompletableFuture<ChunkAccess> fill(ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		Spot[] spots = this.spots(pos);
		Map<Long, CompletableFuture<ChunkAccess>> making = new HashMap<>();
		for (int i = 0; i < 256; i++) {
			Spot spot = spots[i];
			World world = this.world(spot);
			if ((spot.shore() > -20.0 || PangaeaKept.own(spot)) && world != World.FELL) {
				PangaeaSource source = this.sources.get(world);
				making.computeIfAbsent(PangaeaPlan.key(spot.cellX(), spot.cellZ()), k -> {
					int[] from = source.from(this.plan, spot.cellX(), spot.cellZ());
					return source.make(new ChunkPos(pos.x() + from[0], pos.z() + from[1]));
				});
			}
		}
		List<CompletableFuture<ChunkAccess>> all = new ArrayList<>(making.values());
		return CompletableFuture.allOf(all.toArray(new CompletableFuture[0])).thenApply(done -> {
			this.lay(chunk, spots, making);
			return chunk;
		}).whenComplete((made, failed) -> {
			// (the game goes on without saying what went wrong with a chunk made off its own thread)
			if (failed != null) {
				JaymosPowers.LOGGER.error("The joined land's chunk {} couldn't be made", pos, failed);
			}
		});
	}

	private void lay(ChunkAccess chunk, Spot[] spots, Map<Long, CompletableFuture<ChunkAccess>> made) {
		Columns to = new Columns(chunk, this.heights);
		for (LevelChunkSection section : chunk.getSections()) {
			section.acquire();
		}
		try {
			for (int i = 0; i < 256; i++) {
				Spot spot = spots[i];
				CompletableFuture<ChunkAccess> from = made.get(PangaeaPlan.key(spot.cellX(), spot.cellZ()));
				this.column(to, i & 15, i >> 4, spot, from == null ? null : from.join());
			}
			this.under(chunk);
			this.biomes(chunk, spots, made);
		} finally {
			for (LevelChunkSection section : chunk.getSections()) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
	}

	/** In a stacked world, what's under this land's own bedrock is rock all through: nothing lies below it any more. */
	private void under(ChunkAccess chunk) {
		BlockState rock = Blocks.DEEPSLATE.defaultBlockState();
		LevelChunkSection[] sections = chunk.getSections();
		for (int s = 0; s < this.heights[0] - chunk.getMinY() >> 4; s++) {
			for (int i = 0; i < 4096; i++) {
				sections[s].setBlockState(i & 15, i >> 8, i >> 4 & 15, rock, false);
			}
		}
	}

	/** One column, from the bedrock to the top of whatever is there. */
	private void column(Columns to, int bx, int bz, Spot spot, ChunkAccess from) {
		int x = to.x0 + bx, z = to.z0 + bz;
		World world = this.world(spot);
		double shore = spot.shore();
		double inland = ease(shore / SHORE);
		double line = this.sea + 1.0 + (this.plan.line(x, z) - 1.0) * inland;
		if (shore <= 0.0) {
			// down the beach, and away into the deep
			line = this.sea + 1.0 + shore * 0.3;
			double floor = this.sea - 34.0 + (PangaeaPlan.broad(77L, x / 90.0, z / 90.0) - 0.5) * 22.0;
			line = Math.max(line, floor);
		}
		boolean own = PangaeaKept.own(spot);
		double pull = own ? 1.0 - ease(spot.seam() / SEAM) : Math.max(1.0 - ease(spot.seam() / SEAM), 1.0 - ease(shore / SHORE));
		if (shore <= -20.0 && !own || from == null) {
			this.bare(to, bx, bz, x, z, shore <= -20.0 ? World.OVERWORLD : world, line, pull, spot);
			return;
		}
		PangaeaSource source = this.sources.get(world);
		Columns of = new Columns(from, new int[] {from.getMinY(), from.getMaxY() + 1});
		if (world == World.AETHER) {
			this.fallen(to, of, bx, bz, x, z, line, pull, spot);
			return;
		}
		if (source.land != null) {
			this.shore(to, of, source, bx, bz, x, z, line, pull, spot);
			return;
		}
		if (world.maw()) {
			this.streets(to, of, source, bx, bz, x, z, line, pull, spot);
			return;
		}
		int ceiling = of.top;
		if (source.roofed()) {
			// (its own bottom is at 0, its lava at its sea level) open to the sky but where the roof held, well in from the seams
			double held = ease((this.plan.patch(x, z) - 0.55) * 9.0) * ease((spot.seam() - 90.0) / 50.0) * ease((shore - 90.0) / 50.0);
			int lava = source.ground.generator().getSeaLevel();
			double rough = PangaeaPlan.broad(79L, x / 21.0, z / 21.0);
			ceiling = (int) Math.round(lava + OPEN * (0.35 + rough) + held * (ROOF - OPEN - lava + 10.0 + (rough - 0.5) * 16.0 + lava));
			ceiling = Math.min(ceiling, 122);
		}
		int ground = of.ground(bx, bz, ceiling);
		int top = (int) Math.round(ground + source.rise + (line - ground - source.rise) * pull);
		int move = top - ground;
		int crack = this.crack(x, z, spot, shore);
		int bottom = to.bottom;
		for (int y = top; y >= bottom; y--) {
			BlockState state = y - move >= of.bottom ? of.get(bx, y - move, bz) : null;
			if (state == null || state.is(Blocks.BEDROCK)) {
				state = y < this.up && source.rock.is(Blocks.STONE) ? Blocks.DEEPSLATE.defaultBlockState() : source.rock;
			}
			to.set(bx, y, bz, state);
		}
		BlockState above = of.get(bx, ground + 1, bz);
		int full = source.ground.generator().getSeaLevel() + source.rise;
		if (source.wet() && above != null && !above.getFluidState().isEmpty() || shore <= 6.0 && (!own || pull > 0.0)) {
			BlockState fluid = shore <= 6.0 ? Blocks.WATER.defaultBlockState() : source.fluid;
			for (int y = top + 1; y < full; y++) {
				to.set(bx, y, bz, fluid);
			}
		}
		if (shore <= 14.0 && !source.roofed() && pull > 0.5) {
			this.beach(to, bx, bz, x, z, top, shore);
		}
		this.tear(to, bx, bz, x, z, top, crack, spot);
		this.bedrock(to, bx, bz, x, z);
	}

	/**
	 * One of the Far Shore's worlds: its ground as everyone else's, and with it whatever stands on that (ribs, halls, spires, trees), but for
	 * a strip along the seams, where it came off. Fathom's is a piece of its sea, weed and all.
	 */
	private void shore(Columns to, Columns of, PangaeaSource source, int bx, int bz, int x, int z, double line, double pull, Spot spot) {
		int ground = Math.clamp(source.land.ground(of.x0 + bx, of.z0 + bz), of.bottom + 4, of.top - 1);
		int top = Math.max(to.bottom + 8, (int) Math.round(ground + source.rise + (line - ground - source.rise) * pull)), move = top - ground;
		for (int y = top; y >= to.bottom; y--) {
			BlockState state = y - move >= of.bottom ? of.get(bx, y - move, bz) : null;
			to.set(bx, y, bz, state == null || state.is(Blocks.BEDROCK) ? source.rock : state);
		}
		// (Fathom's sea keeps its own level, whatever its bed has done)
		boolean sea = source.world == World.FATHOM;
		int up = sea ? source.rise : move, most = source.land.over(ground);
		for (int y = top + 1; y - up <= most && y <= to.top; y++) {
			BlockState state = of.get(bx, y - up, bz);
			if (state == null) {
				break;
			}
			boolean water = sea && !state.getFluidState().isEmpty();
			if (!state.isAir() && (water || pull <= (y < top + 3 ? 0.4 : 0.04))) {
				to.set(bx, y, bz, water && y >= this.sea ? Blocks.AIR.defaultBlockState() : state);
			} else if (sea && y < this.sea) {
				to.set(bx, y, bz, Blocks.WATER.defaultBlockState());
			}
		}
		if (spot.shore() <= 6.0) {
			for (int y = top + 1; y < this.sea; y++) {
				to.set(bx, y, bz, Blocks.WATER.defaultBlockState());
			}
		}
		if (spot.shore() <= 14.0 && pull > 0.5) {
			this.beach(to, bx, bz, x, z, top, spot.shore());
		}
		this.tear(to, bx, bz, x, z, top, this.crack(x, z, spot, spot.shore()), spot);
		this.bedrock(to, bx, bz, x, z);
	}

	/**
	 * The Maw's ruins and its city: all of a cut moved up or down as one, so no street or wall is sheared, but for a strip along the
	 * seams and the shore, where nothing stands and the ground runs down or up to the common line.
	 */
	private void streets(Columns to, Columns of, PangaeaSource source, int bx, int bz, int x, int z, double line, double pull, Spot spot) {
		boolean cut = source.cut != null && source.cut.has(of.x0 >> 4, of.z0 >> 4), stands = pull <= 0.04;
		int ground;
		if (cut) {
			// the street's height, or whatever of it is left there: a hole in it, or the foot of a wall
			int street = (int) Math.round(source.cut.street(of.x0 + bx, of.z0 + bz));
			ground = Math.clamp(of.ground(bx, bz, street + 2), street - 8, street + 2);
		} else {
			ground = of.ground(bx, bz, of.top);
		}
		int top = stands ? ground + source.rise : (int) Math.round(ground + source.rise + (line - ground - source.rise) * pull), move = top - ground;
		for (int y = top; y >= to.bottom; y--) {
			BlockState state = y - move >= (cut ? PangaeaCut.FLOOR : of.bottom) ? of.get(bx, y - move, bz) : null;
			// (cellars and holes stay as they are where the city stands, and are filled where it doesn't)
			if (state == null || state.is(Blocks.BEDROCK) || !stands && air(state)) {
				state = y == top ? Blocks.GRAVEL.defaultBlockState() : y < this.up ? Blocks.DEEPSLATE.defaultBlockState() : source.rock;
			}
			to.set(bx, y, bz, state);
		}
		if (stands) {
			for (int y = top + 1; y - move <= of.top && y <= to.top; y++) {
				BlockState state = of.get(bx, y - move, bz);
				if (!air(state)) {
					to.set(bx, y, bz, state);
				}
			}
		}
		if (spot.shore() <= 6.0) {
			for (int y = top + 1; y < this.sea; y++) {
				to.set(bx, y, bz, Blocks.WATER.defaultBlockState());
			}
		}
		if (spot.shore() <= 14.0 && pull > 0.5) {
			this.beach(to, bx, bz, x, z, top, spot.shore());
		}
		this.tear(to, bx, bz, x, z, top, this.crack(x, z, spot, spot.shore()), spot);
		this.bedrock(to, bx, bz, x, z);
	}

	/** Ground no generator makes: the sea's bed, and the world that fell. */
	private void bare(Columns to, int bx, int bz, int x, int z, World world, double line, double pull, Spot spot) {
		boolean sunk = spot.shore() <= 0.0;
		double top = line, pitted = 0.0;
		if (world == World.FELL && !sunk) {
			pitted = pit(x, z);
			double wide = PangaeaPlan.broad(81L, x / 70.0, z / 70.0), fine = PangaeaPlan.broad(82L, x / 9.0, z / 9.0);
			double rough = (wide - 0.5) * 26.0 + Math.max(0.0, fine - 0.55) * 14.0 - pitted, level = line;
			if (this.city != null) {
				// level under its city, and a little way out
				double off = Math.hypot(x - (this.city[0] * 16 + 8), z - (this.city[1] * 16 + 8)), flat = 1.0 - ease((off - FallingWorldFeature.REACH * 16.0 - 12.0) / 60.0);
				rough *= 1.0 - flat;
				pitted *= 1.0 - flat;
				level += (this.city[2] - line) * flat;
			}
			top = level + (1.0 - pull) * rough;
		}
		int at = (int) Math.round(top);
		for (int y = at; y >= to.bottom; y--) {
			int deep = at - y;
			BlockState state;
			if (world == World.FELL && !sunk && deep < 5) {
				// turned earth in great patches, rubble where they meet, and it's still hot down in the deepest craters
				double roll = PangaeaPlan.hash(83L + y, x, z), patch = PangaeaPlan.broad(83L, x / 19.0, z / 19.0) + (roll - 0.5) * 0.1;
				state = (pitted > 6.0 && roll < 0.14 ? Blocks.MAGMA_BLOCK : patch < 0.44 ? Blocks.COARSE_DIRT : patch < 0.52 ? Blocks.GRAVEL
					: patch < 0.6 ? roll < 0.55 ? Blocks.COBBLESTONE : Blocks.CRACKED_STONE_BRICKS : Blocks.TUFF).defaultBlockState();
			} else if (deep < 4 && sunk) {
				state = (PangaeaPlan.broad(84L, x / 24.0, z / 24.0) < 0.5 ? Blocks.SAND : Blocks.GRAVEL).defaultBlockState();
				if (deep == 3) {
					state = Blocks.STONE.defaultBlockState();
				}
			} else {
				state = (y < this.up ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
			}
			to.set(bx, y, bz, state);
		}
		if (sunk) {
			for (int y = at + 1; y < this.sea; y++) {
				to.set(bx, y, bz, Blocks.WATER.defaultBlockState());
			}
		} else {
			this.tear(to, bx, bz, x, z, at, this.crack(x, z, spot, spot.shore()), spot);
		}
		this.bedrock(to, bx, bz, x, z);
	}

	/** The Aether, come down: its turf over holystone, risen where its islands were thick, and what stayed up hanging low over it. */
	private void fallen(Columns to, Columns of, int bx, int bz, int x, int z, double line, double pull, Spot spot) {
		int isle = of.ground(bx, bz, of.top);
		boolean any = isle > of.bottom;
		int thick = 0;
		if (any) {
			while (isle - thick > of.bottom && thick < 90 && !air(of.get(bx, isle - thick, bz))) {
				thick++;
			}
		}
		double relief = (PangaeaPlan.broad(85L, x / 60.0, z / 60.0) - 0.5) * 20.0 + Math.sqrt(thick) * 1.4;
		int top = (int) Math.round(line + (1.0 - pull) * relief);
		for (int y = top; y >= to.bottom; y--) {
			int deep = top - y;
			to.set(bx, y, bz, deep == 0 && top >= this.sea ? this.aetherGrass : deep < 4 ? this.aetherDirt : y < this.up - 8 ? Blocks.DEEPSLATE.defaultBlockState() : this.holystone);
		}
		if (spot.shore() <= 6.0) {
			for (int y = top + 1; y < this.sea; y++) {
				to.set(bx, y, bz, Blocks.WATER.defaultBlockState());
			}
		}
		double hung = ease((this.plan.patch(x, z) - 0.42) * 7.0) * ease((spot.seam() - 24.0) / 40.0) * ease((spot.shore() - 40.0) / 40.0);
		if (any && hung > 0.0) {
			// the islands keep their shapes: only thinned away from below, and gone, towards the edges of where they hang
			int rise = this.sources.get(World.AETHER).rise;
			int low = ISLE_BOTTOM + (int) Math.round((1.0 - hung) * ISLES);
			for (int y = low; y < ISLE_BOTTOM + ISLES + 20; y++) {
				BlockState state = y < of.bottom ? null : of.get(bx, y, bz);
				int up = y + rise;
				if (state != null && !air(state) && up > top + 12) {
					to.set(bx, up, bz, state);
				}
			}
		}
		this.tear(to, bx, bz, x, z, top, this.crack(x, z, spot, spot.shore()), spot);
		this.bedrock(to, bx, bz, x, z);
	}

	/** Where in its own world the Aether's islands start to be taken from, and how tall a slice of them hangs here (blocks). */
	private static final int ISLE_BOTTOM = 40, ISLES = 74;

	/** How far the seam has cracked open here (blocks down), 0 where it holds. */
	private int crack(int x, int z, Spot spot, double shore) {
		double gape = this.plan.gape(x, z);
		if (gape <= 0.0 || shore < 30.0) {
			return 0;
		}
		double wide = 1.0 + 4.0 * gape, in = 1.0 - spot.seam() / wide;
		return in <= 0.0 ? 0 : (int) (CRACK * gape * Math.sqrt(in) * (0.7 + 0.6 * PangaeaPlan.hash(86L, x, z)));
	}

	/** The seam itself: scorched and broken along the line, and split where it gapes, with fire at the bottom. */
	private void tear(Columns to, int bx, int bz, int x, int z, int top, int crack, Spot spot) {
		if (spot.shore() < 8.0) {
			return;
		}
		double worn = spot.seam() / 5.0 + PangaeaPlan.hash(87L, x, z) * 0.7;
		if (crack > 1) {
			for (int y = top; y > top - crack && y > to.bottom + 6; y--) {
				to.set(bx, y, bz, Blocks.AIR.defaultBlockState());
			}
			int floor = Math.max(top - crack, to.bottom + 6);
			double roll = PangaeaPlan.hash(88L, x, z);
			to.set(bx, floor, bz, (crack > 9 && roll < 0.6 ? Blocks.MAGMA_BLOCK : roll < 0.5 ? Blocks.BLACKSTONE : Blocks.BASALT).defaultBlockState());
		} else if (worn < 1.0) {
			for (int y = top; y > top - 3; y--) {
				double roll = PangaeaPlan.hash(89L + y, x, z);
				to.set(bx, y, bz, (roll < 0.35 ? Blocks.BLACKSTONE : roll < 0.6 ? Blocks.COBBLESTONE : roll < 0.8 ? Blocks.TUFF : roll < 0.96 ? Blocks.BASALT
					: Blocks.MAGMA_BLOCK).defaultBlockState());
			}
		}
	}

	private void beach(Columns to, int bx, int bz, int x, int z, int top, double shore) {
		if (shore > 4.0 + 10.0 * PangaeaPlan.broad(90L, x / 13.0, z / 13.0)) {
			return;
		}
		Block with = PangaeaPlan.broad(91L, x / 40.0, z / 40.0) < 0.6 ? Blocks.SAND : Blocks.GRAVEL;
		for (int y = top; y > top - 3; y--) {
			to.set(bx, y, bz, with.defaultBlockState());
		}
		to.set(bx, top - 3, bz, (with == Blocks.SAND ? Blocks.SANDSTONE : Blocks.STONE).defaultBlockState());
	}

	private void bedrock(Columns to, int bx, int bz, int x, int z) {
		for (int y = to.bottom; y < to.bottom + 5; y++) {
			if (PangaeaPlan.hash(92L + y, x, z) * 5.0 >= y - to.bottom) {
				to.set(bx, y, bz, Blocks.BEDROCK.defaultBlockState());
			}
		}
	}

	/** Craters in the fallen world's ground: how deep at (x, z). */
	private static double pit(int x, int z) {
		double most = 0.0;
		int cx = Math.floorDiv(x, 88), cz = Math.floorDiv(z, 88);
		for (int i = cx - 1; i <= cx + 1; i++) {
			for (int j = cz - 1; j <= cz + 1; j++) {
				double r = 6.0 + 18.0 * PangaeaPlan.hash(93L, i, j);
				double d = Math.hypot(x - (i + PangaeaPlan.hash(94L, i, j)) * 88.0, z - (j + PangaeaPlan.hash(95L, i, j)) * 88.0) / r;
				if (d < 1.0) {
					most = Math.max(most, r * 0.5 * (1.0 - d * d));
				}
			}
		}
		return most;
	}

	/** Each column's biomes, by quarters, moved as its ground was; the sea's own out at sea. */
	private void biomes(ChunkAccess chunk, Spot[] spots, Map<Long, CompletableFuture<ChunkAccess>> made) {
		int first = chunk.getMinSectionY();
		LevelChunkSection[] sections = chunk.getSections();
		for (int s = 0; s < sections.length; s++) {
			int up = (first + s) << 2;
			sections[s].fillBiomesFromNoise((qx, qy, qz) -> {
				Spot spot = spots[((qz & 3) * 4 + 2) * 16 + (qx & 3) * 4 + 2];
				if (spot.shore() <= -8.0 && !PangaeaKept.own(spot)) {
					return this.deep;
				}
				World world = this.world(spot);
				CompletableFuture<ChunkAccess> from = made.get(PangaeaPlan.key(spot.cellX(), spot.cellZ()));
				if (world == World.FELL || from == null) {
					return this.fell;
				}
				ChunkAccess of = from.join();
				int y = world == World.AETHER ? of.getMinY() + 64 >> 2 : Math.clamp(qy - (this.sources.get(world).rise >> 2), of.getMinY() >> 2, of.getMaxY() >> 2);
				return of.getNoiseBiome(qx, y, qz);
			}, chunk.getPos().getMinBlockX() >> 2, up, chunk.getPos().getMinBlockZ() >> 2);
		}
	}

	private static boolean air(BlockState state) {
		return state == null || state.isAir() || !state.getFluidState().isEmpty();
	}

	private static double ease(double t) {
		double c = Math.clamp(t, 0.0, 1.0);
		return c * c * (3.0 - 2.0 * c);
	}

	private static BlockState block(String id, Block otherwise) {
		return BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.Identifier.parse(id)).orElse(otherwise).defaultBlockState();
	}

	/** A chunk's blocks by column, straight from its sections. */
	private static final class Columns {
		final int x0, z0, bottom, top;
		private final int first;
		private final LevelChunkSection[] sections;

		/** {@code heights}: how much of the chunk to work in, {min, max exclusive}. */
		Columns(ChunkAccess chunk, int[] heights) {
			this.x0 = chunk.getPos().getMinBlockX();
			this.z0 = chunk.getPos().getMinBlockZ();
			this.bottom = heights[0];
			this.top = heights[1] - 1;
			this.first = chunk.getMinY();
			this.sections = chunk.getSections();
		}

		/** The block there, or null outside the world. */
		BlockState get(int bx, int y, int bz) {
			if (y < this.bottom || y > this.top) {
				return null;
			}
			return this.sections[y - this.first >> 4].getBlockState(bx, y & 15, bz);
		}

		void set(int bx, int y, int bz, BlockState state) {
			if (y >= this.bottom && y <= this.top) {
				this.sections[y - this.first >> 4].setBlockState(bx, y & 15, bz, state, false);
			}
		}

		/** The highest ground at or under {@code from}; the world's bottom if there's none. */
		int ground(int bx, int bz, int from) {
			for (int y = Math.min(from, this.top); y > this.bottom; y--) {
				LevelChunkSection section = this.sections[y - this.first >> 4];
				if (section.hasOnlyAir()) {
					y = (y - this.first >> 4 << 4) + this.first;
					continue;
				}
				if (!air(section.getBlockState(bx, y & 15, bz))) {
					return y;
				}
			}
			return this.bottom;
		}
	}
}
