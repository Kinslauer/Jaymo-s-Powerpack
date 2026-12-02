package com.jaymospowers.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Distant Horizons (in the pack since 2026-12-01, build.gradle) prints a block of orange chat on joining a world: "Alex's
 * Cave detected", "WWOO detected", "Chunky detected" and "G1 Garbage collector detected". Andy, 2026-12-02, on a screenshot
 * of it: "lots of issues". None of them is a fault in the pack:
 * <ul>
 * <li>Alex's Caves: its cave biomes' own sky and fog can hide far terrain while you stand in them; they are underground,
 * where there is no far terrain to see.</li>
 * <li>WWOO: far terrain Distant Horizons generates itself (single player) can show faint grid lines between sections. On
 * a server it only keeps land players have seen, so nothing to fix there.</li>
 * <li>Chunky: only while a Chunky pre-generation runs, far terrain can lag behind and show holes until it catches up.</li>
 * <li>G1: Java's default garbage collector can stutter now and then; ZGC (a launcher setting, -XX:+UseZGC) is smoother.
 * That is the player's launcher, not the pack.</li>
 * </ul>
 * Once per install, before Distant Horizons reads its config, this turns off its chat warnings (the {@code show...}
 * switches in {@code [common.logging.warning]} of config/DistantHorizons.toml); the log copies of the warnings stay on.
 * After that the player's own choices in its settings are never touched. Delete the marker file to apply it again.
 */
public final class DistantHorizonsQuiet implements PreLaunchEntrypoint {
	/** Bump to apply again. */
	private static final String MARKER = "jaymospowers-distant-horizons-quiet-v1";
	private static final String FILE = "DistantHorizons.toml";
	private static final String SECTION = "common.logging.warning";
	/** Its chat warnings (each one's log copy is a separate {@code log...} key, left on). */
	private static final String[] OFF = {"showModCompatibilityWarningsOnStartup", "showGarbageCollectorWarning",
		"showLowMemoryWarningOnStartup", "showHighVanillaRenderDistanceWarning", "showPoolInsufficientMemoryWarning",
		"showSlowWorldGenSettingWarnings", "showUpdateQueueOverloadedChatWarning", "showExplicitGcDisabledWarning",
		"showReplayWarningOnStartup"};

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("distanthorizons") || loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		Path config = loader.getConfigDir().resolve(FILE);
		try {
			if (Files.exists(config)) {
				Files.writeString(config, quiet(Files.readString(config)));
				Files.writeString(marker, "Jaymo's Powers switched off Distant Horizons' chat warnings (mod compatibility, garbage "
					+ "collector, memory, render distance). Its log still has them. Delete this file to do it again.\n");
			} else {
				// A new install: Distant Horizons fills in every key we leave out. No marker yet, so if it starts the file
				// afresh instead, the next launch switches them off in the file it wrote.
				StringBuilder fresh = new StringBuilder("[" + SECTION + "]\n");
				for (String key : OFF) {
					fresh.append('\t').append(key).append(" = false\n");
				}
				Files.createDirectories(config.getParent());
				Files.writeString(config, fresh);
			}
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't quiet Distant Horizons' chat warnings in {}", config, e);
		}
	}

	/** The config text with each of {@link #OFF} set to false, every other line as it was. */
	static String quiet(String toml) {
		String out = toml;
		for (String key : OFF) {
			Matcher m = Pattern.compile("(?m)^([ \\t]*" + Pattern.quote(key) + "[ \\t]*=[ \\t]*)true[ \\t]*$").matcher(out);
			out = m.replaceAll("$1false");
		}
		return out;
	}
}
