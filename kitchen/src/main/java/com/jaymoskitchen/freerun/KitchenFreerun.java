package com.jaymoskitchen.freerun;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Jaymo's Powers' freerunning, carried into Kitchen for players without Powers (Andy's Vanilla+ picks, 2026-12-10): the
 * whole freerun set (climbing, vaults, wall runs and kicks, bar swings, slides, rolls, the run moves), the ledge grab
 * and right-click climb-ups (into one-block gaps too), the dodge roll it starts from, and climbing onto mounts. The
 * code lives in {@code com.jaymoskitchen.pw}, laid out as Powers' own; ranks rise with practice ({@link Practice}).
 * With Powers installed, all of it stays off and Powers' fuller version runs ({@link #enabled}; the mixins too,
 * {@link FreerunMixins}).
 */
public final class KitchenFreerun {
	private static final boolean ENABLED = !FabricLoader.getInstance().isModLoaded("jaymospowers");

	/** Classes whose static attachment types must exist before the first world loads (so saved ones are read back). */
	private static final String[] HOLDERS = {
		"core.Crawl", "core.Ledge", "core.Carry", "core.MountClimb", "core.MountLeap", "freerun.Freerun", "freerun.CoreMotion",
		"freerun.FastRun", "freerun.Slide", "freerun.moves.RunMoves", "freerun.moves.NpcClimb", "freerun.moves.SkyDive",
		"freerun.moves.FastSwim", "freerun.moves.Hiding", "stamina.Dodge", "power.web.WebPower", "power.web.WebParkour",
		"power.web.WebWallRun",
	};

	private KitchenFreerun() {
	}

	/** Whether Kitchen's freerunning runs: only without Jaymo's Powers. */
	public static boolean enabled() {
		return ENABLED;
	}

	public static void init() {
		if (!ENABLED) {
			return;
		}
		com.jaymoskitchen.pw.core.Crawl.init();
		com.jaymoskitchen.pw.core.Ledge.init();
		com.jaymoskitchen.pw.freerun.Freerun.init();
		// traceur gloves and boots: gloves guard the hands on a wall slide, boots soften landings and help the moves
		com.jaymoskitchen.pw.freerun.gear.TraceurGloves.init();
		com.jaymoskitchen.pw.freerun.gear.TraceurBoots.init();
		// long jump, charge jump, trick jump, safety tap, sky dive, fast swim, hiding in leaves or hay
		com.jaymoskitchen.pw.freerun.moves.RunMoves.init();
		// NPCs climb as players do: two-block pull-ups and over fences
		com.jaymoskitchen.pw.freerun.moves.NpcClimb.init();
		// the dodge (Left Alt): the landing roll, the safety tap and the standing backflip start from it
		com.jaymoskitchen.pw.stamina.Dodge.init();
		// climbing onto a mount, and leaping off it
		com.jaymoskitchen.pw.core.MountClimb.register();
		Practice.init();
		for (String holder : HOLDERS) {
			try {
				Class.forName("com.jaymoskitchen.pw." + holder, true, KitchenFreerun.class.getClassLoader());
			} catch (ClassNotFoundException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
