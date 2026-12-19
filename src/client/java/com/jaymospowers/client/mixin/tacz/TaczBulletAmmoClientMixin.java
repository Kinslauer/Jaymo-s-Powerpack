package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.armory.TaczFlintlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The client's side of {@code mixin/tacz/TaczBulletAmmoMixin}: TaCZ's HUD counts the rounds you carry for the gun in
 * hand, and its animations ask whether there's any to load, each looking at your inventory slot by slot. A WeaponMod
 * bullet counts as our musket ball there too, and any nugget or musket round as our handgonne's and arquebus's loose
 * balls (a nugget as the blunderbuss's shot) while you've gunpowder to go with it ({@link TaczFlintlocks#asTaczAmmo(ItemStack, ItemStack)}). Skipped when TaCZ isn't there or its
 * code has changed.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.gui.overlay.GunHudOverlay", remap = false)
abstract class TaczBulletAmmoClientMixin {
	@ModifyExpressionValue(method = "handleInventoryAmmo", require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;getItem(I)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jaymospowers$bulletAsBall(ItemStack slot, @Local(argsOnly = true) ItemStack gun,
		@Local(argsOnly = true) Inventory inventory) {
		// (an early gun counts its shot only while there's powder to go with it)
		if (TaczFlintlocks.early(gun) && !TaczFlintlocks.hasPowder(inventory.player)) {
			return ItemStack.EMPTY;
		}
		return TaczFlintlocks.asTaczAmmo(slot, gun, inventory.player);
	}
}
