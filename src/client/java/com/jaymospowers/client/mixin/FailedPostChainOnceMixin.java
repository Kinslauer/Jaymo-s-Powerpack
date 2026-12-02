package com.jaymospowers.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (2026-12-02) A post effect (a full-screen shader pass) that fails to compile is tried once per resource load, not
 * every frame.
 * <p>
 * Vanilla already remembers a failed post effect until the next resource reload. Remove Reloading Screen catches the
 * failure first (so a pack mid-reload isn't marked broken for good) and hands back "nothing" without remembering it, and
 * it does that outside reloads too: so a broken post effect was compiled again, and logged again (~60 lines), every
 * frame. Living Horizons' world light did that until Prism stopped reading the log (see {@link ShaderReservedWordMixin}
 * for its cause). This remembers the failure for this cache, which the game replaces on every resource reload (F3+T or
 * a pack change), so a fixed pack still gets its fresh try then.
 */
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$PostChainCache")
abstract class FailedPostChainOnceMixin {
	@Unique
	private final Set<Identifier> jaymospowers$failed = new HashSet<>();

	@Inject(method = "getOrLoadPostChain", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$skipKnownFailure(Identifier id, Set<Identifier> allowedTargets, CallbackInfoReturnable<PostChain> cir) {
		if (this.jaymospowers$failed.contains(id)) {
			cir.setReturnValue(null);
		}
	}

	@WrapMethod(method = "loadPostChain")
	private PostChain jaymospowers$rememberFailure(Identifier id, Set<Identifier> allowedTargets, Operation<PostChain> original) {
		try {
			return original.call(id, allowedTargets);
		} catch (Exception e) {
			this.jaymospowers$failed.add(id);
			throw e;
		}
	}
}
