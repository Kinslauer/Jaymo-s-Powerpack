package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** TaCZ's gun animations ask whether there's ammo to load: a WeaponMod bullet counts there too (and any nugget for our early guns, or the blunderbuss with powder on you) ({@link TaczBulletAmmoClientMixin}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.animation.statemachine.GunAnimationStateContext", remap = false)
abstract class TaczBulletAmmoAnimMixin {
	@Shadow(remap = false)
	private ItemStack currentGunItem;

	@ModifyExpressionValue(method = "lambda$hasAmmoToConsume$1", require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$bulletAsBall(ItemStack slot) {
		return TaczFlintlocks.asTaczAmmo(slot, this.currentGunItem, net.minecraft.client.Minecraft.getInstance().player);
	}
}
