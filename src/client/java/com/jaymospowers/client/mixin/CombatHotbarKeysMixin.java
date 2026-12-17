package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.FightingClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-17): "when you enter combat mode your previous skills now go on your 1-9". In combat mode the number keys
 * never change the hotbar's slot: a number with a skill on it fires the skill (Kingdoms' {@code CombatBar} hands them to
 * Spell Engine's bar), and one with nothing on it does nothing. Out of combat mode they are the hotbar's, as ever.
 */
@Mixin(Minecraft.class)
abstract class CombatHotbarKeysMixin {
	@WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"), require = 0)
	private void jaymospowers$numbersInCombat(Inventory inventory, int slot, Operation<Void> original) {
		if (!FightingClient.active()) {
			original.call(inventory, slot);
		}
	}
}
