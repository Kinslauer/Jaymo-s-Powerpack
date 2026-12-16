package com.jaymospowers.rig.mixin;

import com.jaymospowers.rig.RigOctoArms;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (Andy's nanite suit pick f2) Currents don't carry an Octo Core wearer whose arms are out and planted (or holding them on a wall). */
@Mixin(Player.class)
public abstract class RigOctoCurrentMixin {
	@Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$octoBraced(final CallbackInfoReturnable<Boolean> cir) {
		final Player self = (Player) (Object) this;
		if (RigOctoArms.bracing(self) && (self.onGround() || RigOctoArms.hanging(self))) {
			cir.setReturnValue(false);
		}
	}
}
