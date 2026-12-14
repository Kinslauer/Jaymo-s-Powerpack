package com.jaymospowers.compat;

import com.jaymospowers.power.ember.EmberKindle;
import com.jaymospowers.power.zfighter.FrostBeam;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * A blood's own move as one blow of Combo Clash's string. Andy (2026-11-29): "frostborn's starter beam should instead be
 * the heritage unlock, and even when unlocked it should work into combos, not it's own left click ability anymore. same
 * with emberborn, it should instead work into their combo rotation."
 * <p>
 * Blow {@link #BLOW} of each bare-handed string is a Frost-born's beam ({@link FrostBeam}), once Blood Awakening is learned,
 * or an Emberborn's Kindle ({@link EmberKindle}), from the start, whatever power throws the other blows (a Great
 * Ape's are all its own). It goes off as the blow lands, from the open hand, on top of Combo Clash's own hit: a tap is a
 * short burst, a held blow a longer one. While the beam can't bite yet, that blow is the other sets' (Andy, 2026-11-30:
 * "only show the beam when it is real"). Not out of a dash: that blow is the other sets' lunge. A dash cuts it short.
 */
public final class BloodClash {
	/** Which blow of the string it is (never the fourth: the finishers stay the other sets'). */
	static final int BLOW = 3;
	/** How long the beam and the flame last, for a tap and for a held blow (ticks). */
	static final int BEAM_TICKS = 6, BEAM_HELD_TICKS = 16, FLAME_TICKS = 11, FLAME_HELD_TICKS = 22;

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (blow.fourth() || blow.outOfDash() || ComboClashCompat.blowNumber(player) != BLOW || ZFighterLineage.ape(player)
				|| !(FrostBeam.ready(player) && FrostBeam.canBite(player)) && !EmberKindle.usable(player)) {
				return ComboClashCompat.NOT_OURS;
			}
			player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			com.jaymospowers.combat.moves.MoveData.thrown(player, "power_strings", EmberKindle.usable(player) ? 3 : 2);
			return ComboClashCompat.THROWN;
		}

		@Override
		public void reach(ServerPlayer player) {
			boolean held = ComboClashCompat.held(player);
			if (EmberKindle.usable(player)) {
				EmberKindle.blow(player, held ? FLAME_HELD_TICKS : FLAME_TICKS);
			} else {
				FrostBeam.blow(player, held ? BEAM_HELD_TICKS : BEAM_TICKS, held);
			}
		}

		@Override
		public void cancelled(ServerPlayer player) {
			FrostBeam.end(player);
			EmberKindle.end(player);
		}
	};

	private BloodClash() {
	}
}
