package com.jaymoskitchen.pw.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a bash or a shield bang is held, the click doesn't swing and holding it doesn't dig; with the guard key held, right
 * click is the kick's. Ahead of the default priority so nothing else takes the click first.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class HeldInputMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$heldClick(CallbackInfoReturnable<Boolean> cir) {
		if (jaymoskitchen$locks((Minecraft)(Object)this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$heldAttack(boolean down, CallbackInfo ci) {
		if (jaymoskitchen$locks((Minecraft)(Object)this)) {
			ci.cancel();
		}
	}

	/** With the guard key held, right click is the kick's ({@code BashClient}): held, it uses nothing either. */
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$kickUse(CallbackInfo ci) {
		if (com.jaymoskitchen.pw.client.combat.BashClient.ownsUse((Minecraft)(Object)this)) {
			ci.cancel();
		}
	}

	/** A finisher, a bash or a shield bang held has the attack key (Powers' other holds aren't in Kitchen). */
	private static boolean jaymoskitchen$locks(Minecraft minecraft) {
		return com.jaymoskitchen.pw.client.finisher.FinisherClient.holdsAttack(minecraft) || com.jaymoskitchen.pw.client.combat.ShieldBangClient.holdsAttack(minecraft)
			|| com.jaymoskitchen.pw.client.combat.BashClient.holdsAttack(minecraft);
	}
}
