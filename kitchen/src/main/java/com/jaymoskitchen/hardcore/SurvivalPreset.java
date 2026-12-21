package com.jaymoskitchen.hardcore;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

/**
 * Andy's survival picks (2026-12-21, "Add Easier, Normal and Harder"): one server setting for all of survival, the game rule
 * {@code jaymoskitchen:survival_difficulty} (1 Easier, 2 Normal, 3 Harder; 2 by default). It scales, for players, how fast
 * hunger and thirst go down and how fast cold and heat set in (here, in both packs), and with Jaymo's Powers how much a cut
 * bleeds and the odds that a death ends the character (Powers reads {@link #scale} through its {@code KitchenCompat}).
 * Easier is half as harsh, Harder half as harsh again; Normal is as before.
 */
public final class SurvivalPreset {
	public static final int EASIER = 1, NORMAL = 2, HARDER = 3;
	/** What each setting multiplies the harshness by. */
	public static final float EASIER_SCALE = 0.5F, HARDER_SCALE = 1.5F;

	public static GameRule<Integer> RULE;

	/** The setting as the server last read it (every second): read by what has no world to hand (the hunger bar's mixin). */
	private static volatile int current = NORMAL;

	private SurvivalPreset() {
	}

	public static void register() {
		RULE = GameRuleBuilder.forInteger(NORMAL).range(EASIER, HARDER).category(GameRuleCategory.PLAYER)
			.buildAndRegister(JaymosKitchen.id("survival_difficulty"));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				current = server.overworld().getGameRules().get(RULE);
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = server.overworld().getGameRules().get(RULE));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> current = NORMAL);
	}

	/** The setting now: {@link #EASIER}, {@link #NORMAL} or {@link #HARDER}. */
	public static int level() {
		return current;
	}

	/** What survival's harshness is multiplied by now: {@link #EASIER_SCALE}, 1 or {@link #HARDER_SCALE}. */
	public static float scale() {
		int now = current;
		return now <= EASIER ? EASIER_SCALE : now >= HARDER ? HARDER_SCALE : 1.0F;
	}
}
