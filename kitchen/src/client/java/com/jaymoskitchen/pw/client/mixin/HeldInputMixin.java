package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.CombatModeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a bash or a shield bang is held, the click doesn't swing and holding it doesn't dig; with the guard key held, right
 * click is the kick's. A heavy charging in combat mode has the arm ({@code CombatModeClient#armCharging}): holding attack
 * digs no block, and right click uses, places and opens nothing till it's let go. Ahead of the default priority so nothing
 * else takes the click first.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class HeldInputMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$heldClick(CallbackInfoReturnable<Boolean> cir) {
		Minecraft minecraft = (Minecraft)(Object)this;
		if (jaymoskitchen$locks(minecraft) || CombatModeClient.active()
			&& minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.BLOCK) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$heldAttack(boolean down, CallbackInfo ci) {
		Minecraft minecraft = (Minecraft)(Object)this;
		if (jaymoskitchen$locks(minecraft) || CombatModeClient.active()) {
			if (minecraft.gameMode != null && minecraft.gameMode.isDestroying()) {
				// (a block begun before the hold was caught stops cracking)
				minecraft.gameMode.stopDestroyBlock();
			}
			ci.cancel();
		}
	}

	/** With the guard key held, right click is the kick's ({@code BashClient}): held, it uses nothing either; nor while a heavy charges. */
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$kickUse(CallbackInfo ci) {
		Minecraft minecraft = (Minecraft)(Object)this;
		if (com.jaymoskitchen.pw.client.combat.BashClient.ownsUse(minecraft) || CombatModeClient.armCharging(minecraft)
			|| com.jaymoskitchen.pw.client.freerun.WeaponStabClient.owns(minecraft)) {
			ci.cancel();
		}
	}

	/**
	 * A finisher, a bash or a shield bang held has the attack key, and so does a fish or an animal hung by the tail (Powers'
	 * other holds aren't in Kitchen).
	 */
	private static boolean jaymoskitchen$locks(Minecraft minecraft) {
		return com.jaymoskitchen.pw.client.finisher.FinisherClient.holdsAttack(minecraft) || com.jaymoskitchen.pw.client.combat.ShieldBangClient.holdsAttack(minecraft)
			|| com.jaymoskitchen.pw.client.combat.BashClient.holdsAttack(minecraft) || com.jaymoskitchen.pw.client.TailHoldClient.active(minecraft);
	}
}
