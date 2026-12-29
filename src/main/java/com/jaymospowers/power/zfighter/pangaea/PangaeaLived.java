package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.HomeMapTowns;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

/**
 * What of the Overworld is somebody's, and so comes through whole when the lands join: every chunk people have spent
 * {@link #LIVED} ticks near, all told, every town with its fields, and round every bed. The chunks on the disk are looked
 * through a few at a time on the game's own reading thread, and none is loaded.
 */
public final class PangaeaLived {
	/** Ten minutes: the game counts, for every chunk, how long somebody's been near it. */
	static final long LIVED = 12000L;
	/** How far round a bed is kept, and round a town by its size (a camp, a village, a fiefdom, a kingdom), in chunks. */
	private static final int BED = 4;
	private static final int[] TOWN = {3, 5, 7, 9};
	private static final int AT_ONCE = 64;
	private static final Pattern NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

	private PangaeaLived() {
	}

	/** Everything that's somebody's, wherever it's written. */
	static CompletableFuture<LongOpenHashSet> find(MinecraftServer server) {
		ServerLevel level = server.overworld();
		LongOpenHashSet known = new LongOpenHashSet();
		for (int[] town : HomeMapTowns.seats(server)) {
			round(known, town[0] >> 4, town[1] >> 4, TOWN[Math.clamp(town[2] - 1, 0, TOWN.length - 1)]);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
			if (bed != null && bed.respawnData().dimension() == Level.OVERWORLD) {
				round(known, bed.respawnData().pos().getX() >> 4, bed.respawnData().pos().getZ() >> 4, BED);
			}
			if (player.level() == level) {
				round(known, player.chunkPosition().x(), player.chunkPosition().z(), 2);
			}
		}
		Path folder = DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("region");
		ChunkScanAccess scanner = level.getChunkSource().chunkScanner();
		return CompletableFuture.supplyAsync(() -> onDisk(folder), Util.ioPool()).thenCompose(all -> look(scanner, all, 0, known, LIVED));
	}

	/** Every chunk of the Overworld anybody's been near for {@code least} ticks, all told. */
	public static CompletableFuture<LongOpenHashSet> visited(MinecraftServer server, long least) {
		Path folder = DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("region");
		ChunkScanAccess scanner = server.overworld().getChunkSource().chunkScanner();
		return CompletableFuture.supplyAsync(() -> onDisk(folder), Util.ioPool()).thenCompose(all -> look(scanner, all, 0, new LongOpenHashSet(), least));
	}

	static void round(LongSet out, int x, int z, int by) {
		for (int i = -by; i <= by; i++) {
			for (int j = -by; j <= by; j++) {
				if (i * i + j * j <= by * by + 1) {
					out.add(ChunkPos.pack(x + i, z + j));
				}
			}
		}
	}

	/** A few chunks' counts at a time, and then the next few. */
	private static CompletableFuture<LongOpenHashSet> look(ChunkScanAccess scanner, LongArrayList all, int from, LongOpenHashSet out, long least) {
		if (from >= all.size()) {
			return CompletableFuture.completedFuture(out);
		}
		int to = Math.min(all.size(), from + AT_ONCE);
		CollectFields[] read = new CollectFields[to - from];
		CompletableFuture<?>[] asked = new CompletableFuture<?>[to - from];
		for (int i = from; i < to; i++) {
			read[i - from] = new CollectFields(new FieldSelector(LongTag.TYPE, "InhabitedTime"));
			asked[i - from] = scanner.scanChunk(new ChunkPos(ChunkPos.getX(all.getLong(i)), ChunkPos.getZ(all.getLong(i))), read[i - from]);
		}
		return CompletableFuture.allOf(asked).handleAsync((done, failed) -> {
			for (int i = from; i < to; i++) {
				// (one that couldn't be read is kept, to be safe)
				if (asked[i - from].isCompletedExceptionally() || read[i - from].getResult() instanceof CompoundTag tag && tag.getLongOr("InhabitedTime", 0L) >= least) {
					out.add(all.getLong(i));
				}
			}
			return out;
		}, Util.ioPool()).thenCompose(same -> look(scanner, all, to, out, least));
	}

	/** Every chunk that's on the disk, from the tables at the head of the region files. */
	static LongArrayList onDisk(Path folder) {
		LongArrayList out = new LongArrayList();
		if (!Files.isDirectory(folder)) {
			return out;
		}
		List<Path> files;
		try (var list = Files.list(folder)) {
			files = list.toList();
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		for (Path file : files) {
			Matcher name = NAME.matcher(file.getFileName().toString());
			if (!name.matches()) {
				continue;
			}
			int rx = Integer.parseInt(name.group(1)), rz = Integer.parseInt(name.group(2));
			try (InputStream raw = Files.newInputStream(file); DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw, 4096))) {
				for (int i = 0; i < 1024 && Files.size(file) >= 4096; i++) {
					if (in.readInt() != 0) {
						out.add(ChunkPos.pack((rx << 5) + (i & 31), (rz << 5) + (i >> 5)));
					}
				}
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't look through {} for what's lived in", file, e);
			}
		}
		return out;
	}
}
