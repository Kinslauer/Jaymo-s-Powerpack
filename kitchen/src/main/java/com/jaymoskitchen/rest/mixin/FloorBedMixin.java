package com.jaymoskitchen.rest.mixin;

import com.jaymoskitchen.rest.LieDown;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * One lying on the floor ({@link LieDown}) has no bed: vanilla would get them up for want of one, and the way they lie comes
 * from {@link LieDown#FLOOR} instead of a bed's facing (the body drawn lying, the view from the pillow).
 */
@Mixin(LivingEntity.class)
abstract class FloorBedMixin {
	@Inject(method = "checkBedExists", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$floorIsBed(CallbackInfoReturnable<Boolean> cir) {
		if (((LivingEntity) (Object) this).hasAttached(LieDown.FLOOR)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$floorWay(CallbackInfoReturnable<Direction> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		Direction way = self.isSleeping() ? LieDown.way(self) : null;
		if (way != null) {
			cir.setReturnValue(way);
		}
	}
}
