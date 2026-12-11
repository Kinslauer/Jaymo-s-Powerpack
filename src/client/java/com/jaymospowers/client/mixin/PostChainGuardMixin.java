package com.jaymospowers.client.mixin;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.PostEffectGuard;
import java.util.Set;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A post chain that fails to compile makes vanilla "recover" by dropping resource packs and leaving the world. One of
 * ours failing (a shader pack swapping the core shaders, a driver) must never do that: the effect is switched off until
 * the next resource reload instead ({@link PostEffectGuard}), as Kitchen does in Vanilla+.
 */
@Mixin(ShaderManager.class)
abstract class PostChainGuardMixin {
	/** Ours being built just now, or null. */
	@Unique
	private static @Nullable Identifier jaymospowers$building;

	@Inject(method = "getPostChain", at = @At("HEAD"))
	private void jaymospowers$markOurs(Identifier id, Set<Identifier> targets, CallbackInfoReturnable<PostChain> cir) {
		jaymospowers$building = JaymosPowers.MOD_ID.equals(id.getNamespace()) ? id : null;
	}

	@Inject(method = "getPostChain", at = @At("RETURN"))
	private void jaymospowers$clearOurs(Identifier id, Set<Identifier> targets, CallbackInfoReturnable<PostChain> cir) {
		if (jaymospowers$building != null && cir.getReturnValue() == null) {
			PostEffectGuard.failed(jaymospowers$building);
		}
		jaymospowers$building = null;
	}

	@Inject(method = "tryTriggerRecovery", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noRecoveryForOurs(Exception error, CallbackInfo ci) {
		if (jaymospowers$building != null) {
			ci.cancel();
		}
	}
}
