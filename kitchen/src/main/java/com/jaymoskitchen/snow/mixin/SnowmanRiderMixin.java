package com.jaymoskitchen.snow.mixin;

import com.jaymoskitchen.snow.entity.SnowmanEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** On a snowman, Sneak doesn't get its rider down at once: the snowman lets them down itself, once it's clear Sneak wasn't for a key of their power. */
@Mixin(Player.class)
public class SnowmanRiderMixin {
	@Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$staysUp(CallbackInfoReturnable<Boolean> cir) {
		if (((Player)(Object)this).getVehicle() instanceof SnowmanEntity) {
			cir.setReturnValue(false);
		}
	}
}
