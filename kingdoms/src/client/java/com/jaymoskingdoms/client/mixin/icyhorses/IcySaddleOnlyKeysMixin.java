package com.jaymoskingdoms.client.mixin.icyhorses;

import icy.betterhorses.net.IcysBetterHorsesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses Icy's Better Horses' duplicate horse keybinds (whistle, radial wheel, roster, gears, rear, charge)
 * so Kingdoms' own Equestrian keys, scroll-wheel gaits, ] wheel Whistle emote and Horse wheel stay in charge.
 * Keeps Icy's Open Cart key active while riding so hitched carts can be opened from the saddle.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.IcysBetterHorsesClient", remap = false)
abstract class IcySaddleOnlyKeysMixin {
	@Shadow
	private static void bh_tryOpenCart(Minecraft minecraft) {
	}

	@Inject(method = "onClientTick(Lnet/minecraft/client/Minecraft;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$onlyCartKey(Minecraft minecraft, CallbackInfo ci) {
		ci.cancel();
		if (minecraft.player == null || minecraft.level == null) {
			return;
		}
		// Drain suppressed keys so clicks never queue up
		while (IcysBetterHorsesClient.CALL_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.RADIAL_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.MANAGE_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.GEAR_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.GEAR_DOWN_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.REAR_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.CHARGE_KEY.consumeClick()) {}
		while (IcysBetterHorsesClient.CART_MENU_KEY.consumeClick()) {
			LocalPlayer player = minecraft.player;
			if (player != null && player.getVehicle() != null) {
				bh_tryOpenCart(minecraft);
			}
		}
	}
}
