package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Two other mods' sound settings, set once per install so a sound starting doesn't hitch the game. Andy's spark profile
 * of all threads on 2026-12-07 (kes8vUC0Pm) showed why SoundStall kept firing:
 * <ul>
 * <li>Sound Physics Remastered works out each new sound's echo on the sound thread by casting rays round it (32, each
 * bouncing 4 times). While that work queues up, the game's own request for a sound's channel waits behind it: in one
 * minute the game waited 1.9 seconds. Its own config says to lower the ray count for lag spikes when sounds play: here
 * 16 rays and 2 bounces, about a quarter of the work; the echoes are a little less exact.</li>
 * <li>ModernFix's "dynamic sounds" swaps the game's sound cache (which keeps every sound it has loaded) for one that
 * throws out sounds not played for a while, and throws them out on the game's thread, where freeing each one waits
 * on the sound system: 1.76 seconds in that same minute. Off, sounds stay loaded as they would without ModernFix.
 * ModernFix reads its file before any preLaunch runs, so that half takes effect from the next start.</li>
 * </ul>
 * Only these keys are written; the rest of each file, and the player's later changes in either mod's settings, are left
 * alone. Writing their config files changes no file of either mod.
 */
public final class SoundPreset implements PreLaunchEntrypoint {
	/** Bump to apply the preset again. */
	private static final String MARKER = "jaymospowers-sound-lag-v1";
	private static final String SOUND_PHYSICS = "sound_physics_remastered", MODERNFIX = "modernfix";
	private static final Map<String, String> SOUND_PHYSICS_KEYS = Map.of(
		"environment_evaluation_ray_count", "16",
		"environment_evaluation_ray_bounces", "2");
	private static final String DYNAMIC_SOUNDS = "mixin.perf.dynamic_sounds";

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path dir = loader.getConfigDir();
		Path marker = dir.resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		try {
			if (loader.isModLoaded(SOUND_PHYSICS)) {
				Path file = dir.resolve(SOUND_PHYSICS).resolve("soundphysics.properties");
				List<String> lines = read(file);
				for (Map.Entry<String, String> key : SOUND_PHYSICS_KEYS.entrySet()) {
					set(lines, key.getKey(), key.getValue());
				}
				write(file, lines);
			}
			if (loader.isModLoaded(MODERNFIX)) {
				// its file lists every option in comments; an override is a plain "key=value" line, best at the bottom
				Path file = dir.resolve("modernfix-mixins.properties");
				List<String> lines = read(file);
				lines.removeIf(line -> isKey(line, DYNAMIC_SOUNDS));
				lines.add(DYNAMIC_SOUNDS + "=false");
				write(file, lines);
			}
			Files.writeString(marker, "Jaymo's Powers set Sound Physics Remastered to 16 rays and 2 bounces, and turned off "
				+ "ModernFix's dynamic sounds (for lag when sounds play). Delete this file to do it again.\n");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't set up the sound mods' settings", e);
		}
	}

	private static List<String> read(Path file) throws IOException {
		return Files.exists(file) ? new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8)) : new ArrayList<>();
	}

	private static void write(Path file, List<String> lines) throws IOException {
		Files.createDirectories(file.getParent());
		Files.write(file, lines, StandardCharsets.UTF_8);
	}

	/** Sets {@code key} where it is, or adds it at the end; a file not made yet is filled in by the mod round it. */
	private static void set(List<String> lines, String key, String value) {
		for (int i = 0; i < lines.size(); i++) {
			if (isKey(lines.get(i), key)) {
				lines.set(i, key + "=" + value);
				return;
			}
		}
		lines.add(key + "=" + value);
	}

	private static boolean isKey(String line, String key) {
		String trimmed = line.strip();
		return trimmed.startsWith(key) && trimmed.substring(key.length()).stripLeading().startsWith("=");
	}
}
