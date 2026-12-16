package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * TaCZ (GPL-3.0, shipped unchanged, nothing of it copied) looks through a shooter's inventory, slot by slot, for rounds
 * that fit the gun: to say whether a reload can start, whether there's any ammo, and to take the rounds out. Each slot it
 * reads is shown to it through {@link TaczFlintlocks#asTaczAmmo}, so WeaponMod's bullet (the Musket Round, which Kingdoms
 * hands out) counts as our musket ball and loads our muskets and pistols from wherever it is on you; what's taken out of
 * the slot is still the bullet. Andy, 2026-12-15. The HUD's count and the client's own check are in the client mixins.
 * Skipped when TaCZ isn't there or its code has changed.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.api.item.gun.AbstractGunItem", remap = false)
abstract class TaczBulletAmmoMixin {
	/** Whether a reload can start, and whether there's any ammo (both static lambdas over the shooter's inventory). */
	@ModifyExpressionValue(method = {"lambda$canReload$0", "lambda$hasInventoryAmmo$0"}, require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jaymospowers$bulletAsBall(ItemStack slot) {
		return TaczFlintlocks.asTaczAmmo(slot);
	}

	/** Taking the rounds out for a reload. */
	@ModifyExpressionValue(method = "findAndExtractInventoryAmmo", require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$bulletAsBallTaken(ItemStack slot) {
		return TaczFlintlocks.asTaczAmmo(slot);
	}
}
