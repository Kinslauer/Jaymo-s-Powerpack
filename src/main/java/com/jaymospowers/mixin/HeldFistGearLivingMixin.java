package com.jaymospowers.mixin;

import com.jaymospowers.boxing.BoxingGear;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.BiConsumer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Boxing's fist gear in a player's hand is only an item (Andy, 2026-12-18): its damage, speed and armour come with it
 * strapped on a wrist ({@code boxing/Wrists}, {@code baubles/HandPlace#tick}), never held. Anyone else holds a pair and
 * fights with them held, so theirs stay. Both the putting on and the taking off of a held item's numbers skip it alike.
 */
@Mixin(LivingEntity.class)
abstract class HeldFistGearLivingMixin {
	@WrapOperation(method = {"collectEquipmentChanges", "stopLocationBasedEffects"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;forEachModifier(Lnet/minecraft/world/entity/EquipmentSlot;Ljava/util/function/BiConsumer;)V"))
	private void jaymospowers$notHeldFistGear(ItemStack stack, EquipmentSlot slot, BiConsumer<?, ?> consumer, Operation<Void> original) {
		if ((Object) this instanceof Player && slot.getType() == EquipmentSlot.Type.HAND && BoxingGear.strapsOn(stack)) {
			return;
		}
		original.call(stack, slot, consumer);
	}
}
