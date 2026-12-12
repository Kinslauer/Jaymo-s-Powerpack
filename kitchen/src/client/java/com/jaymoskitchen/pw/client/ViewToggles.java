package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.JaymosPowers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The view switches on the ] wheel's Skills slice (Andy, 2026-12-10: "there should also be a toggle for the first person
 * view", then "Both"): the combat stance hands ({@code FirstPersonCombatStance}: fists or weapon raised in a guard) and the
 * climbing view ({@code freerun.ClimbView}: the view eases back off the wall while you climb), both starting on; and the
 * super sprint's widening ({@code FastRunFovMixin}), starting off (Jamuu, Vanilla+ 2026-12-11, through Andy: "complains
 * about the fov increase during super sprint, can it be toggled ?"). They stay as you left them, kept in
 * {@code config/jaymoskitchen-views.txt}. Combat mode's own switch is kept there too ({@link #combatMode}; Andy's Vanilla+ pick,
 * 2026-12-11: off the first time, then as you left it), and which shoulder the over-the-shoulder view sits over
 * ({@link #shoulderLeft}), and the execution camera's switch ({@link #execCamera}, Andy's pick 2026-12-12: on, switched in the Skills slice beside Sprint Widening).
 * And gore's ({@link #gore}): Andy (Vanilla+, 2026-12-12) wanted an Off switch for gore and blood in the Kitchen itself, Powers'
 * blood settings being the only one before and Vanilla+ having no Powers. On till switched off.
 */
public final class ViewToggles {
	private static final String FILE = "jaymoskitchen-views.txt", KEY_STANCE = "stance", KEY_CLIMB = "climb", KEY_RUN_FOV = "run_fov",
		KEY_COMBAT = "combat_mode", KEY_SHOULDER = "shoulder_left", KEY_EXEC = "exec_camera", KEY_GORE = "gore";
	private static boolean stance = true, climb = true, runFov, combatMode, shoulderLeft, execCamera = true, gore = true, loaded;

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

	/** Whether the view widens with super sprint's speed, as vanilla's does with any speed (off till switched on). */
	public static boolean runFov() {
		load();
		return runFov;
	}

	/** Whether the player last left combat mode on (off till they first switch it on). */
	public static boolean combatMode() {
		load();
		return combatMode;
	}

	/** Remembers combat mode's switch as the player left it. */
	public static void combatMode(boolean on) {
		load();
		if (combatMode != on) {
			combatMode = on;
			save();
		}
	}

	/** Whether the over-the-shoulder view last sat over the left shoulder (the right till O swaps it). */
	public static boolean shoulderLeft() {
		load();
		return shoulderLeft;
	}

	/** Remembers which shoulder the over-the-shoulder view sits over. */
	public static void shoulderLeft(boolean left) {
		load();
		if (shoulderLeft != left) {
			shoulderLeft = left;
			save();
		}
	}

	/** Whether your executions (and one done to you) are filmed in cuts round you ({@code finisher.ExecutionCamera}); on till switched off. */
	public static boolean execCamera() {
		load();
		return execCamera;
	}

	/** Switches the execution camera; returns the new setting. */
	public static boolean toggleExecCamera() {
		load();
		execCamera = !execCamera;
		save();
		return execCamera;
	}

	/**
	 * Whether gore is shown: gibs and their drips, bodies' bare bone and rot, the parts gone from them
	 * ({@link com.jaymoskitchen.client.corpse.StreamerSafe}). On till switched off.
	 */
	public static boolean gore() {
		load();
		return gore;
	}

	/** Switches gore; returns the new setting. */
	public static boolean toggleGore() {
		load();
		gore = !gore;
		save();
		return gore;
	}

	/** Switches super sprint's widening; returns the new setting. */
	public static boolean toggleRunFov() {
		load();
		runFov = !runFov;
		save();
		return runFov;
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
					} else if (kv[0].trim().equals(KEY_RUN_FOV)) {
						runFov = on;
					} else if (kv[0].trim().equals(KEY_COMBAT)) {
						combatMode = on;
					} else if (kv[0].trim().equals(KEY_SHOULDER)) {
						shoulderLeft = on;
					} else if (kv[0].trim().equals(KEY_EXEC)) {
						execCamera = on;
					} else if (kv[0].trim().equals(KEY_GORE)) {
						gore = on;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the view switches; they stay as they start", e);
		}
	}

	private static void save() {
		try {
			Files.write(file(), List.of(KEY_STANCE + "=" + (stance ? "on" : "off"), KEY_CLIMB + "=" + (climb ? "on" : "off"),
				KEY_RUN_FOV + "=" + (runFov ? "on" : "off"), KEY_COMBAT + "=" + (combatMode ? "on" : "off"),
				KEY_SHOULDER + "=" + (shoulderLeft ? "on" : "off"), KEY_EXEC + "=" + (execCamera ? "on" : "off"),
				KEY_GORE + "=" + (gore ? "on" : "off")));
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the view switches", e);
		}
	}
}
