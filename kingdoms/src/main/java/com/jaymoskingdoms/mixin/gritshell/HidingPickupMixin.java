package com.jaymoskingdoms.mixin.gritshell;

import com.jaymoskingdoms.gritshell.ShellHiding;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pulled into the Shell, you pick nothing up. */
@Mixin(ItemEntity.class)
abstract class HidingPickupMixin {
	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noPickupHiding(Player player, CallbackInfo ci) {
		if (ShellHiding.hiding(player)) {
			ci.cancel();
		}
	}
}
