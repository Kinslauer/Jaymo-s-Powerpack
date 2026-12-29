package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * Where past days are written down, in the world's own folder ({@code jaymospowers/past}). Everything but {@link #open} and
 * {@link #close} is done on one thread of its own, of low priority: nothing here is ever waited for by the server.
 * <ul>
 * <li>{@code found.dat}: every chunk anybody has found, and the day they did.</li>
 * <li>{@code land/r.X.Z.past}: copies of what stood there, one after another, in files of 32 by 32 chunks. Each says the last day
 * it still stood ({@link Copy#through}).</li>
 * <li>{@code walks/DAY/PLAYER}: where each player went.</li>
 * </ul>
 * Files are only ever added to. One cut short by a crash is mended as it's next opened: whatever is whole stays.
 */
final class PastStore implements AutoCloseable {
	private static final int FOUND_SIZE = Long.BYTES + Integer.BYTES, HEAD = 4 + 4 + 2 + 2, OPEN_AT_ONCE = 16;
	/** No copy is near this long; a length past it is a torn end. */
	private static final int LONGEST = 1 << 24;

	/** One copy in a region's file: the last day it stood, and where it is. */
	private record Copy(int through, long at, int length) {
	}

	private static final class Region {
		final RandomAccessFile file;
		final Int2ObjectOpenHashMap<List<Copy>> copies = new Int2ObjectOpenHashMap<>();
		long end;

		Region(RandomAccessFile file) {
			this.file = file;
		}
	}

	private final Path folder;
	private final ExecutorService thread;
	private final Map<Long, Region> regions = new LinkedHashMap<>(32, 0.75F, true);
	private volatile long size;

	private PastStore(Path folder) {
		this.folder = folder;
		this.thread = Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, "Jaymo's Powers past days");
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY);
			return thread;
		});
	}

	static PastStore open(Path folder) throws IOException {
		Files.createDirectories(folder.resolve("land"));
		Files.createDirectories(folder.resolve("walks"));
		PastStore store = new PastStore(folder);
		store.thread.execute(() -> {
			try (Stream<Path> files = Files.walk(folder)) {
				store.size = files.filter(Files::isRegularFile).mapToLong(file -> file.toFile().length()).sum();
			} catch (IOException | UncheckedIOException e) {
				JaymosPowers.LOGGER.warn("Couldn't add up how big the past days are", e);
			}
		});
		return store;
	}

	/** How much room it all takes (bytes); 0 until it's been added up. */
	long size() {
		return this.size;
	}

	/** Everything asked for so far is done. */
	CompletableFuture<Void> settled() {
		return CompletableFuture.runAsync(() -> {
		}, this.thread);
	}

	@Override
	public void close() {
		this.thread.execute(() -> {
			this.regions.values().forEach(PastStore::shut);
			this.regions.clear();
		});
		this.thread.shutdown();
		try {
			if (!this.thread.awaitTermination(60, TimeUnit.SECONDS)) {
				JaymosPowers.LOGGER.warn("The last of the past days couldn't be written down in time");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// ---------------------------------------------------------------- what's been found

	/** Every chunk that's been found, and when. Read as the server starts. */
	Long2IntOpenHashMap found() throws IOException {
		Long2IntOpenHashMap out = new Long2IntOpenHashMap();
		Path file = this.folder.resolve("found.dat");
		if (!Files.isRegularFile(file)) {
			return out;
		}
		long whole = Files.size(file) / FOUND_SIZE;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
			for (long i = 0; i < whole; i++) {
				out.putIfAbsent(in.readLong(), in.readInt());
			}
		}
		if (whole * FOUND_SIZE != Files.size(file)) {
			try (RandomAccessFile torn = new RandomAccessFile(file.toFile(), "rw")) {
				torn.setLength(whole * FOUND_SIZE);
			}
		}
		return out;
	}

	void find(Long2IntMap chunks) {
		this.append(this.folder.resolve("found.dat"), out -> {
			for (Long2IntMap.Entry one : chunks.long2IntEntrySet()) {
				out.writeLong(one.getLongKey());
				out.writeInt(one.getIntValue());
			}
		});
	}

	// ---------------------------------------------------------------- where everybody went

	/** One place somebody was: the game's time, where, which way they looked (256ths of a turn) and how they went ({@link PastDays}). */
	record Step(int time, float x, float y, float z, byte yaw, byte pitch, byte how) {
	}

	void walked(int day, UUID player, List<Step> steps) {
		this.append(this.folder.resolve("walks").resolve(Integer.toString(day)).resolve(player.toString()), out -> {
			for (Step step : steps) {
				out.writeInt(step.time);
				out.writeFloat(step.x);
				out.writeFloat(step.y);
				out.writeFloat(step.z);
				out.writeByte(step.yaw);
				out.writeByte(step.pitch);
				out.writeByte(step.how);
			}
		});
	}

	/** Where {@code player} went on {@code day}, in order. */
	CompletableFuture<List<Step>> walk(int day, UUID player) {
		return CompletableFuture.supplyAsync(() -> {
			List<Step> steps = new ArrayList<>();
			Path file = this.folder.resolve("walks").resolve(Integer.toString(day)).resolve(player.toString());
			if (Files.isRegularFile(file)) {
				try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
					for (long left = Files.size(file) / 19; left > 0; left--) {
						steps.add(new Step(in.readInt(), in.readFloat(), in.readFloat(), in.readFloat(), in.readByte(), in.readByte(), in.readByte()));
					}
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			}
			return steps;
		}, this.thread);
	}

	// ---------------------------------------------------------------- what stood

	/** {@code section} (counted from height 0) of {@code chunk} stood as {@code was} up to the end of day {@code through}. */
	CompletableFuture<Integer> keep(long chunk, int section, int through, Supplier<PastSection> was) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				byte[] bytes = was.get().write();
				Region region = this.region(chunk);
				RandomAccessFile file = region.file;
				java.nio.ByteBuffer all = java.nio.ByteBuffer.allocate(HEAD + bytes.length);
				all.putInt(bytes.length).putInt(through).putShort(place(chunk)).putShort((short) section).put(bytes);
				file.seek(region.end);
				file.write(all.array());
				region.copies.computeIfAbsent(key(place(chunk), section), k -> new ArrayList<>(1)).add(new Copy(through, region.end + HEAD, bytes.length));
				region.end += all.capacity();
				this.size += all.capacity();
				return all.capacity();
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't keep how {} stood on day {}", ChunkPos.unpack(chunk), through, e);
				return 0;
			}
		}, this.thread);
	}

	/**
	 * How {@code section} of {@code chunk} stood at the end of {@code day}: the earliest copy that lasted that long, or null if
	 * nothing there has changed since, and it's as it is now.
	 */
	CompletableFuture<@Nullable PastSection> stood(long chunk, int section, int day) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				Region region = this.region(chunk);
				Copy best = null;
				// (of two for one day the first is right: a server started again in the middle of a day copies once more)
				for (Copy copy : region.copies.getOrDefault(key(place(chunk), section), List.of())) {
					if (copy.through >= day && (best == null || copy.through < best.through)) {
						best = copy;
					}
				}
				if (best == null) {
					return null;
				}
				byte[] bytes = new byte[best.length];
				region.file.seek(best.at);
				region.file.readFully(bytes);
				return PastSection.read(bytes);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}, this.thread);
	}

	private static short place(long chunk) {
		return (short) ((ChunkPos.getZ(chunk) & 31) << 5 | ChunkPos.getX(chunk) & 31);
	}

	private static int key(int place, int section) {
		return place << 16 | section & 0xFFFF;
	}

	private Region region(long chunk) throws IOException {
		int x = ChunkPos.getX(chunk) >> 5, z = ChunkPos.getZ(chunk) >> 5;
		long name = ChunkPos.pack(x, z);
		Region region = this.regions.get(name);
		if (region != null) {
			return region;
		}
		RandomAccessFile file = new RandomAccessFile(this.folder.resolve("land").resolve("r." + x + "." + z + ".past").toFile(), "rw");
		region = new Region(file);
		long length = file.length();
		while (region.end + HEAD <= length) {
			file.seek(region.end);
			byte[] head = new byte[HEAD];
			file.readFully(head);
			java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(head);
			int bytes = in.getInt(), through = in.getInt(), place = in.getShort(), section = in.getShort();
			if (bytes <= 0 || bytes > LONGEST || region.end + HEAD + bytes > length) {
				break;
			}
			region.copies.computeIfAbsent(key(place, section), k -> new ArrayList<>(1)).add(new Copy(through, region.end + HEAD, bytes));
			region.end += HEAD + bytes;
		}
		if (region.end < length) {
			file.setLength(region.end);
		}
		this.regions.put(name, region);
		if (this.regions.size() > OPEN_AT_ONCE) {
			var oldest = this.regions.values().iterator();
			shut(oldest.next());
			oldest.remove();
		}
		return region;
	}

	private static void shut(Region region) {
		try {
			region.file.close();
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't close a file of past days", e);
		}
	}

	private interface Writing {
		void to(DataOutputStream out) throws IOException;
	}

	private void append(Path file, Writing what) {
		this.thread.execute(() -> {
			try {
				Files.createDirectories(file.getParent());
				long before = Files.isRegularFile(file) ? Files.size(file) : 0L;
				try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND)))) {
					what.to(out);
				}
				this.size += Files.size(file) - before;
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't write to {}", file, e);
			}
		});
	}
}
