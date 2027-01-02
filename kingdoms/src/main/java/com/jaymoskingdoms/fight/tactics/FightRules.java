package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

/**
 * A switch for each thing fighters do round their blows, every one on its own (Andy, 2026-12-25: "do every feature works
 * standalone?"): game rules, all on at first, and changed in play ({@code /gamerule jaymoskingdoms:fight_circling false}).
 */
public final class FightRules {
	/** {@link ClosingLunge}, but for the fortress knight's, which is his own move. */
	public static GameRule<Boolean> LUNGING;
	/** {@link com.jaymoskingdoms.bosses.Duellists}. */
	public static GameRule<Boolean> CIRCLING, COMING_ROUND, STEPPING_BACK, PUNISHING, FLINCHING, LOSING_HEART;

	private FightRules() {
	}

	public static void register() {
		LUNGING = rule("fight_lunging");
		CIRCLING = rule("fight_circling");
		COMING_ROUND = rule("fight_coming_round");
		STEPPING_BACK = rule("fight_stepping_back");
		PUNISHING = rule("fight_punishing");
		FLINCHING = rule("fight_flinching");
		LOSING_HEART = rule("fight_losing_heart");
	}

	private static GameRule<Boolean> rule(String name) {
		return GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS).buildAndRegister(JaymosKingdoms.id(name));
	}

	public static boolean on(Mob mob, GameRule<Boolean> rule) {
		return mob.level() instanceof ServerLevel level && level.getGameRules().get(rule);
	}
}
