package com.jaymospowers.armory;

import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * How hard a throw is: the longer it's drawn back the faster it flies and the more it hurts, and the thrower's Strength
 * level (Jaymo's Kingdoms) says how much a full draw adds. A throw let go at once is the weapon's own, as it always was.
 * Asked by every held-back throw.
 * <p>
 * Andy (2026-12-26): "a Solmeri player's thrown rocks and javelins fly faster and hit harder too, more as their gold grows".
 * The further the gold goes up their arms ({@link #gold}), the more, drawn back or not.
 */
public final class ThrowPower {
	/** Ticks past a weapon's own shortest draw until it's fully drawn. */
	static final int FULL_TICKS = 24;
	/** What a full draw adds to damage and speed at Strength 0, and what Strength's highest level adds to that. */
	static final float DAMAGE_BASE = 0.1F, DAMAGE_LEVELS = 0.4F, SPEED_BASE = 0.1F, SPEED_LEVELS = 0.3F;
	/** Strength's highest level (Kingdoms' {@code Skills.STRENGTH_MAX_LEVEL}). */
	static final float TOP_LEVEL = 25.0F;

	/** What each step of the gold (hands, wrists, elbows, arms, shoulders: 1 to 5) adds to a throw's damage and speed. */
	static final float GOLD_DAMAGE = 0.2F, GOLD_SPEED = 0.1F;

	private ThrowPower() {
	}

	/** How far a throw held {@code held} ticks is drawn (0 to 1), when {@code least} ticks is the shortest that throws. */
	public static float charge(int held, int least) {
		return Math.clamp((held - least) / (float)FULL_TICKS, 0.0F, 1.0F);
	}

	/** Held {@code held} ticks: a click the moment it's fully drawn. */
	public static void drawing(LivingEntity user, int held, int least) {
		if (user instanceof ServerPlayer player && held == least + FULL_TICKS) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(),
				SoundSource.PLAYERS, 0.4F, 1.5F);
		}
	}

	/** {@code charge} as damage: times the weapon's own thrown damage. */
	public static float damage(Player player, float charge) {
		return (1.0F + charge * (DAMAGE_BASE + DAMAGE_LEVELS * level(player))) * goldDamage(player);
	}

	/** {@code charge} as speed: times the weapon's own throwing speed. */
	public static float speed(Player player, float charge) {
		return (1.0F + charge * (SPEED_BASE + SPEED_LEVELS * level(player))) * goldSpeed(player);
	}

	/** How much harder {@code player}'s throws hit for the gold in their arms: 1 without any, twice as hard with all of it. */
	public static float goldDamage(Player player) {
		return 1.0F + GOLD_DAMAGE * gold(player);
	}

	/** How much faster {@code player}'s throws fly for the gold in their arms: 1 without any, half as fast again with all of it. */
	public static float goldSpeed(Player player) {
		return 1.0F + GOLD_SPEED * gold(player);
	}

	/** How far the Solmeri's gold goes up {@code player}'s arms: 0 none (or it fails them), 1 the hands to 5 over the shoulder. */
	private static int gold(Player player) {
		int reach = com.jaymospowers.power.zfighter.solmere.SolmereArms.reach(player);
		return reach < 0 || com.jaymospowers.power.zfighter.solmere.SolmereArms.failing(player) ? 0 : Math.min(reach, 4) + 1;
	}

	/** The thrower's Strength, 0 to 1 (0 without Kingdoms). */
	private static float level(Player player) {
		return Math.clamp(KingdomsCompat.strengthLevel(player) / TOP_LEVEL, 0.0F, 1.0F);
	}
}
