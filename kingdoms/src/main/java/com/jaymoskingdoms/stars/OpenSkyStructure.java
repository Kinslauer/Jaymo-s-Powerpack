package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * A structure that stands only where the land (or the lack of it) suits it, checked before it is placed: one structure
 * written in place ({@code structure}), and the ground round the chunk's middle looked at {@code reach} blocks out each way.
 * <ul>
 * <li>{@code "open"}: nothing at all from {@code low} up to {@code high} (a sanctum floating in the Aether's open sky, over
 * or under its islands; the Void Sovereign's island hanging over the End's void).</li>
 * <li>{@code "ground"}: land everywhere, its top at {@code low} or over, no more than {@code spread} blocks from highest to
 * lowest (the Ruined Capital, on the outer End islands' high ground).</li>
 * </ul>
 * It then stands as it would anywhere, held to this structure's biomes (data {@code worldgen/structure}, type
 * {@code jaymoskingdoms:open_sky}).
 */
public final class OpenSkyStructure extends Structure {
	public static final MapCodec<OpenSkyStructure> CODEC = RecordCodecBuilder.<OpenSkyStructure>mapCodec(i -> i.group(
			settingsCodec(i),
			Structure.CODEC.fieldOf("structure").forGetter(s -> s.structure),
			Codec.STRING.optionalFieldOf("needs", "open").forGetter(s -> s.needs),
			Codec.intRange(0, 64).optionalFieldOf("reach", 16).forGetter(s -> s.reach),
			Codec.INT.fieldOf("low").forGetter(s -> s.low),
			Codec.INT.optionalFieldOf("high", 0).forGetter(s -> s.high),
			Codec.intRange(0, 64).optionalFieldOf("spread", 8).forGetter(s -> s.spread))
		.apply(i, OpenSkyStructure::new));

	public static StructureType<OpenSkyStructure> TYPE;

	private final Holder<Structure> structure;
	private final String needs;
	private final int reach, low, high, spread;

	public OpenSkyStructure(StructureSettings settings, Holder<Structure> structure, String needs, int reach, int low, int high, int spread) {
		super(settings);
		this.structure = structure;
		this.needs = needs;
		this.reach = reach;
		this.low = low;
		this.high = high;
		this.spread = spread;
	}

	public static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("open_sky"), () -> CODEC);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		if (!this.structure.isBound() || this.structure.value() instanceof OpenSkyStructure) {
			return Optional.empty();
		}
		ChunkPos chunk = context.chunkPos();
		int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
		int[][] probes = {{0, 0}, {this.reach, 0}, {-this.reach, 0}, {0, this.reach}, {0, -this.reach}, {this.reach, this.reach},
			{-this.reach, -this.reach}, {this.reach, -this.reach}, {-this.reach, this.reach}};
		ChunkGenerator gen = context.chunkGenerator();
		if ("ground".equals(this.needs)) {
			int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
			for (int[] p : probes) {
				int top = gen.getBaseHeight(x + p[0], z + p[1], Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
				if (top < this.low) {
					return Optional.empty();
				}
				min = Math.min(min, top);
				max = Math.max(max, top);
			}
			if (max - min > this.spread) {
				return Optional.empty();
			}
		} else {
			for (int[] p : probes) {
				NoiseColumn column = gen.getBaseColumn(x + p[0], z + p[1], context.heightAccessor(), context.randomState());
				for (int y = this.low; y <= this.high; y++) {
					if (!column.getBlock(y).isAir()) {
						return Optional.empty();
					}
				}
			}
		}
		GenerationContext there = new GenerationContext(context.registryAccess(), gen, context.biomeSource(), context.climateSampler(),
			context.randomState(), context.structureTemplateManager(), context.seed(), chunk, context.heightAccessor(), this.biomes()::contains);
		return this.structure.value().findValidGenerationPoint(there);
	}

	@Override
	public StructureType<?> type() {
		return TYPE;
	}
}
