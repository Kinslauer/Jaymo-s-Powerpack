package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.BetterCombatBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.ShowTradesToPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An idle villager with a player by them shows their trades, and empties their hand every tick to do it. One who fights on
 * Powers' strokes, and a guard or an encounter's fighter standing by with a weapon out ({@link BetterCombatBridge#keepsWeapon}),
 * keeps it and shows nothing: emptied in the moment before a fight, they came at you with bare hands.
 */
@Mixin(ShowTradesToPlayer.class)
abstract class ShowTradesWeaponMixin {
	@Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;)Z",
		at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$notInABout(ServerLevel level, Villager villager, CallbackInfoReturnable<Boolean> cir) {
		if (BetterCombatBridge.keepsWeapon(villager)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "canStillUse(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;J)Z",
		at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$boutBegun(ServerLevel level, Villager villager, long time, CallbackInfoReturnable<Boolean> cir) {
		if (BetterCombatBridge.keepsWeapon(villager)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "clearHeldItem", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$weaponStays(Villager villager, CallbackInfo ci) {
		if (BetterCombatBridge.keepsWeapon(villager)) {
			ci.cancel();
		}
	}
}
