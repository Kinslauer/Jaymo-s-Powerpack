package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Where past days are written down, in the world's own folder ({@code jaymospowers/past}). Everything but {@link #open} and
 * {@link #close} is done on one thread of its own, of low priority: nothing here is ever waited for by the server.
 * <ul>
 * <li>{@code found.dat}: every chunk anybody has found, and the day they did; {@code found_N.dat} for the land of the Nth joining.</li>
 * <li>{@code land/r.X.Z.past}: copies of what stood there, one after another, in files of 32 by 32 chunks. Each says the last day
 * it still stood ({@link Copy#through}).</li>
 * <li>{@code land/r.X.Z.edits}: what visitors to a past day changed there, and from which day to which it's so ({@link #change}). It's laid
 * over the copies as they're read, which stay as they were.</li>
 * <li>{@code walks/DAY/PLAYER}: where each player went.</li>
 * <li>{@code folk/DAY}: where townspeople went, and {@code faces.dat}: what each looked like, from which day.</li>
 * </ul>
 * Files are only ever added to, but for {@link #thin}, which writes each anew beside it and puts it in its place. One cut short by a crash is mended as it's next opened: whatever is whole stays.
 */
final class PastStore implements AutoCloseable {
	private static final int FOUND_SIZE = Long.BYTES + Integer.BYTES, HEAD = 4 + 4 + 2 + 2, OPEN_AT_ONCE = 16;
	/** No copy is near this long; a length past it is a torn end. */
	private static final int LONGEST = 1 << 24;

	/** One copy in a region's file: the last day it stood, and where it is. */
	private record Copy(int through, long at, int length) {
	}

	/** A block changed in a past day: from being {@code was} to {@code now}, and what it holds. Places are the Overworld level's own. */
	record Change(BlockPos pos, BlockState was, BlockState now, @Nullable CompoundTag holder) {
	}

	/** From the end of day {@code from} to the end of day {@code until}, {@code pos} is {@code now}. */
	private record Edit(BlockPos pos, int from, int until, BlockState now, @Nullable CompoundTag holder) {
	}

	private static final class Region {
		final Int2ObjectOpenHashMap<List<Edit>> edits = new Int2ObjectOpenHashMap<>();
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

	private static String foundIn(int land) {
		return land == 0 ? "found.dat" : "found_" + land + ".dat";
	}

	/** Every chunk of {@code land} ({@link PastAges}) that's been found, and when. Read as the server starts. */
	Long2IntOpenHashMap found(int land) throws IOException {
		Long2IntOpenHashMap out = new Long2IntOpenHashMap();
		Path file = this.folder.resolve(foundIn(land));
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

	void find(int land, Long2IntMap chunks) {
		this.append(this.folder.resolve(foundIn(land)), out -> {
			for (Long2IntMap.Entry one : chunks.long2IntEntrySet()) {
				out.writeLong(one.getLongKey());
				out.writeInt(one.getIntValue());
			}
		});
	}

	// ---------------------------------------------------------------- where everybody went

	/** One place somebody was: the Overworld's clock, where, which way they looked (256ths of a turn) and how they went ({@link PastDays}). */
	record Step(int time, float x, float y, float z, byte yaw, byte pitch, byte how) {
		static final int SIZE = 19;

		void write(DataOutputStream out) throws IOException {
			out.writeInt(this.time);
			out.writeFloat(this.x);
			out.writeFloat(this.y);
			out.writeFloat(this.z);
			out.writeByte(this.yaw);
			out.writeByte(this.pitch);
			out.writeByte(this.how);
		}

		static Step read(DataInputStream in) throws IOException {
			return new Step(in.readInt(), in.readFloat(), in.readFloat(), in.readFloat(), in.readByte(), in.readByte(), in.readByte());
		}
	}

	void walked(int day, UUID player, List<Step> steps) {
		this.append(this.folder.resolve("walks").resolve(Integer.toString(day)).resolve(player.toString()), out -> {
			for (Step step : steps) {
				step.write(out);
			}
		});
	}

	/** What {@code who} looks like, on {@code day}: only written if it isn't what they looked like last. */
	void face(UUID who, int day, CompoundTag face) {
		this.thread.execute(() -> {
			try {
				List<Face> known = this.faces().computeIfAbsent(who, id -> new ArrayList<>(1));
				if (!known.isEmpty() && known.getLast().face.equals(face)) {
					return;
				}
				known.add(new Face(day, face));
				CompoundTag tag = new CompoundTag();
				tag.putLong("a", who.getMostSignificantBits());
				tag.putLong("b", who.getLeastSignificantBits());
				tag.putInt("day", day);
				tag.put("face", face);
				Path file = this.folder.resolve("faces.dat");
				byte[] bytes = framed(tag);
				Files.write(file, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
				this.size += bytes.length;
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't keep a face", e);
			}
		});
	}

	private record Face(int day, CompoundTag face) {
	}

	/** Everybody's faces, in the order they had them; null until they're read. */
	private @Nullable Map<UUID, List<Face>> faces;

	private Map<UUID, List<Face>> faces() throws IOException {
		if (this.faces == null) {
			Map<UUID, List<Face>> all = new HashMap<>();
			for (CompoundTag tag : unframed(this.folder.resolve("faces.dat"))) {
				all.computeIfAbsent(new UUID(tag.getLongOr("a", 0L), tag.getLongOr("b", 0L)), id -> new ArrayList<>(1)).add(new Face(tag.getIntOr("day", 0), tag.getCompoundOrEmpty("face")));
			}
			this.faces = all;
		}
		return this.faces;
	}

	/** Where townspeople are, on {@code day}. */
	void folk(int day, Map<UUID, Step> steps) {
		this.append(this.folder.resolve("folk").resolve(Integer.toString(day)), out -> {
			for (Map.Entry<UUID, Step> one : steps.entrySet()) {
				out.writeLong(one.getKey().getMostSignificantBits());
				out.writeLong(one.getKey().getLeastSignificantBits());
				one.getValue().write(out);
			}
		});
	}

	/** Everybody who was about on a day: players, townspeople, and the faces those had. */
	record Cast(Map<UUID, List<Step>> players, Map<UUID, List<Step>> folk, Map<UUID, CompoundTag> faces) {
	}

	CompletableFuture<Cast> cast(int day) {
		return CompletableFuture.supplyAsync(() -> {
			Map<UUID, List<Step>> players = new HashMap<>(), folk = new HashMap<>();
			Map<UUID, CompoundTag> faces = new HashMap<>();
			try {
				Path walks = this.folder.resolve("walks").resolve(Integer.toString(day)), about = this.folder.resolve("folk").resolve(Integer.toString(day));
				if (Files.isDirectory(walks)) {
					try (Stream<Path> files = Files.list(walks)) {
						for (Path file : files.toList()) {
							List<Step> steps = steps(file);
							if (!steps.isEmpty()) {
								players.put(UUID.fromString(file.getFileName().toString()), steps);
							}
						}
					}
				}
				if (Files.isRegularFile(about)) {
					try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(about)))) {
						for (long left = Files.size(about) / (16 + Step.SIZE); left > 0; left--) {
							folk.computeIfAbsent(new UUID(in.readLong(), in.readLong()), id -> new ArrayList<>()).add(Step.read(in));
						}
					}
				}
				for (UUID who : folk.keySet()) {
					List<Face> known = this.faces().getOrDefault(who, List.of());
					for (Face face : known) {
						if (face.day <= day || !faces.containsKey(who)) {
							faces.put(who, face.face);
						}
					}
				}
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			return new Cast(players, folk, faces);
		}, this.thread);
	}

	/** Where {@code player} went on {@code day}, in order. */
	CompletableFuture<List<Step>> walk(int day, UUID player) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				return steps(this.folder.resolve("walks").resolve(Integer.toString(day)).resolve(player.toString()));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}, this.thread);
	}

	private static List<Step> steps(Path file) throws IOException {
		List<Step> steps = new ArrayList<>();
		if (Files.isRegularFile(file)) {
			try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
				for (long left = Files.size(file) / Step.SIZE; left > 0; left--) {
					steps.add(Step.read(in));
				}
			}
		}
		return steps;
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
				int key = key(place(chunk), section);
				Copy copy = copy(region, chunk, key, day);
				return copy == null ? null : read(region, key, copy, day);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}, this.thread);
	}

	/**
	 * Of the days before {@code until}, only those that {@code stay} are still wanted: what stood and who was about on none of them goes. A file at a
	 * time, so that whoever's asking for a day meanwhile is let in between.
	 */
	CompletableFuture<Void> thin(IntPredicate stay, int until) {
		CompletableFuture<Void> done = new CompletableFuture<>();
		this.thread.execute(() -> {
			try {
				List<Path> land;
				try (Stream<Path> files = Files.list(this.folder.resolve("land"))) {
					land = files.filter(file -> file.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.past")).toList();
				}
				for (String kind : new String[] {"walks", "folk"}) {
					if (Files.isDirectory(this.folder.resolve(kind))) {
						List<Path> days;
						try (Stream<Path> files = Files.list(this.folder.resolve(kind))) {
							days = files.filter(file -> file.getFileName().toString().matches("-?\\d{1,9}")).toList();
						}
						for (Path day : days) {
							int number = Integer.parseInt(day.getFileName().toString());
							if (number < until && !stay.test(number)) {
								this.drop(day);
							}
						}
					}
				}
				this.thin(land, 0, stay, until, done);
			} catch (IOException e) {
				done.completeExceptionally(e);
			}
		});
		return done;
	}

	/** One day's walks (files in a folder), or one day's townspeople (a file). */
	private void drop(Path day) throws IOException {
		List<Path> files = List.of(day);
		if (Files.isDirectory(day)) {
			try (Stream<Path> in = Files.list(day)) {
				files = in.toList();
			}
		}
		for (Path file : files) {
			this.size -= Files.size(file);
			Files.delete(file);
		}
		Files.deleteIfExists(day);
	}

	private void thin(List<Path> land, int next, IntPredicate stay, int until, CompletableFuture<Void> done) {
		if (next >= land.size()) {
			done.complete(null);
			return;
		}
		try {
			String[] name = land.get(next).getFileName().toString().split("\\.");
			this.thin(Integer.parseInt(name[1]), Integer.parseInt(name[2]), stay, until);
			this.thread.execute(() -> this.thin(land, next + 1, stay, until, done));
		} catch (IOException e) {
			done.completeExceptionally(e);
		} catch (java.util.concurrent.RejectedExecutionException e) {
			// (the server's stopping: the rest is thinned with the next)
			done.complete(null);
		}
	}

	/** One file of copies, written anew without those that no day that stays needs. */
	private void thin(int x, int z, IntPredicate stay, int until) throws IOException {
		Region region = this.region(ChunkPos.pack(x << 5, z << 5));
		List<Map.Entry<Integer, Copy>> kept = new ArrayList<>();
		int dropped = 0;
		for (var one : region.copies.int2ObjectEntrySet()) {
			List<Copy> copies = new ArrayList<>(one.getValue());
			// (of two for one day the first is right, and a sort keeps them in order)
			copies.sort(java.util.Comparator.comparingInt(Copy::through));
			int place = one.getIntKey() >> 16;
			long chunk = ChunkPos.pack((x << 5) + (place & 31), (z << 5) + (place >> 5 & 31));
			Map<Integer, Integer> last = new HashMap<>(2);
			for (Copy copy : copies) {
				Integer earlier = last.put(PastAges.land(chunk, copy.through), copy.through);
				int before = earlier == null ? Integer.MIN_VALUE : earlier;
				if (copy.through >= until && copy.through != before || copy.through != before && wanted(before, copy.through, stay)) {
					kept.add(Map.entry(one.getIntKey(), copy));
				} else {
					dropped++;
				}
			}
		}
		if (dropped == 0) {
			return;
		}
		Path file = this.folder.resolve("land").resolve("r." + x + "." + z + ".past"), fresh = file.resolveSibling(file.getFileName() + ".new");
		kept.sort(java.util.Comparator.comparingLong(one -> one.getValue().at));
		try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(fresh)))) {
			for (var one : kept) {
				Copy copy = one.getValue();
				byte[] bytes = new byte[HEAD + copy.length];
				region.file.seek(copy.at - HEAD);
				region.file.readFully(bytes);
				out.write(bytes);
			}
		}
		long was = region.end;
		this.regions.remove(ChunkPos.pack(x, z));
		shut(region);
		Files.move(fresh, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		this.size += Files.size(file) - was;
	}

	/** Whether any day after {@code before} up to {@code through} stays. */
	private static boolean wanted(int before, int through, IntPredicate stay) {
		// (no further back than a few: one in that many always does)
		for (int day = through; day > before && day > through - PastDays.THINNED; day--) {
			if (stay.test(day)) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable Copy copy(Region region, long chunk, int key, int day) {
		Copy best = null;
		// (of two for one day the first is right: a server started again in the middle of a day copies once more)
		for (Copy copy : region.copies.getOrDefault(key, List.of())) {
			// (nor does one count of another land)
			if (copy.through >= day && (best == null || copy.through < best.through) && PastAges.same(chunk, day, copy.through)) {
				best = copy;
			}
		}
		return best;
	}

	/** {@code copy} as it was on {@code day}, with what visitors have done to it. */
	private static PastSection read(Region region, int key, Copy copy, int day) throws IOException {
		byte[] bytes = new byte[copy.length];
		region.file.seek(copy.at);
		region.file.readFully(bytes);
		PastSection was = PastSection.read(bytes);
		List<Edit> edits = region.edits.getOrDefault(key, List.of()).stream().filter(edit -> edit.from <= day && day <= edit.until).toList();
		if (edits.isEmpty()) {
			return was;
		}
		List<CompoundTag> holders = new ArrayList<>(was.holders());
		for (Edit edit : edits) {
			BlockPos pos = edit.pos;
			was.blocks()[(pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15] = edit.now;
			holders.removeIf(tag -> tag.getIntOr("x", 0) == pos.getX() && tag.getIntOr("y", 0) == pos.getY() && tag.getIntOr("z", 0) == pos.getZ());
			if (edit.holder != null) {
				holders.add(edit.holder);
			}
		}
		return new PastSection(was.blocks(), holders);
	}

	/**
	 * {@code changes} were made to {@code section} of {@code chunk} on {@code day}. Each is so from then on, up to the first day that had something
	 * else there. Answers those that got through to {@code last}, the day before today, so today's land may have them too.
	 */
	CompletableFuture<List<Change>> change(long chunk, int section, int day, int last, List<Change> changes) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				Region region = this.region(chunk);
				int key = key(place(chunk), section);
				List<Change> left = new ArrayList<>(changes);
				List<Edit> edits = new ArrayList<>();
				Copy at = copy(region, chunk, key, day);
				while (at != null && at.through < last && !left.isEmpty()) {
					int until = at.through;
					Copy next = copy(region, chunk, key, until + 1);
					if (next != null) {
						PastSection then = read(region, key, next, until + 1);
						left.removeIf(change -> {
							BlockPos pos = change.pos;
							if (PastDays.weather(change.was, then.at(pos.getX(), pos.getY(), pos.getZ()))) {
								return false;
							}
							edits.add(new Edit(pos, day, until, change.now, change.holder));
							return true;
						});
					}
					at = next;
				}
				left.forEach(change -> edits.add(new Edit(change.pos, day, last, change.now, change.holder)));
				this.write(chunk, section, day, edits);
				region.edits.computeIfAbsent(key, k -> new ArrayList<>()).addAll(edits);
				return left;
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't change how {} stood on day {}", ChunkPos.unpack(chunk), day, e);
				return List.of();
			}
		}, this.thread);
	}

	private Path edits(long chunk) {
		return this.folder.resolve("land").resolve("r." + (ChunkPos.getX(chunk) >> 5) + "." + (ChunkPos.getZ(chunk) >> 5) + ".edits");
	}

	private void write(long chunk, int section, int day, List<Edit> edits) throws IOException {
		ListTag list = new ListTag();
		for (Edit edit : edits) {
			CompoundTag tag = new CompoundTag();
			tag.putLong("at", edit.pos.asLong());
			tag.putInt("until", edit.until);
			tag.put("now", NbtUtils.writeBlockState(edit.now));
			if (edit.holder != null) {
				tag.put("holder", edit.holder);
			}
			list.add(tag);
		}
		CompoundTag tag = new CompoundTag();
		tag.putInt("key", key(place(chunk), section));
		tag.putInt("from", day);
		tag.put("edits", list);
		byte[] bytes = framed(tag);
		Files.write(this.edits(chunk), bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		this.size += bytes.length;
	}

	/** {@code tag} packed, with its length before it, to go on the end of a file. */
	private static byte[] framed(CompoundTag tag) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		NbtIo.writeCompressed(tag, bytes);
		return java.nio.ByteBuffer.allocate(4 + bytes.size()).putInt(bytes.size()).put(bytes.toByteArray()).array();
	}

	/** Everything {@link #framed} in {@code file}; what a crash cut short at the end of it is taken off. */
	private static List<CompoundTag> unframed(Path file) throws IOException {
		List<CompoundTag> all = new ArrayList<>();
		if (!Files.isRegularFile(file)) {
			return all;
		}
		java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(Files.readAllBytes(file));
		int whole = 0;
		while (in.remaining() >= 4) {
			int length = in.getInt();
			if (length <= 0 || length > in.remaining()) {
				break;
			}
			byte[] bytes = new byte[length];
			in.get(bytes);
			whole = in.position();
			all.add(NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap()));
		}
		if (whole < in.capacity()) {
			try (RandomAccessFile torn = new RandomAccessFile(file.toFile(), "rw")) {
				torn.setLength(whole);
			}
		}
		return all;
	}

	private void readEdits(long chunk, Region region) throws IOException {
		for (CompoundTag tag : unframed(this.edits(chunk))) {
			List<Edit> edits = region.edits.computeIfAbsent(tag.getIntOr("key", 0), k -> new ArrayList<>());
			for (var one : tag.getListOrEmpty("edits")) {
				if (one instanceof CompoundTag edit) {
					edits.add(new Edit(BlockPos.of(edit.getLongOr("at", 0L)), tag.getIntOr("from", 0), edit.getIntOr("until", 0),
						NbtUtils.readBlockState(BuiltInRegistries.BLOCK, edit.getCompoundOrEmpty("now")), edit.getCompound("holder").orElse(null)));
				}
			}
		}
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
		this.readEdits(chunk, region);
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
