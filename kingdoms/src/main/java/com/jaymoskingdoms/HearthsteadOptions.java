package com.jaymoskingdoms;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import org.jspecify.annotations.Nullable;

/**
 * Hearthstead's options ({@code config/hearthstead.properties}), read once and kept. Hearthstead reads the file from disk
 * every time it asks for an option, and its village life asks every tick (a spark profile of the Deck with nobody on
 * put it among the biggest costs of a tick). The file is read again at most every {@link #FRESH_NANOS}, so an edit
 * still takes effect within a few seconds. Gives back exactly what Hearthstead's own reading would have.
 */
public final class HearthsteadOptions {
	private static final long FRESH_NANOS = 5_000_000_000L;
	private static volatile @Nullable Properties props;
	private static volatile long readAt;
	private static volatile boolean read;

	private HearthsteadOptions() {
	}

	/** The option's trimmed value, or null if the file or the option is missing (or the file can't be read). */
	public static @Nullable String get(String key) {
		long now = System.nanoTime();
		if (!read || now - readAt > FRESH_NANOS) {
			load(now);
		}
		Properties p = props;
		if (p == null) {
			return null;
		}
		String v = p.getProperty(key);
		return v == null ? null : v.trim();
	}

	private static synchronized void load(long now) {
		if (read && now - readAt <= FRESH_NANOS) {
			return;
		}
		Path file = Paths.get("config", "hearthstead.properties");
		Properties p = null;
		if (Files.exists(file)) {
			Properties loaded = new Properties();
			try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				loaded.load(in);
				p = loaded;
			} catch (IOException e) {
				p = null;
			}
		}
		props = p;
		readAt = now;
		read = true;
	}
}
