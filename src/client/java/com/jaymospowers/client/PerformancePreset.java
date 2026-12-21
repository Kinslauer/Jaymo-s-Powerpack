package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Other mods' settings from Andy's optimization picks (2026-12-18 and 2026-12-19), measured in his Prism logs (Jaymo's stall watch,
 * Dec 12 to 18), each set once per install:
 * <ul>
 * <li><b>Particle Core</b> ticks particles on spare threads. Make Bubbles Pop and Subtle Effects spawn new particles from
 * inside a particle's tick; on a spare thread that touches the game's random, C2ME reports "ThreadLocalRandom accessed
 * from a different thread" (56 times in one session), and Particle Core then switches its own off-thread ticking off for
 * the rest of the session. Off from the start here ({@code asynchronousTicking = false}); its culling, the part that
 * saves the most, stays on, so nothing changes on screen.</li>
 * <li><b>ModernFix</b>: its copy of the biome temperature change is switched off: Lithium makes the same change first,
 * so ModernFix's copy was skipped with a warning at every start. Its "dynamic entity renderers" is kept off (Andy
 * 2026-12-20, "cosmetics arent working"): it builds each mob's renderer the first time that mob is drawn, outside the
 * game's renderer setup, so Fabric's render layer event never fires for them, and no mod's layers went on any mob
 * (Kingdoms' heritage looks, tails, raised faces and rank crests on MCA's villagers and the life story's figure among
 * them). It saved about 24 seconds at start. ModernFix reads its file before any preLaunch runs, so a change here counts
 * from the next start.</li>
 * <li><b>Distant Horizons</b> worker threads from 8 to 4 (only lowered, never raised): it shares the CPU with the game
 * and C2ME, and its threads were part of the freeze on leaving a world.</li>
 * <li><b>Soft Imprints</b> (Andy's pick, 2026-12-19, spark profile Z6TOyWNoRh): in first person it draws the player's
 * whole body a second time to find where the feet touch (3.6% of the main thread), and it followed every mob out to 257
 * blocks, its maximum. Now mobs within {@value #IMPRINT_RANGE} blocks, at most {@value #IMPRINT_MOBS} of them, and the
 * body snapshot every {@value #IMPRINT_SNAPSHOT} frames instead of 12. Only lowered, never raised.</li>
 * </ul>
 * Only these keys are written; the rest of each file, and the player's later changes in each mod's settings, are left
 * alone. A mod whose file doesn't exist yet (a new install) is done on a later start, once the mod has written it:
 * each mod is marked done on its own in the marker file. Delete the marker to apply them all again.
 */
public final class PerformancePreset implements PreLaunchEntrypoint {
	/** Bump to apply again. Holds one line per mod already done. */
	private static final String MARKER = "jaymospowers-performance-v1";
	/**
	 * ModernFix's line in the marker. (Andy 2026-12-20) "modernfix-2": the first preset turned dynamic entity renderers on,
	 * so every install that has only "modernfix" is set again, with them off.
	 */
	private static final String MODERNFIX = "modernfix", MODERNFIX_DONE = "modernfix-2", PARTICLE_CORE = "particle_core", DISTANT_HORIZONS = "distanthorizons",
		SOFT_IMPRINTS = "softimprints";
	private static final String DYNAMIC_ENTITY_RENDERERS = "mixin.perf.dynamic_entity_renderers";
	private static final String TEMPERATURE_COPY = "mixin.perf.remove_biome_temperature_cache";
	/** Distant Horizons' worker threads are lowered to this when set higher. */
	static final int DH_THREADS = 4;
	/** Soft Imprints: blocks out to which mobs are tracked, how many, and every how many frames the body is snapshot. */
	static final int IMPRINT_RANGE = 48, IMPRINT_MOBS = 24, IMPRINT_SNAPSHOT = 20;

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path dir = loader.getConfigDir();
		Path marker = dir.resolve(MARKER);
		try {
			List<String> done = read(marker);
			// (the note at its top is written again below)
			done.removeIf(line -> line.startsWith("#"));
			List<String> was = List.copyOf(done);
			if (loader.isModLoaded(MODERNFIX) && !done.contains(MODERNFIX_DONE)) {
				// its file lists every option in comments; an override is a plain "key=value" line, best at the bottom.
				// ModernFix itself starts the file if it's missing, so this one never waits.
				Path file = dir.resolve("modernfix-mixins.properties");
				List<String> lines = read(file);
				lines.removeIf(line -> isKey(line, DYNAMIC_ENTITY_RENDERERS) || isKey(line, TEMPERATURE_COPY));
				lines.add(DYNAMIC_ENTITY_RENDERERS + "=false");
				lines.add(TEMPERATURE_COPY + "=false");
				write(file, lines);
				done.remove(MODERNFIX);
				done.add(MODERNFIX_DONE);
			}
			if (loader.isModLoaded(PARTICLE_CORE) && !done.contains(PARTICLE_CORE)) {
				Path file = dir.resolve("particle_core_config.toml");
				if (Files.exists(file)) {
					Files.writeString(file, particleCore(Files.readString(file)));
					done.add(PARTICLE_CORE);
				}
			}
			if (loader.isModLoaded(DISTANT_HORIZONS) && !done.contains(DISTANT_HORIZONS)) {
				Path file = dir.resolve("DistantHorizons.toml");
				if (Files.exists(file) && Files.readString(file).contains("numberOfThreads")) {
					Files.writeString(file, distantHorizons(Files.readString(file)));
					done.add(DISTANT_HORIZONS);
				}
			}
			if (loader.isModLoaded(SOFT_IMPRINTS) && !done.contains(SOFT_IMPRINTS)) {
				Path file = dir.resolve("softimprints").resolve("softimprints-client.toml");
				if (Files.exists(file) && Files.readString(file).contains("entities_track_range")) {
					Files.writeString(file, softImprints(Files.readString(file)));
					done.add(SOFT_IMPRINTS);
				}
			}
			if (!done.equals(was)) {
				List<String> out = new ArrayList<>(List.of("# Jaymo's Powers set these mods' performance settings once (ModernFix: mob "
					+ "renderers built at start so every mod's layers go on them, its temperature copy off; Particle Core: off-thread ticking off; Distant "
					+ "Horizons: at most " + DH_THREADS + " worker threads; Soft Imprints: mobs within " + IMPRINT_RANGE + " blocks, at most "
					+ IMPRINT_MOBS + ", body snapshot every " + IMPRINT_SNAPSHOT + " frames). Delete this file to do it again."));
				out.addAll(done);
				write(marker, out);
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't set up the performance settings of ModernFix, Particle Core, Distant Horizons or Soft Imprints", e);
		}
	}

	/** The Particle Core config with off-thread ticking off, every other line as it was. */
	static String particleCore(String toml) {
		return Pattern.compile("(?m)^([ \\t]*asynchronousTicking[ \\t]*=[ \\t]*)true[ \\t]*$").matcher(toml).replaceAll("$1false");
	}

	/** The Distant Horizons config with numberOfThreads lowered to {@link #DH_THREADS} if it was higher. */
	static String distantHorizons(String toml) {
		Matcher m = Pattern.compile("(?m)^([ \\t]*numberOfThreads[ \\t]*=[ \\t]*)(\\d+)[ \\t]*$").matcher(toml);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			int threads = Integer.parseInt(m.group(2));
			m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + Math.min(threads, DH_THREADS)));
		}
		m.appendTail(out);
		return out.toString();
	}

	/**
	 * The Soft Imprints config with its tracking range and mob count lowered to {@link #IMPRINT_RANGE} and
	 * {@link #IMPRINT_MOBS}, and its body snapshot interval raised to {@link #IMPRINT_SNAPSHOT} frames, each only if that
	 * makes it cheaper; every other line as it was.
	 */
	static String softImprints(String toml) {
		toml = setInt(toml, "entities_track_range", v -> Math.min(v, IMPRINT_RANGE));
		toml = setInt(toml, "max_track_entities", v -> Math.min(v, IMPRINT_MOBS));
		return setInt(toml, "imprint_snapshot_interval", v -> Math.max(v, IMPRINT_SNAPSHOT));
	}

	private static String setInt(String toml, String key, java.util.function.IntUnaryOperator change) {
		Matcher m = Pattern.compile("(?m)^([ \\t]*" + Pattern.quote(key) + "[ \\t]*=[ \\t]*)(\\d+)[ \\t]*$").matcher(toml);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + change.applyAsInt(Integer.parseInt(m.group(2)))));
		}
		m.appendTail(out);
		return out.toString();
	}

	private static List<String> read(Path file) throws IOException {
		if (!Files.exists(file)) {
			return new ArrayList<>();
		}
		List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
		return lines;
	}

	private static void write(Path file, List<String> lines) throws IOException {
		Files.createDirectories(file.getParent());
		Files.write(file, lines, StandardCharsets.UTF_8);
	}

	private static boolean isKey(String line, String key) {
		String trimmed = line.strip();
		return trimmed.startsWith(key) && trimmed.substring(key.length()).stripLeading().startsWith("=");
	}
}
