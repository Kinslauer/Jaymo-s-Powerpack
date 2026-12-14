package com.jaymospowers.mixin;

import com.jaymospowers.core.wet.ArmourWashing;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Right-clicking armour puts it on only while sneaking; otherwise, at water, it's washed ({@link ArmourWashing}). */
@Mixin(Equippable.class)
abstract class ArmourWashEquipMixin {
	@Shadow
	@Final
	private EquipmentSlot slot;

	@Inject(method = "swapWithEquipmentSlot", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$sneakToWear(ItemStack stack, Player player, CallbackInfoReturnable<InteractionResult> cir) {
		if (this.slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
			return;
		}
		InteractionResult result = ArmourWashing.rightClick(stack, player);
		if (result != null) {
			cir.setReturnValue(result);
		}
	}
}
