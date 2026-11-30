package com.jaymospowers.boxing;

import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.compat.ComboClashCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * (Jung) Boxing's three styles as Combo Clash's 4-hit string (Andy, 2026-11-29): with fist gear in hand and a style
 * learned ({@link Boxing#boxing}), each blow of the string is the style's next punch, drawn by the boxer's own poses, and
 * lands as a boxer's punch ({@link Boxing#clashThrow}). A blow thrown out of a forward dash is a lunge.
 */
public final class BoxingClash {
	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!Boxing.boxing(player)) {
				return ComboClashCompat.NOT_OURS;
			}
			Boxing.clashThrow(player, blow.fourth(), blow.impact());
			return blow.outOfDash() && player.onGround() ? ComboClashCompat.LUNGE : ComboClashCompat.THROWN;
		}

		@Override
		public void redraw(ServerPlayer player, Blow blow) {
			// (the same punch: not the next one, nor paid for twice)
			Boxing.clashRedraw(player, blow.impact());
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			return Boxing.clashDamage(player, variant >= ComboClashCompat.FOURTH);
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			Boxing.clashLanded(player, target);
		}
	};

	private BoxingClash() {
	}
}
