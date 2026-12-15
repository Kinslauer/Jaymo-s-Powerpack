package com.jaymospowers.client.guide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Which pages of the power guide have been written in (Andy: "handwritten in like the place intros as the player discovers
 * them"): the first time you read an ability you've opened, its name and paragraph are written on letter by letter; after
 * that they stand written. Kept on this computer, one line per player and page, in {@code jaymospowers/guide/written.txt}.
 */
public final class GuideWritten {
	private static final Path FILE = FabricLoader.getInstance().getGameDir().resolve("jaymospowers").resolve("guide").resolve("written.txt");
	private static @org.jspecify.annotations.Nullable Set<String> written;

	private GuideWritten() {
	}

	private static String who() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player == null ? "nobody" : minecraft.player.getUUID().toString();
	}

	private static Set<String> all() {
		if (written == null) {
			written = new HashSet<>();
			try {
				if (Files.exists(FILE)) {
					written.addAll(Files.readAllLines(FILE, StandardCharsets.UTF_8));
				}
			} catch (IOException ignored) {
				// (a page not remembered is written in again; nothing worse)
			}
		}
		return written;
	}

	/** Whether {@code page} ({@link GuideBook.Entry#written}) has been written in for you. */
	public static boolean has(String page) {
		return page.isEmpty() || all().contains(who() + "|" + page);
	}

	/** Remembers {@code page} as written in. */
	public static void mark(String page) {
		if (page.isEmpty() || !all().add(who() + "|" + page)) {
			return;
		}
		try {
			Files.createDirectories(FILE.getParent());
			Files.write(FILE, all(), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
			// (see above)
		}
	}
}
