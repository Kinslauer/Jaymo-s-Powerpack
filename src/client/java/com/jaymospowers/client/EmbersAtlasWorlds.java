package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.EmbersAtlasRules;
import com.jaymospowers.compat.WorldStamp;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Properties;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * A server's new world starts with a blank Ember's Atlas map (Andy, 2026-12-23, after the map showed the last Deck world's
 * land and village over today's ocean: "The map starts blank, the old world's map is deleted").
 * <p>
 * Ember's Atlas keeps one map folder per server address ({@code embersatlas/<address>}, the address with anything but
 * letters, digits, {@code . - _} written as {@code _}), whatever world the server is running. The server sends its world's
 * stamp ({@link WorldStamp}) while the player joins, before the map opens; the stamp seen last for each server is kept in
 * {@code config/jaymospowers/embersatlas-worlds.properties}. A different stamp deletes that server's map folder, so Ember's
 * Atlas starts it afresh. The first stamp seen for a server only is noted: the map there is kept as it is (Andy: "Kept as
 * it is; only later worlds start blank"). Singleplayer worlds already get a map each from Ember's Atlas.
 */
public final class EmbersAtlasWorlds {
	static final String FILE = "embersatlas-worlds.properties";

	private EmbersAtlasWorlds() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(EmbersAtlasRules.MOD)) {
			return;
		}
		ClientConfigurationNetworking.registerGlobalReceiver(WorldStamp.Stamp.TYPE, (payload, context) -> joined(context.client(), payload.stamp()));
	}

	/** On the way into a server whose world is {@code stamp}: a different world than last time blanks its map. */
	static void joined(Minecraft minecraft, String stamp) {
		ServerData server = minecraft.getCurrentServer();
		if (minecraft.hasSingleplayerServer() || server == null || server.isRealm() || stamp.isEmpty()) {
			return;
		}
		String folder = folderName(server.ip);
		Path record = FabricLoader.getInstance().getConfigDir().resolve(JaymosPowers.MOD_ID).resolve(FILE);
		Properties seen = new Properties();
		try {
			if (Files.exists(record)) {
				try (Reader in = Files.newBufferedReader(record, StandardCharsets.UTF_8)) {
					seen.load(in);
				}
			}
			String last = seen.getProperty(folder);
			if (stamp.equals(last)) {
				return;
			}
			if (last != null) {
				Path map = minecraft.gameDirectory.toPath().resolve(EmbersAtlasRules.MOD).resolve(folder);
				if (Files.isDirectory(map)) {
					delete(map);
					JaymosPowers.LOGGER.info("{} is on a new world ({}, was {}): its Ember's Atlas map was deleted to start afresh", server.ip, stamp, last);
				}
			}
			seen.setProperty(folder, stamp);
			Files.createDirectories(record.getParent());
			try (Writer out = Files.newBufferedWriter(record, StandardCharsets.UTF_8)) {
				seen.store(out, "The world each server was on when last joined (Jaymo's Powers: a new one blanks its Ember's Atlas map)");
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't check {}'s world for its Ember's Atlas map", server.ip, e);
		}
	}

	/** The folder Ember's Atlas keeps a server's map in: its address, with anything but letters, digits and . - _ as _. */
	static String folderName(String address) {
		StringBuilder out = new StringBuilder(address.length());
		for (int i = 0; i < address.length(); i++) {
			char c = address.charAt(i);
			boolean kept = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '-' || c == '_';
			out.append(kept ? c : '_');
		}
		return out.isEmpty() ? "_" : out.toString();
	}

	private static void delete(Path dir) throws IOException {
		try (Stream<Path> all = Files.walk(dir)) {
			for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(p);
			}
		}
	}
}
