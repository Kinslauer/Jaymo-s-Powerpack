package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TaCZ (GPL-3.0, shipped unchanged, nothing of it copied) looks through a shooter's inventory, slot by slot, for rounds
 * that fit the gun: to say whether a reload can start, whether there's any ammo, and to take the rounds out. Each slot it
 * reads is shown to it through {@link TaczFlintlocks#asTaczAmmo(ItemStack, ItemStack)}, so WeaponMod's bullet (the Musket
 * Round, which Kingdoms hands out) counts as our musket ball and loads our muskets and pistols from wherever it is on
 * you; what's taken out of the slot is still the bullet. Andy, 2026-12-15. Our handgonne and arquebus load the same way
 * from any nugget or a musket round, and only with a pinch of gunpowder on you too: without it a reload doesn't start
 * (the powder itself is taken as the round goes in, {@code TaczScriptBulletAmmoMixin}). Andy, 2026-12-18; any nugget,
 * and the blunderbuss from a nugget and a pinch of powder as well as from its shot, Andy, 2026-12-19. The HUD's count and the client's own check are in the client mixins. Skipped when TaCZ isn't there or its
 * code has changed.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.api.item.gun.AbstractGunItem", remap = false)
abstract class TaczBulletAmmoMixin {
	/** Whether a reload can start, and whether there's any ammo (both static lambdas over the shooter's inventory). */
	@ModifyExpressionValue(method = {"lambda$canReload$0", "lambda$hasInventoryAmmo$0"}, require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jaymospowers$bulletAsBall(ItemStack slot, @Local(argsOnly = true) ItemStack gun) {
		return TaczFlintlocks.asTaczAmmo(slot, gun);
	}

	/** Taking the rounds out for a reload. */
	@ModifyExpressionValue(method = "findAndExtractInventoryAmmo", require = 0,
		at = @At(value = "INVOKE", target = "Lcn/sh1rocu/tacz/util/itemhandler/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$bulletAsBallTaken(ItemStack slot, @Local(argsOnly = true) ItemStack gun) {
		return TaczFlintlocks.asTaczAmmoTaken(slot, gun);
	}

	/**
	 * An early gun doesn't start a reload without gunpowder on you; the Void Armory's flintlock is never reloaded (a spent
	 * one is dropped for a loaded one, power/arsenal/ArsenalFlintlock).
	 */
	@Inject(method = "canReload", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noPowderNoReload(LivingEntity shooter, ItemStack gun, CallbackInfoReturnable<Boolean> cir) {
		if (com.jaymospowers.power.arsenal.ArsenalFlintlock.isTacz(gun) || TaczFlintlocks.early(gun) && !TaczFlintlocks.hasPowder(shooter)) {
			cir.setReturnValue(false);
			return;
		}
		// (whose rounds the slot-by-slot look goes through: a blunderbuss counts a nugget only with powder on them)
		TaczFlintlocks.loading(gun, shooter);
	}

	@Inject(method = "canReload", at = @At("RETURN"), require = 0)
	private void jaymospowers$reloadLooked(LivingEntity shooter, ItemStack gun, CallbackInfoReturnable<Boolean> cir) {
		TaczFlintlocks.loading(null, null);
	}

	/** Nor has it any ammo to speak of without it. */
	@Inject(method = "hasInventoryAmmo", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noPowderNoAmmo(LivingEntity shooter, ItemStack gun, boolean needCheckAmmo, CallbackInfoReturnable<Boolean> cir) {
		if (needCheckAmmo && TaczFlintlocks.early(gun) && !TaczFlintlocks.hasPowder(shooter)) {
			cir.setReturnValue(false);
			return;
		}
		TaczFlintlocks.loading(gun, shooter);
	}

	@Inject(method = "hasInventoryAmmo", at = @At("RETURN"), require = 0)
	private void jaymospowers$ammoLooked(LivingEntity shooter, ItemStack gun, boolean needCheckAmmo, CallbackInfoReturnable<Boolean> cir) {
		TaczFlintlocks.loading(null, null);
	}
}
