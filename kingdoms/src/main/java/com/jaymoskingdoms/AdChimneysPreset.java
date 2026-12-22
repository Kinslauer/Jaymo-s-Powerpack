package com.jaymoskingdoms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.LoggerFactory;

/**
 * Advanced Chimneys (CC BY-ND, shipped unchanged) set up as Andy picked (2026-12-22: "campfires stop being Advanced
 * Chimneys smoke sources"), written before it reads its files:
 * <ul>
 * <li>its four campfire emitters ({@code config/adchimneys/Emitters/minecraft$campfire.cfg}, {@code campfire_signal},
 * {@code soul_campfire}, {@code soul_campfire_signal}) give no smoke of their own without a chimney over them
 * ({@code emitWithoutChimney=false}), so a campfire no longer fills a room with smoke that poisons. With a chimney
 * ({@link Flues} gives one to a campfire in a small room) its smoke still goes up it and out;</li>
 * <li>{@code config/adchimneys-common.toml}: vanilla's own campfire smoke is kept ({@code replaceVanillaCampfireSmoke =
 * false}), so a campfire's smoke still rises as it always has.</li>
 * </ul>
 * Furnaces, smokers, blast furnaces, ovens and stoves are left as the mod ships them. Advanced Chimneys writes these files
 * the first time it runs, so on a new install they're set at the next launch. Each file is set once (a marker file next
 * to them says which are done); after that a server owner's own changes are kept.
 */
public final class AdChimneysPreset implements PreLaunchEntrypoint {
	/** Bump to set the files again. */
	private static final String MARKER = "jaymoskingdoms-adchimneys-preset-v1";
	private static final List<String> CAMPFIRES = List.of("campfire", "campfire_signal", "soul_campfire", "soul_campfire_signal");

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("adchimneys")) {
			return;
		}
		Path dir = loader.getConfigDir();
		try {
			Path marker = dir.resolve(MARKER);
			String done = Files.exists(marker) ? Files.readString(marker) : "";
			StringBuilder now = new StringBuilder(done);
			for (String campfire : CAMPFIRES) {
				String name = "minecraft$" + campfire + ".cfg";
				if (!done.contains("\n" + name)) {
					set(dir.resolve("adchimneys").resolve("Emitters").resolve(name), "B:emitWithoutChimney=", "false", name, now);
				}
			}
			String common = "adchimneys-common.toml";
			if (!done.contains("\n" + common)) {
				set(dir.resolve(common), "replaceVanillaCampfireSmoke = ", "false", common, now);
			}
			if (now.length() != done.length()) {
				if (done.isEmpty()) {
					now.insert(0, "Jaymo's Kingdoms set these Advanced Chimneys files up for the pack. Delete this file to do it again.");
				}
				Files.writeString(marker, now.toString());
			}
		} catch (IOException | RuntimeException e) {
			LoggerFactory.getLogger("Jaymo's Kingdoms").warn("Couldn't set Advanced Chimneys up in {}", dir, e);
		}
	}

	/**
	 * Sets the line starting {@code key} in {@code file} to {@code value} and notes {@code name} as done in {@code done};
	 * nothing if the file isn't there yet (the mod hasn't written it).
	 */
	private static void set(Path file, String key, String value, String name, StringBuilder done) throws IOException {
		if (!Files.exists(file)) {
			return;
		}
		List<String> lines = Files.readAllLines(file);
		boolean changed = false;
		for (int i = 0; i < lines.size(); i++) {
			String line = lines.get(i);
			String trimmed = line.stripLeading();
			if (trimmed.startsWith(key)) {
				String indent = line.substring(0, line.length() - trimmed.length());
				String set = indent + key + value;
				if (!set.equals(line)) {
					lines.set(i, set);
					changed = true;
				}
			}
		}
		if (changed) {
			Files.write(file, lines);
		}
		done.append('\n').append(name);
	}
}
