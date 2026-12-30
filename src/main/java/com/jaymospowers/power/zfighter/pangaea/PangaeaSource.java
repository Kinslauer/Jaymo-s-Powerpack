package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.wind.aether.WindAether;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.ShoreGenerator;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * One world that goes into the joined land, and how its ground is made: by that world's own generator, into a chunk nobody
 * sees, which {@link PangaeaLand} then lays where the piece is. Every piece takes its ground from somewhere far off in its own
 * world ({@link #from}), so no two are the same, and none is a copy of land anyone has stood on.
 */
public final class PangaeaSource {
	/** How far off a piece's ground is taken from (chunks), and how many places are looked at for one with land. */
	private static final int FAR = 6000, NEAR = 1500, LOOKS = 14;

	/** The worlds that go in only once they're lost, by their pod destinations. */
	static final Map<World, Integer> LOSABLE = losable();

	private static Map<World, Integer> losable() {
		Map<World, Integer> out = new EnumMap<>(Map.of(World.MOON, ZFighterSpace.MOON, World.RUSTFALL, ZFighterSpace.RUSTFALL, World.GLACIA, ZFighterSpace.GLACIA, World.CINDER,
			ZFighterSpace.CINDER, World.VERDANT, ZFighterSpace.VERDANT, World.SOLMERE, ZFighterSpace.SOLMERE, World.SPARED_EAST, ZFighterSpace.SPARED, World.SPARED_WEST, ZFighterSpace.SPARED));
		for (World world : World.values()) {
			if (world.shore() != null) {
				out.put(world, world.shore().dest());
			}
		}
		return out;
	}


	/** How high over the sea Los Perrito's streets lie (blocks). */
	private static final int STREETS = 11;
	/** What's kept has its own country round it, as it always was. */
	private static final int[] HERE = {0, 0};
	/** Where the Maw's bare ground is taken from while there's no cut (chunks). */
	private static final int[] BARE = {-230, -PangaeaCut.WIDE / 2};

	final World world;
	/** That world, as the game knows it. */
	final ResourceKey<Level> realm;
	final Stacked.Ground ground;
	private final ServerLevel level;
	private final StructureManager noStructures;
	private final PalettedContainerFactory containers;
	/** What its rock is, and what lies in its hollows up to its sea level (air: a dry world). */
	final BlockState rock, fluid;
	/** Added to one of its heights to bring its sea to the joined land's. */
	final int rise;
	/** One of the Far Shore's: its own land, which can say how high it is anywhere. */
	final @Nullable ShoreLand land;
	/** One of the Maw's two: the square of it that a piece is laid from, or null while it isn't cut (its bare ground, then); and its air. */
	final @Nullable PangaeaCut cut;
	final @Nullable Holder<Biome> air;
	private final long seed;
	private final Map<Long, int[]> chosen = new ConcurrentHashMap<>();

	private PangaeaSource(World world, ResourceKey<Level> realm, ServerLevel level, Stacked.Ground ground, int sea, int up) {
		this.world = world;
		this.realm = realm;
		this.level = level;
		this.ground = ground;
		// (both halves of the Spared from the one place)
		this.seed = level.getSeed() * 13L + (world.half() ? World.SPARED_EAST : world).ordinal();
		this.noStructures = new NoStructures(level);
		this.containers = PalettedContainerFactory.create(level.registryAccess());
		if (ground.generator() instanceof NoiseBasedChunkGenerator noise) {
			this.rock = noise.generatorSettings().value().defaultBlock();
			this.fluid = world == World.WROTH ? Blocks.AIR.defaultBlockState() : noise.generatorSettings().value().defaultFluid();
		} else {
			this.rock = (world == World.LONGBONE ? Blocks.NETHERRACK : world == World.WORKS ? Blocks.BLACKSTONE : world.shore() != null ? Blocks.STONE : Blocks.DEEPSLATE).defaultBlockState();
			this.fluid = Blocks.AIR.defaultBlockState();
		}
		// (the Aether has no sea to go by: its islands come down to hang low over the ground)
		if (world.shore() != null) {
			this.land = ShoreLand.of(world.shore(), level.getSeed());
			if (ground.generator() instanceof ShoreGenerator shore) {
				shore.knows(this.land);
			}
		} else {
			this.land = null;
		}
		this.cut = world.maw() ? PangaeaCuts.of(world) : null;
		this.air = world.maw() ? level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME,
			JaymosPowers.id(world == World.PERRITO ? "los_perrito" : "maw_void"))) : null;
		// (the Maw has no sea: its ruins stand as high as they do there, over home's, and the city's streets a little way up from the shore)
		this.rise = world.maw() ? up + sea + (this.cut != null && world == World.PERRITO ? STREETS - this.cut.street() : -63) : up + (world == World.AETHER ? sea - 26 : world.shore() != null ? sea - ShoreLand.seaOf(world.shore()) : this.wet() ? sea - ground.generator().getSeaLevel() : 0);
	}

	/** Whether its hollows have water or lava in them. */
	boolean wet() {
		return !this.fluid.isAir();
	}

	/** Whether it's all under a roof of rock: the Nether, and Cinder, which is made as the Nether is. */
	boolean roofed() {
		return this.world == World.NETHER || this.world == World.CINDER;
	}

	/**
	 * The worlds of this server that can go in; one that isn't there (a mod left out) is passed over. {@code up}: added to every
	 * height, where the land they're laid in stands higher than its own ({@link Stacked.Ground#shift}).
	 */
	static Map<World, PangaeaSource> of(MinecraftServer server, int up) {
		ServerLevel home = server.overworld();
		Stacked.Ground own = Stacked.overworldGround(home);
		int sea = sea(own);
		Map<World, PangaeaSource> out = new EnumMap<>(World.class);
		out.put(World.OVERWORLD, new PangaeaSource(World.OVERWORLD, Level.OVERWORLD, home, own, sea, up));
		add(out, server, World.NETHER, Level.NETHER, sea, up);
		add(out, server, World.AETHER, WindAether.AETHER, sea, up);
		add(out, server, World.MOON, ZFighterSpace.DESTS[ZFighterSpace.MOON].level(), sea, up);
		add(out, server, World.RUSTFALL, ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL].level(), sea, up);
		add(out, server, World.GLACIA, ZFighterSpace.DESTS[ZFighterSpace.GLACIA].level(), sea, up);
		add(out, server, World.CINDER, ZFighterSpace.DESTS[ZFighterSpace.CINDER].level(), sea, up);
		add(out, server, World.VERDANT, ZFighterSpace.DESTS[ZFighterSpace.VERDANT].level(), sea, up);
		add(out, server, World.SOLMERE, ZFighterSpace.DESTS[ZFighterSpace.SOLMERE].level(), sea, up);
		add(out, server, World.WROTH, Wroth.LEVEL, sea, up);
		add(out, server, World.SPARED_EAST, com.jaymospowers.power.zfighter.others.Others.SPARED, sea, up);
		add(out, server, World.SPARED_WEST, com.jaymospowers.power.zfighter.others.Others.SPARED, sea, up);
		add(out, server, World.MAW, ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), sea, up);
		add(out, server, World.PERRITO, ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), sea, up);
		for (World world : World.values()) {
			if (world.shore() != null) {
				add(out, server, world, world.shore().level(), sea, up);
			}
		}
		return out;
	}

	/** Where the joined land's one sea lies: as high as the Overworld's (63 where that has no ground of its own, a flat world). */
	static int sea(Stacked.Ground own) {
		return own.generator() instanceof NoiseBasedChunkGenerator ? own.generator().getSeaLevel() : 63;
	}

	private static void add(Map<World, PangaeaSource> out, MinecraftServer server, World world, ResourceKey<Level> realm, int sea, int up) {
		ServerLevel level = Stacked.level(server, realm);
		if (level == null) {
			return;
		}
		try {
			out.put(world, new PangaeaSource(world, realm, level, Stacked.ground(level, realm), sea, up));
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("The joined land goes without {}: its ground couldn't be read", realm.identifier(), e);
		}
	}

	/**
	 * How far off in its own world the ground of a piece is taken from ({x, z} in chunks): the best of a few places with dry land
	 * for the most part. Pieces side by side are pulled towards hot and cold by turns, so a desert can lie against a tundra.
	 */
	int[] from(PangaeaPlan plan, int cellX, int cellZ) {
		if (cellX == PangaeaKept.CELL) {
			return HERE;
		}
		return this.chosen.computeIfAbsent(PangaeaPlan.key(cellX, cellZ), k -> this.choose(plan, cellX, cellZ));
	}

	private int[] choose(PangaeaPlan plan, int cellX, int cellZ) {
		if (this.world == World.SPARED_WEST) {
			// (the same country as goes on over the line, not some other part of it)
			int[] east = plan.of(World.SPARED_EAST);
			if (east != null) {
				cellX = east[0];
				cellZ = east[1];
			}
		}
		double[] heart = plan.heart(cellX, cellZ);
		int hx = (int) heart[0], hz = (int) heart[1];
		if (this.world.maw()) {
			// (the middle of the cut under the middle of the piece: there's only ever one)
			int[] corner = this.cut == null ? BARE : new int[] {this.cut.x(), this.cut.z()};
			return new int[] {corner[0] + PangaeaCut.WIDE / 2 - (hx >> 4), corner[1] + PangaeaCut.WIDE / 2 - (hz >> 4)};
		}
		if (this.land != null) {
			// (out where nothing's built, and whichever part of that world is most itself)
			int[] at = ShoreLand.part(this.world.shore(), PangaeaPlan.hash(this.seed, cellX, cellZ), PangaeaPlan.hash(this.seed + 31L, cellX, cellZ));
			return new int[] {at[0] - hx >> 4, at[1] - hz >> 4};
		}
		int[] best = null;
		double most = -Double.MAX_VALUE;
		ChunkGenerator generator = this.ground.generator();
		boolean measured = generator instanceof NoiseBasedChunkGenerator && !this.roofed() && this.world != World.AETHER;
		float wanted = Math.floorMod(cellX + cellZ, 2) == 0 ? 1.6F : -0.2F;
		for (int look = 0; look < (measured ? LOOKS : 1); look++) {
			long roll = this.seed + 977L * look;
			int[] at = {away(roll, cellX, cellZ), away(roll + 31L, cellX, cellZ)};
			if (best == null) {
				best = at;
			}
			if (!measured) {
				break;
			}
			int land = 0, sea = generator.getSeaLevel();
			for (int i = -1; i <= 1; i++) {
				for (int j = -1; j <= 1; j++) {
					int y = generator.getBaseHeight(hx + at[0] * 16 + i * 280, hz + at[1] * 16 + j * 280, Heightmap.Types.OCEAN_FLOOR_WG,
						this.ground.heights(), this.ground.randomState());
					// (the Wroth's seas have gone, and left their beds: it's no better to be standing on one)
					land += !this.wet() && this.world != World.WROTH || y > sea ? 1 : 0;
				}
			}
			double worth = Math.min(land, 8);
			if (this.world == World.OVERWORLD || this.world == World.WROTH || this.world.half()) {
				float warm = generator.getBiomeSource().createUncachedResolver(this.ground.randomState()).getNoiseBiome(
					QuartPos.fromBlock(hx) + at[0] * 4, QuartPos.fromBlock(sea + 8), QuartPos.fromBlock(hz) + at[1] * 4).value().getBaseTemperature();
				worth -= Math.abs(warm - wanted) * 1.5;
			}
			if (worth > most) {
				most = worth;
				best = at;
			}
		}
		return best;
	}

	private static int away(long seed, int cellX, int cellZ) {
		double roll = PangaeaPlan.hash(seed, cellX, cellZ) * 2.0 - 1.0;
		return (int) (Math.signum(roll) * NEAR + roll * FAR);
	}

	/** A chunk of this world as its own generator makes it: ground, its dressing and its caves, and nothing standing on it. */
	CompletableFuture<ChunkAccess> make(ChunkPos pos) {
		ProtoChunk kept = this.cut == null ? null : this.cut.chunk(pos, this.ground.heights(), this.containers, this.air);
		if (kept != null) {
			return CompletableFuture.completedFuture(kept);
		}
		ChunkGenerator generator = this.ground.generator();
		ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, this.ground.heights(), this.containers, null);
		return generator.createBiomes(this.ground.randomState(), Blender.empty(), this.noStructures, chunk)
			.thenCompose(made -> {
				// (it won't say what its biomes are until it's been told it has them)
				chunk.setPersistedStatus(ChunkStatus.BIOMES);
				return generator.buildTerrain(made, Blender.empty(), this.ground.randomState(), this.noStructures,
					new BiomeManager(made, BiomeManager.obfuscateSeed(this.level.getSeed())), null, generator.getBiomeSource().possibleBiomes());
			});
	}

	/** Says there's nothing built anywhere: a piece's ground is made without the buildings of the place it's taken from. */
	private static final class NoStructures extends StructureManager {
		NoStructures(ServerLevel level) {
			super(level, level.getServer().getWorldGenSettings().options(), null);
		}

		@Override
		public List<StructureStart> startsForStructure(int chunkX, int chunkZ, Predicate<Structure> wanted) {
			return List.of();
		}

		@Override
		public List<StructureStart> startsForStructure(int chunkX, int chunkZ, Structure wanted) {
			return List.of();
		}
	}
}
