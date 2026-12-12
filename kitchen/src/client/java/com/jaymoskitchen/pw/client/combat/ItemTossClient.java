package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.combat.ItemToss;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/**
 * Client side of holding the drop key to throw what's in hand ({@link ItemToss}): a tap drops it as the game does, a held
 * Q winds up, and letting go throws it, further the longer it was held. Run from {@link WeaponThrowClient}'s tick whenever
 * the combat-mode weapon throw isn't the one Q does, so the two never both take the key.
 */
public final class ItemTossClient {
	/** Ticks Q has to be held for a throw rather than a plain drop, and to wind up fully. */
	static final int TAP_TICKS = 4, FULL_TICKS = 20;

	private static boolean holding;
	private static boolean whole;
	private static int ticks;
	private static int slot = -1;

	private ItemTossClient() {
	}

	/** Let go without throwing or dropping (a screen opened, the weapon throw took over, the hand changed). */
	static void reset() {
		holding = false;
		ticks = 0;
		slot = -1;
	}

	static void tick(Minecraft minecraft, LocalPlayer player, KeyMapping drop) {
		if (player.isSpectator()) {
			reset();
			return;
		}
		if (!holding && player.getMainHandItem().isEmpty()) {
			// nothing to throw: the game's own drop key does as it always does
			return;
		}
		boolean clicked = false;
		while (drop.consumeClick()) {
			clicked = true;
		}
		boolean down = drop.isDown();
		if (!holding) {
			if (!clicked && !down) {
				return;
			}
			holding = true;
			ticks = 0;
			slot = player.getInventory().getSelectedSlot();
			whole = minecraft.hasControlDown();
			if (!down) {
				// pressed and let go within one tick
				let(player);
			}
			return;
		}
		if (player.getInventory().getSelectedSlot() != slot || player.getMainHandItem().isEmpty()) {
			reset();
			return;
		}
		if (down) {
			if (ticks < FULL_TICKS) {
				ticks++;
			}
			return;
		}
		let(player);
	}

	/** Q let go: a short press drops as the game does, a longer one throws. */
	private static void let(LocalPlayer player) {
		int held = ticks;
		boolean all = whole;
		reset();
		if (held < TAP_TICKS || !ClientPlayNetworking.canSend(ItemToss.Toss.TYPE)) {
			if (player.drop(all)) {
				player.swing(InteractionHand.MAIN_HAND);
			}
			return;
		}
		float charge = Math.clamp((held - TAP_TICKS) / (float) (FULL_TICKS - TAP_TICKS), 0.0F, 1.0F);
		ClientPlayNetworking.send(new ItemToss.Toss(charge, all));
	}
}
