package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.client.compat.ComboClashClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * A blow out of a dash starts at full, with no fade in from the last pose ({@link ComboClashClient#fadeIn}); and a motion
 * giving way (a dash's to a blow's) is dropped in one frame, as Combo Clash itself does (Andy, 2026-12-03: "dont try to
 * blend it ... 'animation cancelling' for a reason"). Combo Clash is "Combo Clash" by HanHoYoung, shipped unmodified;
 * nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.CombatAnim", remap = false)
abstract class CombatAnimMixin {
	@WrapOperation(method = "play(Lnet/minecraft/client/player/AbstractClientPlayer;Ljava/lang/String;F)V",
		at = @At(value = "INVOKE", target = "Lcom/comboclash/client/anim/AnimState;play(Lcom/comboclash/client/anim/BedrockAnimation;Ljava/lang/String;Ljava/lang/String;IF)V"))
	private static void jaymospowers$cutIn(@Coerce Object state, @Coerce Object animation, String name, String next, int fade, float speed,
		Operation<Void> original, AbstractClientPlayer player, String clip, float rate) {
		original.call(state, animation, name, next, ComboClashClient.fadeIn(player, fade), speed);
	}
}
