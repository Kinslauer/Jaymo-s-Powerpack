package com.jaymospowers.tinkering.mixin;

import com.jaymospowers.tinkering.CrudeTools;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Whatever puts the game's stone or wooden tool in a living thing's hands or armour slots (a mob's spawn gear, a mod's
 * NPC kit, a dispenser) puts the Tinkers tool of its kind there instead, made for it ({@link CrudeTools}): its head from
 * the ground under it, its binding its own. Server side only; creative players are left alone.
 */
@Mixin(LivingEntity.class)
abstract class CrudeToolSlotMixin {
	@ModifyVariable(method = "setItemSlot", at = @At("HEAD"), argsOnly = true)
	private ItemStack jaymospowers$tinkersTool(ItemStack stack, EquipmentSlot slot) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.level().isClientSide() || !CrudeTools.wants(stack) || CrudeTools.leftAlone(self)) {
			return stack;
		}
		return CrudeTools.swap(stack, self);
	}
}
