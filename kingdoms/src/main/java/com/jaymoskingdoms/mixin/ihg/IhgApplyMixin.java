package com.jaymoskingdoms.mixin.ihg;

import com.jaymoskingdoms.HairLooks;
import de.immersivehairgrowth.data.HairState;
import de.immersivehairgrowth.network.ApplyHairC2S;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What Immersive Hair Growth's editor picks goes to our hair ({@link HairLooks#apply}): the creator's Hair page and the
 * tailor's chair are the only places it changes anything. Its own handling (its hair data, its items) never runs.
 */
@Mixin(ApplyHairC2S.class)
abstract class IhgApplyMixin {
	@Shadow
	@Final
	private HairState.Request request;
	@Shadow
	@Final
	private UUID target;

	@Inject(method = "handle", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$ours(ServerPlayNetworking.Context ctx, CallbackInfo ci) {
		ci.cancel();
		HairLooks.apply(ctx.player(), this.request, this.target);
	}
}
