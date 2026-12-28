package com.jaymospowers.power.zfighter.perrito;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.MapDownload;
import com.jaymospowers.power.chrono.future.LosPerrito;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.solmere.SolmereRegions;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Los Perrito, the Maw's city, is Uospag's Los Perrito City (CC BY 4.0, {@link LosPerrito#PERRITO}): the map the future was built
 * from before Mosslorn. The server fetches it once from its own CurseForge page ({@link MapDownload}) when somebody nears the
 * Maw, ruins it ({@link PerritoRegions}) and lays it east of the broken world, beside the Lost Cities' ruins. Until it is there
 * that stretch is the Maw's own ground and ruins like the rest.
 * <p>If any of that stretch was made before the city was ready, the city waits for the next server start and is laid round what
 * is there: a chunk somebody's world already has is never written over.
 */
public final class PerritoMap {
	/** Says the city is laid, and where; the folder it waits in till it is; the map as it came. */
	static final String MARKER = "los_perrito_in_the_maw.txt", INCOMING = "los_perrito_incoming", RAW = "los_perrito_raw";
	/** A failed fetch is tried again after this long (ms), doubling each time, at most {@code RETRY_MAX} times (an op's command always tries). */
	private static final long RETRY_FIRST = 60_000L;
	private static final int RETRY_MAX = 5;
	/** How much of the way (percent) the download is; the rest is ruining it. */
	private static final int DOWNLOAD_SHARE = 50;

	public enum Stage { IDLE, DOWNLOADING, RUINING, WAITING_FOR_RESTART, READY, FAILED }

	/** Where the city lies in the Maw (chunks, both ends in it), and the corner of the square of it that Pangaea is given ({@link PerritoPlan#WINDOW} across). */
	public record Place(int minX, int minZ, int maxX, int maxZ, int cutX, int cutZ) {
		boolean covers(ChunkPos pos) {
			return pos.x() >= minX && pos.x() <= maxX && pos.z() >= minZ && pos.z() <= maxZ;
		}

		String line() {
			return "place " + minX + " " + minZ + " " + maxX + " " + maxZ + " " + cutX + " " + cutZ;
		}

		static @Nullable Place read(List<String> lines) {
			for (String line : lines) {
				String[] parts = line.trim().split(" ");
				if (parts.length == 7 && parts[0].equals("place")) {
					try {
						return new Place(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]),
							Integer.parseInt(parts[5]), Integer.parseInt(parts[6]));
					} catch (NumberFormatException e) {
						return null;
					}
				}
			}
			return null;
		}
	}

	private static volatile Stage stage = Stage.IDLE;
	/** Bumped at each server start and stop: a fetch left over from another world (singleplayer) writes nothing. */
	private static volatile int generation;
	private static volatile int attempts;
	private static volatile long retryAt;
	private static volatile int percent;
	private static volatile String failure = "";
	private static volatile @Nullable Place place;

	private PerritoMap() {
	}

	public static Stage stage() {
		return stage;
	}

	/** Where the city lies, or null while it isn't there. */
	public static @Nullable Place place() {
		return stage == Stage.READY ? place : null;
	}

	/** Whether the Maw's chunk {@code pos} is within the city's bounds. */
	public static boolean covers(ChunkPos pos) {
		Place at = place();
		return at != null && at.covers(pos);
	}

	/** How far along it is, 0-100. */
	public static int percent() {
		return percent;
	}

	public static String failure() {
		return failure;
	}

	private static Path folder(MinecraftServer server) {
		return DimensionType.getStorageFolder(ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), server.getWorldPath(LevelResource.ROOT).normalize());
	}

	// ---- the server's life ------------------------------------------------------------------------------------------

	/** On server start, before any world opens: a city made ready last time, waiting for this, is laid. */
	static void starting(MinecraftServer server) {
		Path folder = folder(server);
		if (!Files.isRegularFile(folder.resolve(INCOMING).resolve(MARKER))) {
			return;
		}
		try {
			lay(folder);
			JaymosPowers.LOGGER.info("Los Perrito is in place in the Maw");
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("Couldn't lay Los Perrito in the Maw", e);
		}
	}

	static void started(MinecraftServer server) {
		generation++;
		attempts = 0;
		retryAt = 0;
		percent = 0;
		failure = "";
		place = null;
		stage = Stage.IDLE;
		laid(folder(server));
	}

	static void stopped() {
		generation++;
		stage = Stage.IDLE;
		place = null;
	}

	/** Reads the marker, if the city is there. */
	private static void laid(Path folder) {
		Path marker = folder.resolve(MARKER);
		if (Files.isRegularFile(marker)) {
			try {
				place = Place.read(Files.readAllLines(marker));
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't read where Los Perrito lies", e);
			}
			percent = 100;
			stage = Stage.READY;
		}
	}

	// ---- fetching ---------------------------------------------------------------------------------------------------

	/** Starts fetching the city, unless that's under way, done, or a failed one waits to be tried again. {@code force}: at once after a failure. */
	public static synchronized void begin(MinecraftServer server, boolean force) {
		if (stage != Stage.IDLE && stage != Stage.FAILED) {
			return;
		}
		if (stage == Stage.FAILED && !force && (attempts >= RETRY_MAX || System.currentTimeMillis() < retryAt)) {
			return;
		}
		if (force) {
			attempts = 0;
		}
		int gen = generation;
		stage = Stage.DOWNLOADING;
		percent = 0;
		failure = "";
		Path folder = folder(server), worldRoot = server.getWorldPath(LevelResource.ROOT).normalize(), serverDir = server.getServerDirectory();
		LosPerrito.CityMap map = LosPerrito.PERRITO;
		Thread thread = new Thread(() -> {
			try {
				Path zip = MapDownload.fetch(map.fileName(), map.fileSize(), map.download(), serverDir, worldRoot, () -> gen != generation,
					(done, total) -> percent = (int)Math.min(DOWNLOAD_SHARE, done * DOWNLOAD_SHARE / Math.max(1L, total)));
				if (gen != generation) {
					return;
				}
				stage = Stage.RUINING;
				prepare(zip, folder, gen);
				if (gen != generation) {
					return;
				}
				server.execute(() -> {
					if (gen == generation) {
						finish(folder, zip, worldRoot);
					}
				});
			} catch (Throwable e) {
				if (gen == generation) {
					failed(e);
				}
			}
		}, "Jaymo's Powers: Los Perrito");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		thread.start();
	}

	private static void failed(Throwable e) {
		JaymosPowers.LOGGER.error("Couldn't fetch Los Perrito", e);
		failure = String.valueOf(e.getMessage());
		attempts++;
		retryAt = System.currentTimeMillis() + (RETRY_FIRST << Math.min(attempts - 1, 10));
		stage = Stage.FAILED;
	}

	/** The zip's region files taken out, ruined and moved to their place, into {@link #INCOMING}. */
	private static void prepare(Path zip, Path folder, int gen) throws IOException {
		Path raw = folder.resolve(RAW), incoming = folder.resolve(INCOMING);
		delete(raw);
		delete(incoming);
		Files.createDirectories(raw);
		int files = 0;
		try (ZipFile file = new ZipFile(zip.toFile())) {
			for (Enumeration<? extends ZipEntry> e = file.entries(); e.hasMoreElements(); ) {
				ZipEntry entry = e.nextElement();
				String name = regionFile(entry.getName());
				if (name == null || entry.isDirectory() || entry.getSize() == 0) {
					continue;
				}
				if (gen != generation) {
					throw new IOException("The world closed while the map was being unpacked");
				}
				try (InputStream in = file.getInputStream(entry)) {
					Files.copy(in, raw.resolve(name), StandardCopyOption.REPLACE_EXISTING);
				}
				files++;
			}
		}
		if (files == 0) {
			throw new IOException("No region files in " + zip.getFileName());
		}
		int steps = files * 3;
		int[] step = {0};
		PerritoPlan.Plan plan = PerritoRegions.survey(raw, () -> gen != generation, () -> percent = DOWNLOAD_SHARE + (100 - DOWNLOAD_SHARE) * ++step[0] / steps);
		PerritoRegions.Tally tally = PerritoRegions.rewrite(raw, incoming.resolve("region"), plan, () -> gen != generation, () -> {
			step[0] += 2;
			percent = DOWNLOAD_SHARE + (100 - DOWNLOAD_SHARE) * step[0] / steps;
		});
		Place at = new Place(plan.minX(), plan.minZ(), plan.maxX(), plan.maxZ(), plan.windowX(), plan.windowZ());
		Files.writeString(incoming.resolve(MARKER), "Los Perrito City by Uospag, " + LosPerrito.PERRITO.creditUrl() + " (CC BY 4.0), ruined by Jaymo's Powers\n"
			+ at.line() + "\n" + tally + "\n");
		delete(raw);
		JaymosPowers.LOGGER.info("Los Perrito is made ready for the Maw: {}, {}", at, tally);
	}

	/** {@code <the map's folder>/region/r.x.z.mca} gives the file's own name; anything else (its other worlds, entities, map arts) null. */
	static @Nullable String regionFile(String entry) {
		String[] path = entry.split("/");
		return path.length == 3 && path[1].equals("region") && path[2].matches("r\\.-?\\d+\\.-?\\d+\\.mca") ? path[2] : null;
	}

	/** On the server thread: laid at once if none of its ground was ever made, or left for the next start. */
	private static void finish(Path folder, Path zip, Path worldRoot) {
		try {
			MapDownload.tidy(zip, worldRoot);
			boolean made = false;
			for (Path file : SolmereRegions.files(folder.resolve(INCOMING).resolve("region"))) {
				// (the game makes a region's file the first time it so much as looks for a chunk there)
				made |= Files.exists(folder.resolve("region").resolve(file.getFileName()));
			}
			if (made) {
				stage = Stage.WAITING_FOR_RESTART;
				JaymosPowers.LOGGER.info("Some of the ground Los Perrito lies on was made before it came; it is laid round that at the next server start");
			} else {
				lay(folder);
				laid(folder);
				JaymosPowers.LOGGER.info("Los Perrito is in place in the Maw");
			}
		} catch (IOException e) {
			failed(e);
		}
	}

	/** {@link #INCOMING}'s files into the Maw's folder, never over a finished chunk; the marker last, so a laying cut short is done again. */
	static void lay(Path folder) throws IOException {
		Path incoming = folder.resolve(INCOMING), to = folder.resolve("region");
		Files.createDirectories(to);
		RegionStorageInfo info = new RegionStorageInfo("los_perrito", ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), "chunk");
		for (Path file : SolmereRegions.files(incoming.resolve("region"))) {
			Path target = to.resolve(file.getFileName());
			if (!Files.exists(target) || Files.size(target) == 0) {
				Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
				continue;
			}
			Set<Long> there = new HashSet<>();
			SolmereRegions.each(info, target, () -> false, (pos, in) -> {
				if (finished(in)) {
					there.add(PerritoPlan.key(pos.x(), pos.z()));
				}
			});
			try (RegionFile region = SolmereRegions.open(info, target)) {
				SolmereRegions.each(info, file, () -> false, (pos, in) -> {
					if (!there.contains(PerritoPlan.key(pos.x(), pos.z()))) {
						SolmereRegions.write(region, pos, NbtIo.read(in));
					}
				});
			}
			Files.delete(file);
		}
		Files.move(incoming.resolve(MARKER), folder.resolve(MARKER), StandardCopyOption.REPLACE_EXISTING);
		delete(incoming);
	}

	private static boolean finished(DataInputStream in) throws IOException {
		CollectFields status = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
		NbtIo.parse(in, status, NbtAccounter.unlimitedHeap());
		return status.getResult() instanceof CompoundTag tag && PerritoRegions.full(tag);
	}

	/** Deletes one of our own folders and all in it, if it's there. */
	private static void delete(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (var files = Files.walk(dir)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(file);
			}
		}
	}
}
