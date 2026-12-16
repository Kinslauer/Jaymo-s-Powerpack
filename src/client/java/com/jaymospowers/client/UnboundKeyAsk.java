package com.jaymospowers.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-02): "make the game prompt the user when asked for an unbound keybind". When a hint in the world names
 * the key for something that has no key (the hint would only say "Not Bound"), the player is asked, once a session for
 * each, to press the key they want for it ({@link UnboundKeyScreen}). Not while a screen is open (the Controls screen
 * names every key), not in the first seconds in a world, and not while the player is being hurt: it waits for a calm
 * moment. "Never ask" keeps it from asking about that one again (kept in the config folder). Never about the game's
 * F3 debug keys: the F3 screen names Debug Options every frame, and the question most likely put it on F4 beside the
 * game mode switcher (F3+F4 then opened Debug Options instead).
 */
public final class UnboundKeyAsk {
	/** Ticks in the world, and ticks unhurt, before a question is put. */
	static final int SETTLE = 60, CALM = 60;
	/** The file in the config folder listing, one per line, the key mappings never to ask about. */
	static final String NEVER_FILE = "jaymospowers-unbound-keys-never-ask.txt";

	/** Asked about this session (answered or put off). */
	private static final Set<String> ASKED = new HashSet<>();
	private static @Nullable Set<String> never;
	private static @Nullable KeyMapping waiting;
	private static int inWorld, calm;

	private UnboundKeyAsk() {
	}

	static void register() {
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(UnboundKeyAsk::tick);
	}

	/** {@code mapping}, which has no key, was just named on the screen. */
	public static void named(KeyMapping mapping) {
		Minecraft minecraft = Minecraft.getInstance();
		if (waiting != null || minecraft == null || minecraft.player == null || minecraft.gui.screen() != null
			|| !minecraft.isSameThread() || KeyMapping.Category.DEBUG.equals(mapping.getCategory())) {
			return;
		}
		String name = mapping.getName();
		if (!ASKED.contains(name) && !never().contains(name)) {
			waiting = mapping;
		}
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.player == null) {
			inWorld = 0;
			calm = 0;
			waiting = null;
			return;
		}
		inWorld++;
		calm = minecraft.player.hurtTime > 0 ? 0 : calm + 1;
		KeyMapping mapping = waiting;
		if (mapping == null || inWorld < SETTLE || calm < CALM || minecraft.gui.screen() != null) {
			return;
		}
		waiting = null;
		if (mapping.isUnbound() && ASKED.add(mapping.getName())) {
			minecraft.gui.setScreen(new UnboundKeyScreen(mapping));
		}
	}

	/** {@code mapping} was just unbound on purpose ({@link KeyClashScreen}): don't ask for a key for it this session. */
	static void asked(KeyMapping mapping) {
		ASKED.add(mapping.getName());
	}

	/** Never ask about {@code mapping} again. */
	static void neverAsk(KeyMapping mapping) {
		Set<String> names = never();
		if (names.add(mapping.getName())) {
			try {
				Files.write(path(), names);
			} catch (IOException e) {
				com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't write {}", path(), e);
			}
		}
	}

	private static Set<String> never() {
		if (never == null) {
			never = new LinkedHashSet<>();
			Path path = path();
			if (Files.exists(path)) {
				try {
					for (String line : Files.readAllLines(path)) {
						if (!line.isBlank()) {
							never.add(line.strip());
						}
					}
				} catch (IOException e) {
					com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't read {}", path, e);
				}
			}
		}
		return never;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(NEVER_FILE);
	}
}
