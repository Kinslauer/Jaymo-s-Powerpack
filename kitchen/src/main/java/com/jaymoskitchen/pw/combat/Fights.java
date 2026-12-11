package com.jaymoskitchen.pw.combat;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Who fights by our rules and who by vanilla's (Andy's Vanilla+ picks, 2026-12-11: "restore vanilla combat unless combat
 * mode is on ... for users who still prefer it"). A player out of combat mode ({@link CombatStance#on}) fights as in plain
 * Minecraft; one in it gets all of ours. Each player goes by their own switch:
 * <ul>
 * <li><b>Your blows</b> ({@link #blowsOurs}) follow your mode: out of it they are vanilla swings with no posture, hit-stop,
 * clash, blade style, streak or other extra. Our damage rules ({@link #damageRules}: the weapon kind's best distance,
 * the armour met by cut, thrust or blunt) still apply to them.</li>
 * <li><b>How a hit lands on you</b> ({@link #lands}) follows yours: out of it you take a vanilla hurt (no posture,
 * stagger, hit-stop, camera kick, armour holes; vanilla armour sums) with only a light screen shake.</li>
 * <li><b>Mobs</b> keep their own moves against everyone (glints, lunges, pounces, crowds, ground strikes), but a mob's
 * fight with another mob, a golem or a wolf is vanilla.</li>
 * <li><b>Small looks</b> ({@link #shown}) of a player's blow landing on a mob (the struck part flinching, bone and metal
 * sounds, sparks) stay whatever the mode: they change nothing in the fight.</li>
 * </ul>
 * With Powers installed none of Kitchen's combat runs, so this is Vanilla+ only.
 */
public final class Fights {
	private Fights() {
	}

	/** Whether {@code player} fights by our rules: combat mode is on. */
	public static boolean ours(@Nullable Player player) {
		return player != null && CombatStance.on(player);
	}

	/** Whether {@code entity} is a player who fights by vanilla's rules: combat mode is off. */
	public static boolean vanilla(@Nullable Entity entity) {
		return entity instanceof Player player && !CombatStance.on(player);
	}

	/**
	 * Whether {@code attacker}'s blow on {@code victim} is one of ours from the attacker's side (its wind-up, clash, style,
	 * streak, lock): a player's in combat mode, or a mob's on a player. Nothing else (a mob on a mob, a block, the world).
	 */
	public static boolean blowsOurs(@Nullable Entity attacker, @Nullable Entity victim) {
		if (attacker instanceof Player player) {
			return ours(player);
		}
		return attacker instanceof LivingEntity && victim instanceof Player;
	}

	/**
	 * Whether a blow from {@code attacker} lands on {@code victim} by our rules (posture and stagger, hit-stop, the camera
	 * kick, armour holes, the wall bang): a player victim by their own mode; a mob only when a player in combat mode struck it.
	 */
	public static boolean lands(LivingEntity victim, @Nullable Entity attacker) {
		if (victim instanceof Player player) {
			return ours(player);
		}
		return attacker instanceof Player player && ours(player);
	}

	/** {@link #lands(LivingEntity, Entity)} for whoever is behind {@code source}. */
	public static boolean lands(LivingEntity victim, DamageSource source) {
		return lands(victim, source.getEntity());
	}

	/**
	 * Whether our damage rules (the weapon kind's distance, the armour met by the blow's kind) count for this blow: any
	 * player's blow on a mob, and any blow on a player in combat mode. A player out of it takes vanilla's sums; a mob's blow
	 * on a mob is vanilla's.
	 */
	public static boolean damageRules(LivingEntity victim, @Nullable Entity attacker) {
		if (victim instanceof Player player) {
			return ours(player);
		}
		return attacker instanceof Player;
	}

	/**
	 * Whether the small looks and sounds of a blow (a flinch where it struck, bone rattle and metal ring, sparks, the thud
	 * and the white flash) are shown: on anything a player strikes but a player out of combat mode, and wherever the blow
	 * {@link #lands} by our rules.
	 */
	public static boolean shown(LivingEntity victim, @Nullable Entity attacker) {
		return attacker instanceof Player && !(victim instanceof Player) || lands(victim, attacker);
	}

	/** {@link #shown(LivingEntity, Entity)} for whoever is behind {@code source}. */
	public static boolean shown(LivingEntity victim, DamageSource source) {
		return shown(victim, source.getEntity());
	}
}
