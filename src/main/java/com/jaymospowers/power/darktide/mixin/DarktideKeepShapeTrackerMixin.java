package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktidePower;
import net.minecraft.world.entity.ConversionTracker;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The slow conversions (a zombie drowning, a skeleton freezing, a husk soaking) never start on a risen shadow or a hollow,
 * so their sound isn't played over and over at a conversion {@code DarktideKeepShapeMixin} would refuse anyway.
 */
@Mixin(ConversionTracker.class)
abstract class DarktideKeepShapeTrackerMixin {
	@Shadow
	@Final
	private Mob mob;

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$risenNoConversion(CallbackInfo ci) {
		if (!this.mob.level().isClientSide() && DarktidePower.keepsShape(this.mob)) {
			ci.cancel();
		}
	}
}
