package com.jaymospowers.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.function.BooleanSupplier;

/**
 * Fetches a map too big to ride in a jar from its own CurseForge page (never re-hosted by us) the first time a world needs
 * it: the future's city ({@code LosPerrito}) and Solmere's homeland ({@code SolmereMap}). A zip someone left in the server or
 * world folder is used instead. Runs on the caller's own thread, never the server's.
 */
public final class MapDownload {
	/** A download with nothing coming for this long (ms) fails; the answer's headers must come within {@link #HEADERS_WAIT}. */
	static final long STALL_MS = 120_000L;
	static final Duration HEADERS_WAIT = Duration.ofMinutes(2);
	/** What our own downloads' names begin with (a zip someone left for us keeps its own name, and is never deleted). */
	private static final String OURS = "jaymospowers-";

	/** Told how far along it is: bytes so far, of how many. */
	public interface Progress {
		void at(long done, long total);
	}

	private MapDownload() {
	}

	/**
	 * The zip {@code fileName} ({@code fileSize} bytes): one left in either folder, or a fresh download from {@code url}, kept
	 * as a .part in {@code worldRoot} until it is whole. Stops with an exception once {@code cancelled} says so.
	 */
	public static Path fetch(String fileName, long fileSize, String url, Path serverDir, Path worldRoot, BooleanSupplier cancelled, Progress progress)
		throws IOException, InterruptedException {
		Path part = worldRoot.resolve(OURS + fileName + ".part");
		Path whole = worldRoot.resolve(OURS + fileName);
		for (Path candidate : new Path[] {serverDir.resolve(fileName), worldRoot.resolve(fileName), whole}) {
			if (Files.isRegularFile(candidate) && Files.size(candidate) == fileSize) {
				progress.at(fileSize, fileSize);
				return candidate;
			}
		}
		HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).connectTimeout(Duration.ofSeconds(30)).build();
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "JaymosPowers").timeout(HEADERS_WAIT).GET().build();
		HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
		if (response.statusCode() / 100 != 2) {
			throw new IOException("CurseForge answered " + response.statusCode());
		}
		long length = response.headers().firstValueAsLong("Content-Length").orElse(fileSize);
		long total = length > 0 ? length : fileSize;
		try (InputStream in = response.body(); var out = Files.newOutputStream(part)) {
			// (a watchdog closes the stream when nothing has come for STALL_MS, or the world is gone: the read then fails)
			long[] last = {System.currentTimeMillis()};
			boolean[] over = {false};
			Thread watchdog = new Thread(() -> {
				while (!over[0]) {
					try {
						Thread.sleep(5_000L);
					} catch (InterruptedException e) {
						return;
					}
					if (!over[0] && (cancelled.getAsBoolean() || System.currentTimeMillis() - last[0] > STALL_MS)) {
						try {
							in.close();
						} catch (IOException ignored) {
						}
						return;
					}
				}
			}, "Jaymo's Powers: map download watchdog");
			watchdog.setDaemon(true);
			watchdog.start();
			try {
				byte[] buffer = new byte[1 << 16];
				long done = 0;
				int n;
				while ((n = in.read(buffer)) > 0) {
					out.write(buffer, 0, n);
					done += n;
					progress.at(done, total);
					last[0] = System.currentTimeMillis();
				}
			} finally {
				over[0] = true;
				watchdog.interrupt();
			}
		}
		if (cancelled.getAsBoolean()) {
			throw new IOException("The world closed during the download");
		}
		if (Files.size(part) != fileSize) {
			throw new IOException("The download came out " + Files.size(part) + " bytes, not " + fileSize);
		}
		Files.move(part, whole, StandardCopyOption.REPLACE_EXISTING);
		return whole;
	}

	/** Deletes {@code zip} once it's unpacked, if it is our own download in {@code worldRoot}. */
	public static void tidy(Path zip, Path worldRoot) throws IOException {
		if (zip.startsWith(worldRoot) && zip.getFileName().toString().startsWith(OURS)) {
			Files.deleteIfExists(zip);
		}
	}
}
