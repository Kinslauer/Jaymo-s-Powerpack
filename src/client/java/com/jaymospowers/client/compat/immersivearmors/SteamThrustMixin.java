package com.jaymospowers.client.compat.immersivearmors;

import com.jaymospowers.client.jump.SteamThrustClient;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Immersive Armors' steampunk set asks {@link SteamThrustClient} whether the leggings' steam jet fires, instead of reading
 * the Jump key itself, and knows whose leggings are asking. Skipped cleanly when Immersive Armors is not installed.
 */
@Pseudo
@Mixin(targets = "immersive_armors.armor_effects.SteamTechArmorEffect", remap = false)
abstract class SteamThrustMixin {
	@Inject(method = "equippedTick", at = @At("HEAD"), require = 0)
	private void jaymospowers$wearer(ItemStack armor, Level world, LivingEntity entity, int slot, CallbackInfo ci) {
		SteamThrustClient.ticking(entity);
	}

	@Inject(method = "equippedTick", at = @At("RETURN"), require = 0)
	private void jaymospowers$done(ItemStack armor, Level world, LivingEntity entity, int slot, CallbackInfo ci) {
		SteamThrustClient.ticking(null);
	}

	@Inject(method = "isJumping", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$jumping(CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(SteamThrustClient.jumping());
	}
}
