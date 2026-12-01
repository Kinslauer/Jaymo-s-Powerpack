package com.jaymospowers.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.block.Blocks;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Inferno (MoriyaShiine, all rights reserved, shipped untouched) with its fire options as Andy picked them: once per
 * install its {@code scorchedEarth} option is switched off (burnt grass and podzol stay as they are, and the Shining Oak
 * and its plants, which only grow from scorched earth, don't appear); charred logs, copper fire, soul fire, torch
 * ignition, fire spreading from burning mobs, the lower fire overlay and the smoky fog stay on. Inferno's options are
 * in {@code config/inferno.json} (MidnightLib, lenient JSON; a key it doesn't find keeps its default). Some are
 * server-side, so the server's file is what counts; this runs on both sides. After that, a player's or the server's own
 * change is never touched.
 *
 * <p>Burning mobs spread fire much less (Andy, 2026-12-01: forest fires were "extremely common"): Inferno lights the
 * block under a burning mob once a second at {@code entityFireSpreadChance}, 0.5 by default, so every zombie burning at
 * dawn under the trees set the woods alight. It's {@value #FIRE_SPREAD} now; an install already set up is changed once
 * ({@link #MARKER_SPREAD}) if it still has the old 0.5. Trees themselves catch less readily too ({@link TreeFire}).
 *
 * <p>Inferno always registers grass blocks and podzol as fuel in Fabric's flammable-block registry (60, 100), and with
 * scorched earth off it only zeroes their odds at the return of {@code FireBlock.getIgniteOdds}/{@code getBurnOdds}.
 * Fabric API answers those methods early for any block in its registry, so the zeroing never ran and fire burnt grass
 * blocks away. {@link #init} takes the two out of the registry when a server starts (after every mod's init, so it
 * wins), while scorched earth is off.
 */
public final class InfernoPreset implements PreLaunchEntrypoint {
	private static final String CONFIG = "moriyashiine.inferno.common.InfernoConfig";
	/** Bump to switch scorched earth off again. */
	private static final String MARKER = "jaymospowers-inferno-preset-v1";
	/** Bump to set the burning-mob fire spread chance again. */
	private static final String MARKER_SPREAD = "jaymospowers-inferno-spread-v1";
	/** Inferno's chance a second that a burning mob lights the block it stands in (its default is 0.5). */
	static final String FIRE_SPREAD = "0.05";
	/** Inferno's own defaults, with scorched earth off. */
	private static final String DEFAULTS = """
		{
			"charredLogs": true,
			"copperFire": true,
			"onSoulFire": true,
			"scorchedEarth": false,
			"torchIgnition": true,
			"entityFireSpreadChance": 0.05,
			"lowerHudFire": true,
			"smokyFog": true
		}
		""";
	private static final Pattern SCORCHED_EARTH = Pattern.compile("(\"scorchedEarth\"\\s*:\\s*)true");
	private static final Pattern OLD_SPREAD = Pattern.compile("(\"entityFireSpreadChance\"\\s*:\\s*)0\\.5\\b");

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("inferno")) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			try {
				if (Class.forName(CONFIG).getField("scorchedEarth").getBoolean(null)) {
					return;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't read Inferno's scorched earth option", e);
				return;
			}
			FlammableBlockRegistry fuel = FlammableBlockRegistry.getDefaultInstance();
			fuel.add(Blocks.GRASS_BLOCK, 0, 0);
			fuel.add(Blocks.PODZOL, 0, 0);
		});
	}

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("inferno")) {
			return;
		}
		Path config = loader.getConfigDir().resolve("inferno.json");
		Path spreadMarker = loader.getConfigDir().resolve(MARKER_SPREAD);
		if (!Files.exists(spreadMarker)) {
			try {
				if (Files.exists(config)) {
					Matcher matcher = OLD_SPREAD.matcher(Files.readString(config));
					if (matcher.find()) {
						Files.writeString(config, matcher.replaceFirst("$1" + FIRE_SPREAD));
					}
				}
				Files.writeString(spreadMarker, "Jaymo's Powers lowered Inferno's burning-mob fire spread. Delete this file to do it again.\n");
			} catch (IOException e) {
				com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't lower Inferno's fire spread in {}", config, e);
			}
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		try {
			if (Files.exists(config)) {
				Matcher matcher = SCORCHED_EARTH.matcher(Files.readString(config));
				if (matcher.find()) {
					Files.writeString(config, matcher.replaceFirst("$1false"));
				}
			} else {
				Files.createDirectories(config.getParent());
				Files.writeString(config, DEFAULTS);
			}
			Files.writeString(marker, "Jaymo's Powers switched Inferno's scorched earth off. Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't switch Inferno's scorched earth off in {}", config, e);
		}
	}
}
