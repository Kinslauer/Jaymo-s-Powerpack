package com.jaymospowers.client.mixin;

import com.jaymospowers.client.HeldInput;
import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.17.97, was FinisherAttackMixin; 0.17.129 every charge bar's) While a hold has the hands ({@link HeldInput}), the click
 * doesn't swing and holding it neither repeats Better Combat's swings (its hold-to-attack runs in {@code continueAttack}) nor
 * digs; held use still goes to the server, which counts its repeats as the hold, but the arm stays put. Ahead of the default
 * priority so Better Combat doesn't take the click first, as with the bomb glider.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class HeldInputMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$heldClick(CallbackInfoReturnable<Boolean> cir) {
		Minecraft minecraft = (Minecraft)(Object)this;
		if (HeldInput.locksAttack(minecraft) || com.jaymospowers.client.finisher.FinisherClient.press(minecraft) || com.jaymospowers.client.fight.FightModeClient.active()
			// (a stroke still goes, whatever stands behind it: only the dig is stopped)
			&& !com.jaymospowers.client.fight.SwingClient.claims(minecraft)
			&& minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.BLOCK) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$heldAttack(boolean down, CallbackInfo ci) {
		Minecraft minecraft = (Minecraft)(Object)this;
		if (HeldInput.locksAttack(minecraft) || com.jaymospowers.client.fight.FightModeClient.active()) {
			// Entering combat also aborts a dig started before the switch.
			if (minecraft.gameMode != null && minecraft.gameMode.isDestroying()) {
				minecraft.gameMode.stopDestroyBlock();
			}
			ci.cancel();
		}
	}

	/**
	 * With the guard key held, right click is the kick's ({@code BashClient}): held, it uses nothing either. While a heavy
	 * is held ({@code FightingClient#attackHeld}) the arm is the blow's: right click places, opens, eats and talks to
	 * nothing till it's let go. An off arm implant's click ({@code ArmToolsClient}) uses nothing either, nor Shift + right
	 * click while it's the spare's ({@code finisher.TakedownsClient}).
	 */
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$kickUse(CallbackInfo ci) {
		if (com.jaymospowers.client.finisher.TakedownsClient.ownsUse()
			|| com.jaymospowers.client.implant.ArmToolsClient.ownsUse((Minecraft)(Object)this)
			|| com.jaymospowers.client.freerun.WeaponStabClient.owns((Minecraft)(Object)this)) {
			ci.cancel();
		}
	}

	@WrapWithCondition(method = "startUseItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/LocalPlayer;swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z"))
	private boolean jaymospowers$heldUse(LocalPlayer player, InteractionHand hand, SwingAnimation animation, boolean sendToServer) {
		return !HeldInput.locksUseSwing();
	}
}
