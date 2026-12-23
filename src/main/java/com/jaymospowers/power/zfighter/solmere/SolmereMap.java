package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.MapDownload;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Solmere's homeland is Silveran666's Fantasy Universe City ({@link #PAGE}), used with the author's permission (2026-12-23):
 * fetched once from its own CurseForge page, credited with a link, never re-hosted and never sold. At a hundred megabytes it
 * can't ride in the jar, so the server fetches it ({@link MapDownload}) the first time anyone is out in deep space, makes it
 * fit ({@link SolmereRegions}) and lays it in the {@link Solmere#LEVEL} dimension's folder. Nobody comes down on Solmere until
 * it is there ({@link #ready}); the sea and the wild islands round it are our own ground.
 * <p>Should any of Solmere's ground have been made before the map was ready (an operator went there), what was made is put
 * aside and the map laid at the next server start, before the dimension opens.
 */
public final class SolmereMap {
	public static final String PAGE = "https://www.curseforge.com/minecraft/worlds/fantasy-universe-megaisland";
	static final String FILE_NAME = "Fantasy Universe 1.21.4.zip", URL = "https://www.curseforge.com/api/v1/mods/1330259/files/7375314/download";
	static final long FILE_SIZE = 104_327_327L;
	/** Says the homeland is laid; the folder a made-ready map waits in till it is; the parts of a world we take. */
	static final String MARKER = "fantasy_universe.txt", INCOMING = "solmere_incoming", RAW = "solmere_raw";
	/** In {@link #INCOMING}: the laying has begun, so a next try goes on with it; and where ground made before the map came is put. */
	static final String LAYING = "laying", ASIDE = "made_before_the_map_";
	private static final String[] PARTS = {"region", "entities"};
	/** A failed fetch is tried again after this long (ms), doubling each time, at most {@code RETRY_MAX} times (an op's command always tries). */
	static final long RETRY_FIRST = 60_000L;
	static final int RETRY_MAX = 5;
	/** How much of the way (percent) the download is; the rest is making it fit. */
	static final int DOWNLOAD_SHARE = 60;

	public enum Stage { IDLE, DOWNLOADING, UNPACKING, WAITING_FOR_RESTART, READY, FAILED }

	private static volatile Stage stage = Stage.IDLE;
	/** Bumped at each server start and stop: a fetch left over from another world (singleplayer) writes nothing. */
	private static volatile int generation;
	private static volatile int attempts;
	private static volatile long retryAt;
	private static volatile int percent;
	private static volatile String failure = "";

	private SolmereMap() {
	}

	public static Stage stage() {
		return stage;
	}

	public static boolean ready() {
		return stage == Stage.READY;
	}

	/** How far along it is, 0-100. */
	public static int percent() {
		return percent;
	}

	public static String failure() {
		return failure;
	}

	/** The fetch failed and won't be tried again by itself. */
	public static boolean gaveUp() {
		return stage == Stage.FAILED && attempts >= RETRY_MAX;
	}

	static Path folder(MinecraftServer server) {
		return DimensionType.getStorageFolder(Solmere.LEVEL, server.getWorldPath(LevelResource.ROOT).normalize());
	}

	// ---- the server's life ------------------------------------------------------------------------------------------

	/** On server start, before any world opens: a map made ready last time, waiting for this, is laid. */
	static void starting(MinecraftServer server) {
		Path folder = folder(server), incoming = folder.resolve(INCOMING);
		if (!Files.isRegularFile(incoming.resolve(MARKER))) {
			return;
		}
		try {
			if (!Files.exists(incoming.resolve(LAYING))) {
				Path aside = folder.resolve(ASIDE + System.currentTimeMillis());
				for (String part : new String[] {"region", "entities", "poi"}) {
					if (Files.isDirectory(folder.resolve(part))) {
						Files.createDirectories(aside);
						Files.move(folder.resolve(part), aside.resolve(part));
					}
				}
			}
			lay(folder);
			JaymosPowers.LOGGER.info("Solmere's homeland is in place");
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("Couldn't lay Solmere's homeland", e);
		}
	}

	static void started(MinecraftServer server) {
		generation++;
		attempts = 0;
		retryAt = 0;
		percent = 0;
		failure = "";
		stage = Files.isRegularFile(folder(server).resolve(MARKER)) ? Stage.READY : Stage.IDLE;
	}

	static void stopped() {
		generation++;
		stage = Stage.IDLE;
	}

	// ---- fetching ---------------------------------------------------------------------------------------------------

	/** Starts fetching the homeland, unless that's under way, done, or a failed one waits to be tried again. {@code force}: at once after a failure. */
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
		Thread thread = new Thread(() -> {
			try {
				Path zip = MapDownload.fetch(FILE_NAME, FILE_SIZE, URL, serverDir, worldRoot, () -> gen != generation,
					(done, total) -> percent = (int)Math.min(DOWNLOAD_SHARE, done * DOWNLOAD_SHARE / Math.max(1L, total)));
				if (gen != generation) {
					return;
				}
				stage = Stage.UNPACKING;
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
				if (gen != generation) {
					return;
				}
				failed(e);
			}
		}, "Jaymo's Powers: Solmere's homeland");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		thread.start();
	}

	private static void failed(Throwable e) {
		JaymosPowers.LOGGER.error("Couldn't fetch Solmere's homeland", e);
		failure = String.valueOf(e.getMessage());
		attempts++;
		retryAt = System.currentTimeMillis() + (RETRY_FIRST << Math.min(attempts - 1, 10));
		stage = Stage.FAILED;
	}

	/** The zip's region and entity files taken out and made fit, into {@link #INCOMING}. */
	private static void prepare(Path zip, Path folder, int gen) throws IOException {
		Path raw = folder.resolve(RAW), incoming = folder.resolve(INCOMING);
		delete(raw);
		delete(incoming);
		int files = 0;
		try (ZipFile file = new ZipFile(zip.toFile())) {
			for (Enumeration<? extends ZipEntry> e = file.entries(); e.hasMoreElements(); ) {
				ZipEntry entry = e.nextElement();
				Path target = target(raw, entry);
				if (target == null) {
					continue;
				}
				Files.createDirectories(target.getParent());
				try (InputStream in = file.getInputStream(entry)) {
					Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
				}
				files += target.getParent().endsWith("region") ? 2 : 1;
			}
		}
		if (files == 0) {
			throw new IOException("No region files in " + zip.getFileName());
		}
		int steps = files;
		int[] step = {0};
		SolmereRegions.Tally tally = SolmereRegions.rewrite(raw, incoming, () -> gen != generation,
			() -> percent = DOWNLOAD_SHARE + (100 - DOWNLOAD_SHARE) * ++step[0] / steps);
		Files.writeString(incoming.resolve(MARKER), "Fantasy Universe City by Silveran666, " + PAGE + "\n" + tally + "\n");
		delete(raw);
		JaymosPowers.LOGGER.info("Solmere's homeland is made ready: {}", tally);
	}

	/** Where a zip entry goes: {@code <the map's folder>/region/r.x.z.mca} and entities only (not the map's own Nether or End). Null: left. */
	static @Nullable Path target(Path raw, ZipEntry entry) {
		String[] path = entry.getName().split("/");
		if (entry.isDirectory() || entry.getSize() == 0 || path.length != 3 || !path[2].matches("r\\.-?\\d+\\.-?\\d+\\.mca")) {
			return null;
		}
		for (String part : PARTS) {
			if (path[1].equals(part)) {
				return raw.resolve(part).resolve(path[2]);
			}
		}
		return null;
	}

	/** On the server thread: laid at once if none of Solmere's ground was ever made, or left for the next start. */
	private static void finish(Path folder, Path zip, Path worldRoot) {
		try {
			MapDownload.tidy(zip, worldRoot);
			if (untouched(folder.resolve("region")) && untouched(folder.resolve("entities"))) {
				lay(folder);
				percent = 100;
				stage = Stage.READY;
				JaymosPowers.LOGGER.info("Solmere's homeland is in place");
			} else {
				stage = Stage.WAITING_FOR_RESTART;
				JaymosPowers.LOGGER.warn("Some of Solmere was made before its homeland came; the homeland is laid at the next server start");
			}
		} catch (IOException e) {
			failed(e);
		}
	}

	private static boolean untouched(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) {
			return true;
		}
		try (var list = Files.list(dir)) {
			return list.findAny().isEmpty();
		}
	}

	/** Moves {@link #INCOMING}'s files into the dimension's folder; the marker last, so a move cut short is done again. */
	private static void lay(Path folder) throws IOException {
		Path incoming = folder.resolve(INCOMING);
		Files.writeString(incoming.resolve(LAYING), "");
		for (String part : PARTS) {
			Path from = incoming.resolve(part), to = folder.resolve(part);
			Files.createDirectories(to);
			if (!Files.isDirectory(from)) {
				continue;
			}
			try (var list = Files.list(from)) {
				for (Path file : list.toList()) {
					Files.move(file, to.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
		Files.move(incoming.resolve(MARKER), folder.resolve(MARKER), StandardCopyOption.REPLACE_EXISTING);
		delete(incoming);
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
