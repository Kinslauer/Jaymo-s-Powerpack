package com.jaymoskitchen.pw.client.mixin;

import java.util.Set;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A post chain that fails to compile makes vanilla "recover" by dropping resource packs and leaving the world. One of
 * ours failing (another game version, a shader pack swapping the core shaders) must never do that: the effect is
 * switched off for the session instead (Vanilla+ kick, 2026-12-10).
 */
@Mixin(ShaderManager.class)
abstract class PostChainGuardMixin {
	@Unique
	private static boolean jaymoskitchen$ours;

	@Inject(method = "getPostChain", at = @At("HEAD"))
	private void jaymoskitchen$markOurs(Identifier id, Set<Identifier> targets, CallbackInfoReturnable<PostChain> cir) {
		jaymoskitchen$ours = "jaymoskitchen".equals(id.getNamespace());
	}

	@Inject(method = "getPostChain", at = @At("RETURN"))
	private void jaymoskitchen$clearOurs(Identifier id, Set<Identifier> targets, CallbackInfoReturnable<PostChain> cir) {
		if (jaymoskitchen$ours && cir.getReturnValue() == null) {
			com.jaymoskitchen.pw.client.combat.FieryFeedback.impactFailed();
		}
		jaymoskitchen$ours = false;
	}

	@Inject(method = "tryTriggerRecovery", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$noRecoveryForOurs(Exception error, CallbackInfo ci) {
		if (jaymoskitchen$ours) {
			ci.cancel();
		}
	}
}
