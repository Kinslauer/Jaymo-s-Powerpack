package com.jaymoskingdoms.mixin.gritshell;

import com.jaymoskingdoms.gritshell.ShellHiding;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player hiding in their Shell is a low, wide hump ({@link ShellHiding#HIDING}). */
@Mixin(Avatar.class)
abstract class HidingBodyMixin {
	@Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hidingBody(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
		if ((Object) this instanceof Player player && ShellHiding.hiding(player)) {
			cir.setReturnValue(ShellHiding.HIDING);
		}
	}
}
