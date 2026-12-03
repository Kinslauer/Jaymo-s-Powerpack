package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;

/**
 * A trade city ({@link TradeCities}), ported from Celestial Ascent's {@code CityStructure} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): a square, rigid walled core with jigsaw roads and outskirts. Unlike a plain
 * jigsaw structure it starts only where the ground under the whole core is flat and dry (a city is raised where the
 * caravans can camp, on open level land), and it centres the core on the chunk whatever rotation the jigsaw picks.
 */
public final class TradeCityStructure extends Structure {
	public static final MapCodec<TradeCityStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			settingsCodec(i),
			StructureTemplatePool.CODEC.fieldOf("start_pool").forGetter(s -> s.startPool),
			Codec.intRange(0, 20).fieldOf("size").forGetter(s -> s.size),
			Codec.intRange(1, 128).fieldOf("max_distance_from_center").forGetter(s -> s.maxDistance),
			Codec.intRange(4, 64).fieldOf("core_radius").forGetter(s -> s.coreRadius),
			Codec.intRange(0, 16).fieldOf("ground_level").forGetter(s -> s.groundLevel),
			Codec.intRange(1, 32).fieldOf("max_spread").forGetter(s -> s.maxSpread))
		.apply(i, TradeCityStructure::new));

	public static StructureType<TradeCityStructure> TYPE;

	/** Share of the sampled points that may be water before a site is refused. */
	static final float MAX_WATER = 0.2F;

	private final Holder<StructureTemplatePool> startPool;
	private final int size, maxDistance, coreRadius, groundLevel, maxSpread;

	public TradeCityStructure(StructureSettings settings, Holder<StructureTemplatePool> startPool, int size, int maxDistance, int coreRadius,
		int groundLevel, int maxSpread) {
		super(settings);
		this.startPool = startPool;
		this.size = size;
		this.maxDistance = maxDistance;
		this.coreRadius = coreRadius;
		this.groundLevel = groundLevel;
		this.maxSpread = maxSpread;
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("trade_city"), () -> CODEC);
	}

	/**
	 * The median ground height of a sampled site, or empty when it is too steep (the spread between the 10th and 90th
	 * percentile is over {@code maxSpread}) or too wet (more than {@code maxWater} of the samples are water).
	 */
	static OptionalInt siteHeight(int[] heights, boolean[] water, int maxSpread, float maxWater) {
		int wet = 0;
		for (boolean w : water) {
			if (w) {
				wet++;
			}
		}
		if (wet > water.length * maxWater) {
			return OptionalInt.empty();
		}
		int[] s = heights.clone();
		Arrays.sort(s);
		int spread = s[(int)(s.length * 0.9)] - s[(int)(s.length * 0.1)];
		return spread > maxSpread ? OptionalInt.empty() : OptionalInt.of(s[s.length / 2]);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		ChunkPos c = ctx.chunkPos();
		int cx = c.getMiddleBlockX(), cz = c.getMiddleBlockZ();
		int[] h = new int[81];
		boolean[] w = new boolean[81];
		for (int i = 0; i < 9; i++) {
			for (int j = 0; j < 9; j++) {
				int x = cx + (i - 4) * this.coreRadius / 4, z = cz + (j - 4) * this.coreRadius / 4;
				int surface = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
				int floor = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
				h[i * 9 + j] = floor;
				w[i * 9 + j] = surface > floor;
			}
		}
		OptionalInt ground = siteHeight(h, w, this.maxSpread, MAX_WATER);
		if (ground.isEmpty()) {
			return Optional.empty();
		}
		// JigsawPlacement turns the start piece round its origin corner with the first draw of the context's random. That
		// draw is foretold here (seeded as the context seeds it) so the core lands centred on this chunk.
		WorldgenRandom foretell = new WorldgenRandom(new LegacyRandomSource(0L));
		foretell.setLargeFeatureSeed(ctx.seed(), c.x(), c.z());
		Rotation rot = Rotation.getRandom(foretell);
		int r = this.coreRadius;
		int ox = switch (rot) {
			case NONE, COUNTERCLOCKWISE_90 -> cx - r;
			default -> cx + r;
		};
		int oz = switch (rot) {
			case NONE, CLOCKWISE_90 -> cz - r;
			default -> cz + r;
		};
		// with no heightmap projection the piece's lowest layer ends up one below the start, so the template's ground layer
		// (y = groundLevel) sits on the median ground block
		BlockPos start = new BlockPos(ox, ground.getAsInt() + 1 - this.groundLevel, oz);
		return JigsawPlacement.addPieces(ctx, this.startPool, Optional.empty(), this.size, start, false, Optional.empty(),
			new JigsawStructure.MaxDistance(this.maxDistance), PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.APPLY_WATERLOGGING);
	}

	@Override
	public StructureType<?> type() {
		return TYPE;
	}
}
