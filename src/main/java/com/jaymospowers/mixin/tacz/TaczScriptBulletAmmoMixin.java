package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** TaCZ's gun scripts ask whether there's ammo to use the same way: a WeaponMod bullet counts there too ({@link TaczBulletAmmoMixin}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI", remap = false)
abstract class TaczScriptBulletAmmoMixin {
	@ModifyExpressionValue(method = "lambda$hasAmmoToConsume$0", require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$bulletAsBall(ItemStack slot) {
		return TaczFlintlocks.asTaczAmmo(slot);
	}
}
