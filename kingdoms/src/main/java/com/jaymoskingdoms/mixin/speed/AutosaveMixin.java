package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.SpreadSave;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The autosave is spread over a few seconds ({@link SpreadSave}); every other save is all at once and ends it. */
@Mixin(MinecraftServer.class)
abstract class AutosaveMixin {
	@WrapOperation(method = "autoSave", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;saveEverything(ZZZ)Z"))
	private boolean jaymoskingdoms$spread(MinecraftServer server, boolean silent, boolean flush, boolean force, Operation<Boolean> original) {
		return SpreadSave.autosave(server, () -> original.call(server, silent, flush, force));
	}

	@Inject(method = "saveAllChunks", at = @At("HEAD"))
	private void jaymoskingdoms$allAtOnce(CallbackInfoReturnable<Boolean> cir) {
		SpreadSave.savingEverything();
	}
}
