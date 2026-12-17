package com.jaymoskingdoms.mixin.gritshell;

import com.jaymoskingdoms.gritshell.ShellHiding;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hiding in the Shell: no jumping, and nothing shoves you about. */
@Mixin(LivingEntity.class)
abstract class HidingStillMixin {
	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noJumpHiding(CallbackInfo ci) {
		if ((Object) this instanceof Player player && ShellHiding.hiding(player)) {
			ci.cancel();
		}
	}

	@Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$unpushedHiding(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Player player && ShellHiding.hiding(player)) {
			cir.setReturnValue(false);
		}
	}
}
