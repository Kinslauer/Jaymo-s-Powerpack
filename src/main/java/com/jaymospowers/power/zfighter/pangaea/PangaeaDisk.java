package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.past.PastVisits;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/** For {@code mixin/PangaeaRegionsMixin}: whose folder a chunk is in ({@link PangaeaJoined#folder}); a visit to a past day has one of its own too. */
public final class PangaeaDisk {
	/** What a joining's folders end in, before its number. */
	public static final String FOLDER = "_pangaea";

	private PangaeaDisk() {
	}

	public static int folder(ResourceKey<Level> level, long chunk) {
		int visit = PastVisits.folder(level);
		return visit != 0 ? visit : PangaeaJoined.folder(level, chunk);
	}

	/** Which joining the Overworld is the land of now: 0 for the old land. */
	public static int round() {
		PangaeaJoined joined = PangaeaJoined.now();
		return joined == null ? 0 : joined.round();
	}

	/** Which of its chunks are the old land all the same. */
	public static LongSet kept() {
		PangaeaJoined joined = PangaeaJoined.now();
		return joined == null ? LongSet.of() : new LongOpenHashSet(joined.kept().chunks());
	}

	/**
	 * What's on the disk for {@code pos} in the Overworld's land of joining {@code round} (0: the old land), whichever it is now; null if there's nothing.
	 * Only for land that isn't the one there now: nothing writes to that, so it's read past the game's own storage.
	 */
	public static @Nullable CompoundTag read(MinecraftServer server, ChunkPos pos, int round) throws IOException {
		return read(DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("region" + (round == 0 ? "" : FOLDER + round)), pos);
	}

	/** What the region files in {@code folder} have for {@code pos}, or null. */
	public static @Nullable CompoundTag read(Path folder, ChunkPos pos) throws IOException {
		Path file = folder.resolve("r." + (pos.x() >> 5) + "." + (pos.z() >> 5) + ".mca");
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
			long head = 4L * ((pos.x() & 31) + (pos.z() & 31) * 32);
			if (in.length() < head + 4) {
				return null;
			}
			in.seek(head);
			long at = (in.readInt() >>> 8) * 4096L;
			if (at == 0 || in.length() < at + 5) {
				return null;
			}
			in.seek(at);
			int length = in.readInt() - 1, how = in.readUnsignedByte();
			byte[] bytes;
			if ((how & 128) != 0) {
				// (too big for the file: it has one of its own)
				bytes = Files.readAllBytes(file.resolveSibling("c." + pos.x() + "." + pos.z() + ".mcc"));
			} else {
				if (length <= 0 || length > in.length() - at - 5) {
					return null;
				}
				bytes = new byte[length];
				in.readFully(bytes);
			}
			RegionFileVersion version = RegionFileVersion.fromId(how & 127);
			if (version == null) {
				return null;
			}
			try (DataInputStream data = new DataInputStream(new BufferedInputStream(version.wrap(new ByteArrayInputStream(bytes))))) {
				return NbtIo.read(data, NbtAccounter.unlimitedHeap());
			}
		}
	}
}
