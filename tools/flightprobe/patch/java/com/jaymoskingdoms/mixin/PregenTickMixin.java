package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.PregenPacing;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Looks after pre-generation each time the server's tick comes round. With nobody on for a minute the game returns from
 * its tick at once, before the end-of-tick event, while Chunky carries on: at the top it's reached either way.
 */
@Mixin(MinecraftServer.class)
abstract class PregenTickMixin {
	@Inject(method = "tickChildren", at = @At("HEAD"))
	private void jaymoskingdoms$pregen(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
		PregenPacing.tick((MinecraftServer) (Object) this);
	}
}
