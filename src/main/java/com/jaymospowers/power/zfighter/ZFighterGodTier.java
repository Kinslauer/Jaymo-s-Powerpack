package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.divine.DivineSense;
import com.jaymospowers.power.zfighter.divine.EightfoldGate;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Which god-tier ultimate a Z Fighter's Sneak + C held is ({@link GodTier}): {@link ZFighterTwinSuns} from Super 3 up, whatever their
 * blood; the Divine-born's {@link EightfoldGate} in base, a lower form, or either of their own two. A tap of Sneak + C is still a form
 * down (Corrupted mode, in base form).
 */
final class ZFighterGodTier {
	private ZFighterGodTier() {
	}

	/** The one Sneak + C would be now, or null for neither. */
	private static GodTier.@Nullable Move now(ServerPlayer player) {
		int form = ZFighterPower.live(player).form;
		boolean divine = DivineSense.is(player), own = form == ZFighterForms.DIVINE_LIGHT || form == ZFighterForms.DIVINE_DARK;
		if (divine && (own || ZFighterForms.tier(form) < 3)) {
			return EightfoldGate.MOVE;
		}
		return ZFighterForms.tier(form) >= 3 || player.isCreative() ? ZFighterTwinSuns.MOVE : null;
	}

	/** C pressed or let go; true when it was one of theirs. {@code tap}: Sneak + C as it ever was. */
	static boolean key(ServerPlayer player, boolean down, Runnable tap) {
		if (EightfoldGate.busy(player) || ZFighterTwinSuns.busy(player)) {
			if (down) {
				EightfoldGate.press(player);
				ZFighterTwinSuns.press(player);
			}
			return true;
		}
		if (!down) {
			return GodTier.key(player, false, EightfoldGate.MOVE, tap) || GodTier.key(player, false, ZFighterTwinSuns.MOVE, tap);
		}
		GodTier.Move move = now(player);
		return move != null && GodTier.key(player, true, move, tap);
	}

	/** Every tick for a fighter. */
	static void tick(ServerPlayer player) {
		GodTier.Move now = now(player);
		for (GodTier.Move move : new GodTier.Move[] {EightfoldGate.MOVE, ZFighterTwinSuns.MOVE}) {
			if (move == now) {
				GodTier.tick(player, move);
			} else if (GodTier.charging(player, move)) {
				// the form it goes with is gone
				GodTier.forget(player);
			}
		}
		EightfoldGate.tick(player);
		ZFighterTwinSuns.tick(player);
	}

	static void lost(ServerPlayer player) {
		GodTier.forget(player);
		EightfoldGate.lost(player);
		ZFighterTwinSuns.lost(player);
	}
}
