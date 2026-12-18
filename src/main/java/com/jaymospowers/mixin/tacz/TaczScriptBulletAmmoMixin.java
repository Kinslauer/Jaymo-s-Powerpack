package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TaCZ's gun scripts ask whether there's ammo to use the same way: a WeaponMod bullet counts there too, and Kingdoms' gun
 * shot for our handgonne and arquebus ({@link TaczBulletAmmoMixin}). A reload's rounds are taken out through the script
 * too ({@code consumeAmmoFromPlayer}): when one goes into an early gun, so does a pinch of the shooter's gunpowder.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI", remap = false)
abstract class TaczScriptBulletAmmoMixin {
	@Shadow(remap = false)
	private LivingEntity shooter;
	@Shadow(remap = false)
	private ItemStack itemStack;

	@ModifyExpressionValue(method = "lambda$hasAmmoToConsume$0", require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$bulletAsBall(ItemStack slot) {
		return TaczFlintlocks.asTaczAmmo(slot, this.itemStack);
	}

	@Inject(method = "consumeAmmoFromPlayer", at = @At("RETURN"), require = 0)
	private void jaymospowers$powderToo(int needed, CallbackInfoReturnable<Integer> cir) {
		Integer taken = cir.getReturnValue();
		if (taken != null && taken > 0 && TaczFlintlocks.early(this.itemStack)) {
			TaczFlintlocks.takePowder(this.shooter);
		}
	}
}
