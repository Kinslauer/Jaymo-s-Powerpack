package com.jaymospowers.fight;

import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.web.KitchenCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A violet blow ({@link Unparryable#VIOLET}) thrown by something outside the fight core, as a zombie's lunge is inside it: a held
 * guard doesn't stop it, a fresh one parries it and throws the striker back, and a dodge out of its way counts as one.
 */
public final class VioletBlow {
	/** What came of it: it hurt them, they parried it, or it did nothing (a dodge's grace, a creative player, a blessing). */
	public enum Met {
		LANDED, PARRIED, NOTHING
	}

	private VioletBlow() {
	}

	/** {@code by}'s blow for {@code harm} at {@code target}; {@code violet}: through a held guard or a raised shield, unless it is parried. */
	public static Met strike(ServerLevel level, LivingEntity by, LivingEntity target, float harm, boolean violet) {
		DamageSource source = by instanceof Player player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(by);
		boolean tagged = violet && by.addTag(Unparryable.VIOLET);
		boolean hurt;
		try {
			if (violet && target instanceof Mob && target.isBlocking()) {
				// (a shield held up the game's own way knows nothing of violet)
				target.stopUsingItem();
			}
			hurt = target.hurtServer(level, source, harm);
		} finally {
			if (tagged) {
				by.removeTag(Unparryable.VIOLET);
			}
		}
		return Guard.justParried(target) ? Met.PARRIED : hurt ? Met.LANDED : Met.NOTHING;
	}

	/** {@code by}'s blow came to where {@code target} stood: if they had just dodged out of its way, it's a perfect one. */
	public static void slipped(LivingEntity by, LivingEntity target) {
		Dodge.slipped(by, target);
	}

	/** {@code body} is reeling, stunned or swept off its feet: no state to hold a blow back in. */
	public static boolean reeling(LivingEntity body) {
		return Stagger.reeling(body) || Tripped.tripped(body);
	}

	/** {@code body} goes limp and flies at {@code motion}, as from a finisher; false if it can't (Kitchen's ragdolls off, water, a body with none), or a player who kept their feet ({@link Footing}). */
	public static boolean limp(LivingEntity body, Vec3 motion) {
		return !(body instanceof ServerPlayer player && !Footing.falls(player)) && carryOn(body, motion);
	}

	/** {@link #limp} for a body limp already: it flies on, no feet to keep. */
	public static boolean carryOn(LivingEntity body, Vec3 motion) {
		if (!FightModules.RAGDOLLS) {
			return false;
		}
		if (body instanceof ServerPlayer player) {
			return KitchenCompat.knockedLimp(player, motion.x, motion.y, motion.z);
		}
		return body instanceof Mob mob && KitchenCompat.knockBackLimp(mob, motion.x, motion.y, motion.z);
	}
}
