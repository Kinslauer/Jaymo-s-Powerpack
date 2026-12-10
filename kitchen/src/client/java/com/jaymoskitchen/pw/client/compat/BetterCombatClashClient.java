package com.jaymoskitchen.pw.client.compat;

import com.jaymoskitchen.pw.compat.BetterCombatClash;
import net.bettercombat.client.animation.PlayerAttackAnimatable;
import net.bettercombat.logic.AnimatedHand;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/**
 * A Better Combat swing the server threw as a blow of Combo Clash's string ({@link BetterCombatClash}), played on your
 * own player: Better Combat draws it in first and third person like its own swings (its packet to everyone else skips the
 * swinger). Only touches Better Combat when it and Player Animation Library are loaded.
 */
public final class BetterCombatClashClient {
	private BetterCombatClashClient() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("bettercombat") || !FabricLoader.getInstance().isModLoaded("player_animation_library")
			|| !FabricLoader.getInstance().isModLoaded(com.jaymoskitchen.pw.compat.ComboClashCompat.MOD_ID)) {
			return;
		}
		ClientPlayNetworking.registerGlobalReceiver(BetterCombatClash.Swing.TYPE, (payload, context) -> {
			if (context.player() instanceof PlayerAttackAnimatable animatable) {
				// (the bayonet musket's string draws its own first-person clip: com.jaymoskitchen.pw.client.armory.BayonetClient)
				if (true) {
					animatable.playAttackAnimation(payload.animation(), payload.twoHanded() ? AnimatedHand.TWO_HANDED : AnimatedHand.MAIN_HAND,
						payload.length(), payload.upswing());
				}
				com.jaymoskitchen.pw.client.combat.HeavyHoldClient.onSwingStart(context.player());
			}
		});
	}
}
