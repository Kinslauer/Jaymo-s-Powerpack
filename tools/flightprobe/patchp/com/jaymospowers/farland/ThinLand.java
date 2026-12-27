package com.jaymospowers.farland;

import com.jaymospowers.compat.DhBand;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;

/**
 * A chunk as far land needs it: the sections someone standing outside could see into, whole, and every one buried under
 * them as solid blocks of one kind. In a stacked world only the Overworld band is kept, all Distant Horizons reads there
 * ({@link DhBand}). Written by the server and read by the player's game ({@link FarLand}).
 */
public final class ThinLand {
	private static final int AIR = 0, BURIED = 1, WHOLE = 2;
	private static final int COLUMNS = 16 * 16;

	private ThinLand() {
	}

	/** The first section of {@code level} that far land is read from, and one past the last (counted from its lowest). */
	public static int[] band(final Level level) {
		final int[] band = DhBand.of(level);
		return band == null ? new int[] {0, level.getSectionsCount()}
			: new int[] {level.getSectionIndex(band[0]), level.getSectionIndex(band[1] - 1) + 1};
	}

	/** Writes {@code sections} (all of the chunk's, lowest first; null for none) between {@code low} and {@code high}, the highest first. */
	public static void write(final FriendlyByteBuf to, final LevelChunkSection[] sections, final int low, final int high, final Level level) {
		final IdMap<Holder<Biome>> biomes = level.registryAccess().lookupOrThrow(Registries.BIOME).asHolderIdMap();
		final boolean[] covered = new boolean[COLUMNS];
		int open = COLUMNS;
		for (int i = high - 1; i >= low; i--) {
			final LevelChunkSection section = sections[i];
			if (section == null || section.hasOnlyAir()) {
				to.writeByte(open > 0 ? AIR : BURIED);
				if (open == 0) {
					// (a hall under the ground: nobody sees it from out here)
					to.writeVarInt(Block.getId(Blocks.STONE.defaultBlockState()));
					to.writeVarInt(section == null ? 0 : Math.max(0, biomes.getId(section.getNoiseBiome(2, 2, 2))));
				}
			} else if (open > 0) {
				to.writeByte(WHOLE);
				section.write(to);
				open -= cover(section, covered);
			} else {
				to.writeByte(BURIED);
				to.writeVarInt(Block.getId(kind(section)));
				to.writeVarInt(Math.max(0, biomes.getId(section.getNoiseBiome(2, 2, 2))));
			}
		}
	}

	/** Marks the columns that {@code section} closes to the sky; how many weren't closed already. */
	private static int cover(final LevelChunkSection section, final boolean[] covered) {
		int closed = 0;
		for (int column = 0; column < COLUMNS; column++) {
			if (covered[column]) {
				continue;
			}
			for (int y = 15; y >= 0; y--) {
				if (section.getBlockState(column & 15, y, column >> 4).isSolidRender()) {
					covered[column] = true;
					closed++;
					break;
				}
			}
		}
		return closed;
	}

	/** What a buried section is filled with: the highest solid block at its middle. */
	private static BlockState kind(final LevelChunkSection section) {
		for (int y = 15; y >= 0; y--) {
			final BlockState state = section.getBlockState(8, y, 8);
			if (state.isSolidRender()) {
				return state;
			}
		}
		return Blocks.STONE.defaultBlockState();
	}

	/**
	 * Reads what {@link #write} wrote back into a chunk's sections, on any one thread. Sections of one kind are shared
	 * between chunks, so they're only ever to be read.
	 */
	public static final class Reader {
		private final PalettedContainerFactory containers;
		private final IdMap<Holder<Biome>> biomes;
		private final int count;
		private final LevelChunkSection air;
		private final Map<BlockState, Map<Holder<Biome>, LevelChunkSection>> buried = new IdentityHashMap<>();

		public Reader(final Level level) {
			this.containers = PalettedContainerFactory.create(level.registryAccess());
			this.biomes = level.registryAccess().lookupOrThrow(Registries.BIOME).asHolderIdMap();
			this.count = level.getSectionsCount();
			this.air = new LevelChunkSection(this.containers);
		}

		public LevelChunkSection[] read(final FriendlyByteBuf from, final int low, final int high) {
			if (low < 0 || high > this.count) {
				throw new IllegalArgumentException("sections " + low + " to " + high + " of " + this.count);
			}
			final LevelChunkSection[] sections = new LevelChunkSection[this.count];
			for (int i = 0; i < this.count; i++) {
				sections[i] = this.air;
			}
			for (int i = high - 1; i >= low; i--) {
				switch (from.readByte()) {
					case WHOLE -> {
						sections[i] = new LevelChunkSection(this.containers);
						sections[i].read(from);
					}
					case BURIED -> sections[i] = buried(Block.stateById(from.readVarInt()), this.biomes.byIdOrThrow(from.readVarInt()));
					default -> {
					}
				}
			}
			return sections;
		}

		private LevelChunkSection buried(final BlockState state, final Holder<Biome> biome) {
			return this.buried.computeIfAbsent(state, s -> new IdentityHashMap<>()).computeIfAbsent(biome, b -> {
				final LevelChunkSection section = new LevelChunkSection(this.containers);
				for (int i = 0; i < 16 * COLUMNS; i++) {
					section.setBlockState(i & 15, i >> 8, i >> 4 & 15, state, false);
				}
				final var land = this.containers.createForBiomes();
				for (int i = 0; i < 64; i++) {
					land.getAndSetUnchecked(i & 3, i >> 4, i >> 2 & 3, biome);
				}
				return new LevelChunkSection(section.getStates(), land);
			});
		}
	}
}
