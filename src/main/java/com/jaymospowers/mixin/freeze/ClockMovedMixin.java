package com.jaymospowers.mixin.freeze;

import com.jaymospowers.core.DayTimeCache;
import net.minecraft.world.clock.ServerClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link DayTimeCache} that the server's clocks moved: their tick (once a server tick, before any level ticks),
 * every set, add, time-marker move, pause or rate change (all go through {@code modifyClock}), and loading them.
 */
@Mixin(ServerClockManager.class)
abstract class ClockMovedMixin {
	@Inject(method = {"tick()V", "modifyClock(Lnet/minecraft/core/Holder;Ljava/util/function/Consumer;)V",
		"init(Lnet/minecraft/server/MinecraftServer;)V"}, at = @At("TAIL"))
	private void jaymospowers$clocksMoved(CallbackInfo ci) {
		DayTimeCache.clocksMoved();
	}
}
