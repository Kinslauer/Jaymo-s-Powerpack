package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.JaymosPowers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The two first-person view switches on the ] wheel's Skills slice (Andy, 2026-12-10: "there should also be a toggle for
 * the first person view", then "Both"): the combat stance hands ({@code FirstPersonCombatStance}: fists or weapon raised
 * in a guard) and the climbing view ({@code freerun.ClimbView}: the view eases back off the wall while you climb). Both
 * start on and stay as you left them, kept in {@code config/jaymoskitchen-views.txt}.
 */
public final class ViewToggles {
	private static final String FILE = "jaymoskitchen-views.txt", KEY_STANCE = "stance", KEY_CLIMB = "climb";
	private static boolean stance = true, climb = true, loaded;

	private ViewToggles() {
	}

	/** Whether the combat stance hands are drawn in first person. */
	public static boolean stance() {
		load();
		return stance;
	}

	/** Whether the view eases back off the wall while climbing in first person. */
	public static boolean climb() {
		load();
		return climb;
	}

	/** Switches the stance hands; returns the new setting. */
	public static boolean toggleStance() {
		load();
		stance = !stance;
		save();
		return stance;
	}

	/** Switches the climbing view; returns the new setting. */
	public static boolean toggleClimb() {
		load();
		climb = !climb;
		save();
		return climb;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		try {
			Path file = file();
			if (Files.exists(file)) {
				for (String line : Files.readAllLines(file)) {
					String[] kv = line.trim().split("=", 2);
					if (kv.length != 2) {
						continue;
					}
					boolean on = !kv[1].trim().equals("off");
					if (kv[0].trim().equals(KEY_STANCE)) {
						stance = on;
					} else if (kv[0].trim().equals(KEY_CLIMB)) {
						climb = on;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the view switches; both stay on", e);
		}
	}

	private static void save() {
		try {
			Files.write(file(), List.of(KEY_STANCE + "=" + (stance ? "on" : "off"), KEY_CLIMB + "=" + (climb ? "on" : "off")));
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the view switches", e);
		}
	}
}
