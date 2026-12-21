package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.FightingClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.MouseHandler;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-17): combat mode "should free the scroll wheel for targeting and guarding". Only where the wheel would
 * turn the hotbar (everything that takes it first keeps it: the guard key's line, a gun's sights, Sneak's stances, the
 * Z Fighter's flight), in combat mode the hotbar keeps still and the wheel steps the guard's line instead
 * ({@code GuardLineScroll#wheel}; Andy, 2026-12-20: "remove scroll targeting of limbs ... now scroll shoulf change your
 * guards").
 */
@Mixin(MouseHandler.class)
abstract class CombatHotbarScrollMixin {
	@WrapOperation(method = "onScroll", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"), require = 0)
	private void jaymospowers$scrollInCombat(Inventory inventory, int slot, Operation<Void> original,
		@Local(argsOnly = true, ordinal = 0) double xOffset, @Local(argsOnly = true, ordinal = 1) double yOffset) {
		if (!FightingClient.active()) {
			original.call(inventory, slot);
			return;
		}
		// (Andy, 2026-12-20: "now scroll shoulf change your guards") the wheel steps the guard's line
		com.jaymospowers.client.combat.GuardLineScroll.wheel(yOffset != 0.0 ? yOffset : -xOffset);
	}
}
