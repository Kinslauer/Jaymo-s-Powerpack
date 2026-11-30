package com.jaymospowers.mixin.smoothsail;

import com.bawnorton.mixinsquared.TargetHandler;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Smooth Sail (CC0, Armaninyow) on a dedicated server. Its jar says it runs on both sides, but its three boat hooks
 * (the head and tail of {@code AbstractBoat.tick}, and {@code clampRotation}) read {@code SmoothSailClient} and
 * {@code Minecraft} first thing, and a server has neither: the first boat to tick there threw
 * {@code NoClassDefFoundError} (.../hud/HudElement) and took the Deck's server down (2026-11-30). On a dedicated server
 * those three hooks are skipped, so the boat ticks as vanilla's; in singleplayer and on clients they run as before. The
 * steering they smooth is the local player's own, so a server loses nothing by it. Nothing of Smooth Sail is copied.
 * Without Smooth Sail the target handlers are absent and this applies to nothing ({@code defaultRequire: 0}).
 */
@Mixin(value = AbstractBoat.class, priority = 1500)
public class SmoothSailServerMixin {
	@Unique
	private static final String MIXIN = "com.armaninyow.smoothsail.mixin.BoatSteeringMixin";

	@TargetHandler(mixin = MIXIN, name = "smoothsail$tickHead", prefix = "handler")
	@Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noTickHeadOnServer(CallbackInfo originalCi, CallbackInfo ci) {
		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
			ci.cancel();
		}
	}

	@TargetHandler(mixin = MIXIN, name = "smoothsail$tickTail", prefix = "handler")
	@Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noTickTailOnServer(CallbackInfo originalCi, CallbackInfo ci) {
		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
			ci.cancel();
		}
	}

	@TargetHandler(mixin = MIXIN, name = "smoothsail$clampRotation", prefix = "handler")
	@Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noClampOnServer(Entity entity, CallbackInfoReturnable<Float> originalCir, CallbackInfo ci) {
		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
			ci.cancel();
		}
	}
}
