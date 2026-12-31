package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymospowers.power.arsenal.ArsenalFar;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Arsenal's stance keys ({@link ArsenalLeaning}), rebindable: right arrow Close, left Far, up Footwork, down Guard.
 * Only an Arsenal's presses go to the server. The arrows are also Kingdoms' art keys and quick orders; the game lets one
 * key work several bindings, and each of those does nothing without its arts or followers.
 * <p>
 * The guard key (F) is the one stance button while a stance has a move for it ({@link ArsenalLeaning#ownsGuardKey}): its
 * presses go to the server ({@link com.jaymospowers.power.arsenal.ArsenalGuard.Hold}), and in Far it also draws the
 * weapon in hand while held and looses it when let go ({@link ArsenalFar#localDraw}).
 */
final class ArsenalStanceKeys {
	private static final String[] NAMES = {"stance_close", "stance_far", "stance_footwork", "stance_guard"};
	private static final int[] DEFAULTS = {InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT, InputConstants.KEY_UP, InputConstants.KEY_DOWN};
	private static final KeyMapping[] KEYS = new KeyMapping[ArsenalLeaning.COUNT];
	/** What we last told the server of the guard key, and whether F started the draw now in hand. */
	private static boolean guardSent, drawing;

	private ArsenalStanceKeys() {
	}

	static void init() {
		for (int i = 0; i < KEYS.length; i++) {
			KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.arsenal_" + NAMES[i], DEFAULTS[i], JaymosPowersClient.CATEGORY));
		}
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			// the one stance button rides the guard key (F)
			LocalPlayer player = minecraft.player;
			boolean guard = player != null && minecraft.gui.screen() == null && ArsenalLeaning.ownsGuardKey(player)
				&& com.jaymospowers.client.fight.GuardKeyClient.down();
			if (guard != guardSent && ClientPlayNetworking.canSend(com.jaymospowers.power.arsenal.ArsenalGuard.Hold.TYPE)) {
				guardSent = guard;
				ClientPlayNetworking.send(new com.jaymospowers.power.arsenal.ArsenalGuard.Hold(guard));
			}
			draw(minecraft, player, guard && ArsenalLeaning.of(player) == ArsenalLeaning.FAR && !player.isShiftKeyDown()
				&& player.onGround() && !com.jaymospowers.power.arsenal.ArsenalFarMoves.raining(player));
			for (int i = 0; i < KEYS.length; i++) {
				while (KEYS[i].consumeClick()) {
					if (minecraft.player != null && minecraft.gui.screen() == null && Powers.has(minecraft.player, ArsenalPower.INSTANCE)
						&& ArsenalLeaning.of(minecraft.player) != i && ClientPlayNetworking.canSend(ArsenalLeaning.Pick.TYPE)) {
						ClientPlayNetworking.send(new ArsenalLeaning.Pick(i));
					}
				}
			}
		});
	}

	/** Far: F held draws (and so charges) the weapon in hand as right click would; let go, it looses. */
	private static void draw(Minecraft minecraft, @Nullable LocalPlayer player, boolean want) {
		MultiPlayerGameMode gameMode = minecraft.gameMode;
		ArsenalFar.localDraw = want;
		if (player == null || gameMode == null) {
			drawing = false;
			return;
		}
		if (want) {
			if (!player.isUsingItem()) {
				InteractionHand hand = ArsenalFar.heldShot(player.getMainHandItem()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
				ItemStack stack = player.getItemInHand(hand);
				if (ArsenalFar.heldShot(stack) && !player.getCooldowns().isOnCooldown(stack)) {
					gameMode.useItem(player, hand);
					drawing = true;
				}
			}
			return;
		}
		if (drawing) {
			drawing = false;
			if (player.isUsingItem() && ArsenalFar.heldShot(player.getUseItem()) && !minecraft.options.keyUse.isDown()) {
				gameMode.releaseUsingItem(player);
			}
		}
	}
}
