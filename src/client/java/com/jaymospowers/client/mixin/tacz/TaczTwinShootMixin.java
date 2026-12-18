package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TwinGunsClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pistols in both hands take turns on your side ({@link TwinGunsClient}): the off hand's turn is fired by us. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerShoot", remap = false)
abstract class TaczTwinShootMixin {
	@Shadow(remap = false)
	@Final
	private LocalPlayer player;

	@Inject(method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void jaymospowers$offHandsTurn(CallbackInfoReturnable<Object> cir) {
		Object result = TwinGunsClient.shooting(this.player);
		if (result != null) {
			cir.setReturnValue(result);
		}
	}

	@Inject(method = "shoot()Lcom/tacz/guns/api/entity/ShootResult;", at = @At("RETURN"), require = 0, remap = false)
	private void jaymospowers$thenTheOther(CallbackInfoReturnable<Object> cir) {
		TwinGunsClient.shot(this.player, cir.getReturnValue());
	}
}
