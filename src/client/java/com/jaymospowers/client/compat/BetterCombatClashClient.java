package com.jaymospowers.client.compat;

import com.jaymospowers.compat.BetterCombatClash;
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
	/** Whether Better Combat, Player Animation Library and Combo Clash are all loaded (swings can be played). */
	private static boolean ready;

	private BetterCombatClashClient() {
	}

	/**
	 * (the Within's editor) Plays {@code animation} on {@code player} as Better Combat plays a swing, {@code length} ticks
	 * long and peaking at {@code upswing} of it: in the main hand, or {@code mirrored} (its off-hand play, the clip turned
	 * left for right). Only drawn, on this client. False when it can't be.
	 */
	public static boolean preview(net.minecraft.world.entity.player.Player player, String animation, boolean mirrored, float length, float upswing) {
		if (!ready || animation.isEmpty() || !(player instanceof PlayerAttackAnimatable animatable)) {
			return false;
		}
		animatable.playAttackAnimation(animation, mirrored ? AnimatedHand.OFF_HAND : AnimatedHand.MAIN_HAND, length, upswing);
		return true;
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("bettercombat") || !FabricLoader.getInstance().isModLoaded("player_animation_library")
			|| !FabricLoader.getInstance().isModLoaded(com.jaymospowers.compat.ComboClashCompat.MOD_ID)) {
			return;
		}
		ready = true;
		ClientPlayNetworking.registerGlobalReceiver(BetterCombatClash.Swing.TYPE, (payload, context) -> {
			if (context.player() instanceof PlayerAttackAnimatable animatable) {
				// (the bayonet musket's string draws its own first-person clip: com.jaymospowers.client.armory.BayonetClient)
				if (!com.jaymospowers.client.armory.BayonetClient.firstPersonClip(context.player())) {
					animatable.playAttackAnimation(payload.animation(), payload.twoHanded() ? AnimatedHand.TWO_HANDED
						: payload.offHand() ? AnimatedHand.OFF_HAND : AnimatedHand.MAIN_HAND, payload.length(), payload.upswing());
				}
				com.jaymospowers.client.combat.HeavyHoldClient.onSwingStart(context.player());
			}
		});
	}
}
