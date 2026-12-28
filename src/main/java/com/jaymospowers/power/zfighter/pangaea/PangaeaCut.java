package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * A square of the Maw as it stands, streets and wrecks and all, kept in the world's own folder so that a piece of the joined land
 * can be laid from it: the Maw's ruins aren't made by its generator but by the Lost Cities, only there and only as the ground is
 * walked, and Los Perrito was built by hand. {@link PangaeaCuts} takes them, a few chunks at a time, before they're needed.
 *
 * @param x       the square's corner in the Maw (chunks)
 * @param street  how high its streets lie, most of them
 * @param streets the same for each chunk ({@code z * WIDE + x})
 */
record PangaeaCut(World world, Path folder, int x, int z, int street, int[] streets) {
	/** How wide it is (chunks), and the height it is taken down to: under that a piece has the Maw's plain rock. */
	static final int WIDE = 72, FLOOR = 32;
	private static final String SAID = "cut.dat";
	private static final int CELLS = 4096;

	static Path folder(MinecraftServer server, World world) {
		return server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve("pangaea_" + world.name().toLowerCase(Locale.ROOT));
	}

	/** The finished cut of {@code world}, or null if there's none yet. */
	static @Nullable PangaeaCut read(MinecraftServer server, World world) {
		Path folder = folder(server, world), said = folder.resolve(SAID);
		if (!Files.isRegularFile(said)) {
			return null;
		}
		try {
			CompoundTag tag = NbtIo.readCompressed(said, NbtAccounter.unlimitedHeap());
			int[] streets = tag.getIntArray("streets").orElseGet(() -> new int[0]);
			return streets.length != WIDE * WIDE ? null : new PangaeaCut(world, folder, tag.getIntOr("x", 0), tag.getIntOr("z", 0), tag.getIntOr("street", 64), streets);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("The joined land's cut of {} couldn't be read", world, e);
			return null;
		}
	}

	/** Says the cut is whole: {@code lows} is how high each chunk's low ground was. The last thing written. */
	static PangaeaCut done(MinecraftServer server, World world, int x, int z, int[] lows) throws IOException {
		int[] streets = new int[WIDE * WIDE], round = new int[25];
		for (int i = 0; i < streets.length; i++) {
			// (a chunk with a tower to its sides takes the streets round it)
			int n = 0;
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					int cx = i % WIDE + dx, cz = i / WIDE + dz;
					if (cx >= 0 && cx < WIDE && cz >= 0 && cz < WIDE) {
						round[n++] = lows[cz * WIDE + cx];
					}
				}
			}
			Arrays.sort(round, 0, n);
			streets[i] = round[n / 2];
		}
		int[] all = streets.clone();
		Arrays.sort(all);
		Path folder = folder(server, world), fresh = folder.resolve(SAID + "_new");
		PangaeaCut cut = new PangaeaCut(world, folder, x, z, all[all.length / 2], streets);
		CompoundTag tag = new CompoundTag();
		tag.putInt("x", x);
		tag.putInt("z", z);
		tag.putInt("street", cut.street);
		tag.putIntArray("streets", streets);
		NbtIo.writeCompressed(tag, fresh);
		Files.move(fresh, folder.resolve(SAID), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		return cut;
	}

	boolean has(int chunkX, int chunkZ) {
		return chunkX >= this.x && chunkX < this.x + WIDE && chunkZ >= this.z && chunkZ < this.z + WIDE;
	}

	/** How high the streets lie at the block column (x, z) of the Maw, run smoothly from chunk to chunk. */
	double street(int x, int z) {
		double at = (x - 8) / 16.0 - this.x, along = (z - 8) / 16.0 - this.z;
		int ix = (int) Math.floor(at), iz = (int) Math.floor(along);
		double fx = at - ix, fz = along - iz;
		return (this.of(ix, iz) * (1.0 - fx) + this.of(ix + 1, iz) * fx) * (1.0 - fz) + (this.of(ix, iz + 1) * (1.0 - fx) + this.of(ix + 1, iz + 1) * fx) * fz;
	}

	private int of(int cx, int cz) {
		return this.streets[Math.clamp(cz, 0, WIDE - 1) * WIDE + Math.clamp(cx, 0, WIDE - 1)];
	}

	// ---- its chunks ---------------------------------------------------------------------------------------------------

	private static RegionFile open(Path folder, int chunkX, int chunkZ) throws IOException {
		return new RegionFile(new RegionStorageInfo("pangaea_cut", ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), "cut"), folder.resolve("r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca"),
			folder, false);
	}

	/** Keeps {@code chunk} in {@code folder}; how high its low ground is. */
	static int keep(Path folder, ChunkAccess chunk) throws IOException {
		ChunkPos pos = chunk.getPos();
		CompoundTag tag = new CompoundTag();
		ListTag sections = new ListTag();
		LevelChunkSection[] all = chunk.getSections();
		for (int s = Math.max(0, FLOOR - chunk.getMinY() >> 4); s < all.length; s++) {
			if (!all[s].hasOnlyAir()) {
				CompoundTag section = kept(all[s]);
				section.putInt("Y", chunk.getMinSectionY() + s);
				sections.add(section);
			}
		}
		tag.put("sections", sections);
		try (RegionFile file = open(folder, pos.x(), pos.z()); DataOutputStream out = file.getChunkDataOutputStream(pos)) {
			NbtIo.write(tag, out);
		}
		int[] tops = new int[256];
		for (int i = 0; i < 256; i++) {
			tops[i] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4);
		}
		Arrays.sort(tops);
		return tops[51];
	}

	/** Dry, and with nothing in it that has more to it than its block. */
	private static BlockState plain(BlockState state) {
		if (state.hasBlockEntity()) {
			return Blocks.AIR.defaultBlockState();
		}
		if (!state.getFluidState().isEmpty()) {
			return state.hasProperty(BlockStateProperties.WATERLOGGED) ? state.setValue(BlockStateProperties.WATERLOGGED, false) : Blocks.AIR.defaultBlockState();
		}
		return state;
	}

	private static CompoundTag kept(LevelChunkSection section) {
		Map<BlockState, Integer> numbers = new IdentityHashMap<>();
		ListTag palette = new ListTag();
		int[] cells = new int[CELLS];
		BlockState last = null;
		int number = 0;
		for (int i = 0; i < CELLS; i++) {
			BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
			if (state != last) {
				last = state;
				BlockState plain = plain(state);
				Integer known = numbers.get(plain);
				if (known == null) {
					known = palette.size();
					numbers.put(plain, known);
					palette.add(BlockState.CODEC.encodeStart(NbtOps.INSTANCE, plain).getOrThrow());
				}
				number = known;
			}
			cells[i] = number;
		}
		int bits = bits(palette.size()), each = 64 / bits;
		long[] data = new long[(CELLS + each - 1) / each];
		for (int i = 0; i < CELLS; i++) {
			data[i / each] |= (long) cells[i] << i % each * bits;
		}
		CompoundTag tag = new CompoundTag();
		tag.put("palette", palette);
		tag.putLongArray("data", data);
		return tag;
	}

	private static int bits(int palette) {
		return Math.max(1, 32 - Integer.numberOfLeadingZeros(palette - 1));
	}

	/** The cut's chunk at {@code pos} of the Maw, with {@code air} for its biome; null outside the cut, or if it can't be read. Asked on the chunk threads. */
	@Nullable ProtoChunk chunk(ChunkPos pos, LevelHeightAccessor heights, PalettedContainerFactory containers, Holder<Biome> air) {
		if (!this.has(pos.x(), pos.z())) {
			return null;
		}
		CompoundTag tag;
		try (RegionFile file = open(this.folder, pos.x(), pos.z()); DataInputStream in = file.getChunkDataInputStream(pos)) {
			if (in == null) {
				return null;
			}
			tag = NbtIo.read(in);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("The joined land's cut of {} can't be read at {}", this.world, pos, e);
			return null;
		}
		ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, heights, containers, null);
		for (Tag one : tag.getListOrEmpty("sections")) {
			if (!(one instanceof CompoundTag section)) {
				continue;
			}
			int s = section.getIntOr("Y", 0) - chunk.getMinSectionY();
			ListTag palette = section.getListOrEmpty("palette");
			long[] data = section.getLongArray("data").orElseGet(() -> new long[0]);
			int bits = bits(palette.size()), each = 64 / bits;
			if (s < 0 || s >= chunk.getSections().length || palette.isEmpty() || data.length < (CELLS + each - 1) / each) {
				continue;
			}
			BlockState[] states = new BlockState[palette.size()];
			for (int i = 0; i < states.length; i++) {
				// (a block whose mod has gone since leaves a hole)
				states[i] = BlockState.CODEC.parse(NbtOps.INSTANCE, palette.get(i)).result().orElse(Blocks.AIR.defaultBlockState());
			}
			LevelChunkSection to = chunk.getSections()[s];
			long mask = (1L << bits) - 1L;
			for (int i = 0; i < CELLS; i++) {
				BlockState state = states[(int) Math.min(states.length - 1, data[i / each] >>> i % each * bits & mask)];
				if (!state.isAir()) {
					to.setBlockState(i & 15, i >> 8, i >> 4 & 15, state, false);
				}
			}
		}
		chunk.fillBiomesFromNoise((qx, qy, qz) -> air);
		chunk.setPersistedStatus(ChunkStatus.BIOMES);
		return chunk;
	}
}
