package com.jaymospowers.client.mixin.holddroptothrow;

import com.jaymospowers.armory.WeaponThrowGate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hold Drop to Throw KKP (optional, shipped unchanged): suppresses the charge meter and throw on weapons that require
 * Kingdoms' Thrower skill when the local player has not learned it, falling back cleanly to a normal drop on Q.
 */
@Pseudo
@Mixin(targets = "dev.kkp.holddrop.mc.ClientThrow", remap = false)
abstract class HoldDropClientThrowMixin {
	@Inject(method = "mayThrow", at = @At("RETURN"), cancellable = true, require = 0)
	private static void jaymospowers$gateClientThrow(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ()) {
			return;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && !WeaponThrowGate.mayThrow(player, stack)) {
			cir.setReturnValue(false);
		}
	}
}
