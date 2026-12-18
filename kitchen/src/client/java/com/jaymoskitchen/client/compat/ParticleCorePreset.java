package com.jaymoskitchen.client.compat;

import com.jaymoskitchen.JaymosKitchen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Particle Core (MIT, fzzyhmstrs; shipped unchanged in Vanilla+) ticks particles on spare threads when its
 * {@code asynchronousTicking} option is on, as Vanilla+ ships it. Make Bubbles Pop spawns new particles from inside a
 * particle's tick, so on those threads it pulls the level's random from off the game thread, and C2ME logs
 * "ThreadLocalRandom accessed from a different thread" until Particle Core gives up and turns async off for itself
 * (Andy's optimization picks, 2026-12-18, row v1). Once per install that option is switched off in
 * {@code config/particle_core_config.toml}; culling and every other Particle Core option stay as they are.
 * <p>
 * Particle Core reads the file in its client entrypoint, after preLaunch, so the change counts from this start. The
 * file is only edited when it's there: a brand-new install gets it from the pack (or from Particle Core on its first
 * start), and the switch happens on the start after that. Once done, a player's own change in Particle Core's settings
 * is never touched. With Powers loaded (the main pack) Powers sets this itself, so Kitchen leaves it alone.
 */
public final class ParticleCorePreset implements PreLaunchEntrypoint {
	/** Bump to switch async ticking off again. */
	private static final String MARKER = "jaymoskitchen-particle-core-sync-v1";
	private static final String FILE = "particle_core_config.toml";
	private static final Pattern ASYNC = Pattern.compile("(?m)^(\\s*asynchronousTicking\\s*=\\s*)true\\b");

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (loader.getEnvironmentType() != EnvType.CLIENT || !loader.isModLoaded("particle_core")
			|| loader.isModLoaded("jaymospowers")) {
			return;
		}
		Path dir = loader.getConfigDir();
		Path marker = dir.resolve(MARKER);
		Path config = dir.resolve(FILE);
		if (Files.exists(marker) || !Files.exists(config)) {
			return;
		}
		try {
			String text = Files.readString(config, StandardCharsets.UTF_8);
			Matcher matcher = ASYNC.matcher(text);
			if (matcher.find()) {
				Files.writeString(config, matcher.replaceFirst("$1false"), StandardCharsets.UTF_8);
			}
			Files.writeString(marker, "Jaymo's Kitchen turned off Particle Core's async particle ticking (it clashes with "
				+ "Make Bubbles Pop and C2ME). Delete this file to do it again.\n");
		} catch (IOException e) {
			JaymosKitchen.LOGGER.warn("Couldn't turn off Particle Core's async ticking in {}", config, e);
		}
	}
}
