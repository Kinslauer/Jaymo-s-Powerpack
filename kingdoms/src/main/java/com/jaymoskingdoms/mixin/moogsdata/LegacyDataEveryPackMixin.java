package com.jaymoskingdoms.mixin.moogsdata;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Moog's Structure Lib rewrites 1.21-shaped data into 26.3's shape as the server reads it (block states' "Name" to
 * "id", spawn overrides' minCount/maxCount to "count", loot "function"/"conditions" to "type"/"condition"). From 4.1 it
 * does that only for packs whose mod depends on Structure Lib, so loot tables of our own mods and of about seventeen
 * others in the pack (Homesteads, Repurposed Structures, CTOV, Country Roads, Bear Minimum and more) stopped
 * loading. This hands every pack to the rewrite again, as before 4.1. It only touches files still in the old shape.
 */
@Pseudo
@Mixin(targets = "com.finndog.moogs_structures.compat.LegacyDataUpgrader", remap = false)
abstract class LegacyDataEveryPackMixin {
	@Inject(method = "isMoogPack", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$everyPack(String packId, CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(true);
	}
}
