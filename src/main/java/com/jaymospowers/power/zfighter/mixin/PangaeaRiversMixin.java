package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.pangaea.PangaeaHeights;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dynamic Waters' rivers ran where the old land was: none of their banks, logs and water while the joined land is dressed. */
@Pseudo
@Mixin(targets = "com.AdamNew.dynamicwaters.HydrologyManager", remap = false)
abstract class PangaeaRiversMixin {
	@Inject(method = "riversIn(Lnet/minecraft/world/level/Level;)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$none(Level level, CallbackInfoReturnable<Boolean> cir) {
		if (PangaeaHeights.dressing()) {
			cir.setReturnValue(false);
		}
	}
}
