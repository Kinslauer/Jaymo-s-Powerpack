package com.jaymospowers.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Hyper armour (Andy, 2026-12-08, after Deepwoken's: "should be granted from armor increasing w tier"). A player winding up a
 * blow of their string, or holding a heavy, swings on through blows their armour-backed {@link Poise} can still take: they take
 * the damage, but the swing isn't spoiled and they don't flinch. Cloth or leather gives none; mail and heavier plate give
 * progressively more poise. The old separate hits-per-swing counter is gone. Asked from {@code compat.ComboClashCompat}.
 */
public final class HyperArmor {
	/** Armour points for each tier (a full iron set is 15, a diamond one 20), and the toughness that makes the top one. */
	static final double MAIL_ARMOR = 12.0, HEAVY_ARMOR = 18.0, GREAT_ARMOR = 20.0, GREAT_TOUGHNESS = 10.0;
	public static final int MAIL = 1, HEAVY = 2, GREAT = 3;

	private HyperArmor() {
	}

	public static void init() {
	}

	/** The armour tier, retained as the gate for carrying a committed swing through a hit. */
	public static int hits(Player player) {
		double armor = player.getAttributeValue(Attributes.ARMOR);
		double toughness = player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		if (armor >= GREAT_ARMOR && toughness >= GREAT_TOUGHNESS) {
			return GREAT;
		}
		return armor >= HEAVY_ARMOR ? HEAVY : armor >= MAIL_ARMOR ? MAIL : 0;
	}

	/**
	 * After a blow: armour carries the swing only if that blow did not break its poise. So does an armoured move of the
	 * Within's ({@code combat.moves.MoveData#armoured}), whatever is worn.
	 */
	public static boolean absorbs(ServerPlayer player, long swingStart) {
		return com.jaymospowers.core.finisher.KillingCleave.armoured(player) || (hits(player) > 0 || com.jaymospowers.combat.moves.MoveData.armoured(player)) && !Poise.brokeNow(player);
	}

	/** Before Combo Clash's flinch: whether this blow's impact leaves enough poise for armour to carry the swing. */
	public static boolean absorbs(ServerPlayer player, LivingEntity attacker, long swingStart) {
		return com.jaymospowers.core.finisher.KillingCleave.armoured(player) || (hits(player) > 0 || com.jaymospowers.combat.moves.MoveData.armoured(player)) && Poise.wouldAbsorb(player, attacker);
	}
}
