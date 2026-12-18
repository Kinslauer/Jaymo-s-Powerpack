package com.jaymospowers.boxing;

import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.combat.Fighting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * (Jung) Boxing's three styles as the 4-hit string (Andy, 2026-11-29): with fists up ({@link Boxing#fists}: fist gear, or bare in combat mode) and a style
 * learned ({@link Boxing#boxing}), each blow of the string is the style's next punch, drawn by the boxer's own poses, and
 * lands as a boxer's punch ({@link Boxing#clashThrow}). Fists with no style learnt throw plain punches the same way
 * ({@link Boxing#plainThrow}), with the plain blow's damage. A blow thrown out of a forward dash is a lunge.
 */
public final class BoxingClash {
	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!Boxing.boxing(player)) {
				if (!Boxing.fists(player)) {
					return Fighting.NOT_OURS;
				}
				// fists with no style: plain punches, drawn by the boxer's poses (the string's own damage and reach)
				Boxing.plainThrow(player, blow.fourth(), blow.impact());
				return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
			}
			Boxing.clashThrow(player, blow.fourth(), blow.impact());
			return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			if (!Boxing.boxing(player)) {
				return damage;
			}
			return Boxing.clashDamage(player, variant >= Fighting.FOURTH);
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			if (!Boxing.boxing(player)) {
				return;
			}
			Boxing.clashLanded(player, target);
		}
	};

	private BoxingClash() {
	}
}
