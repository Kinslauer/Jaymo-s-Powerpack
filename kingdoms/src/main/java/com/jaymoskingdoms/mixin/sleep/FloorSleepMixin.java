package com.jaymoskingdoms.mixin.sleep;

import com.jaymoskingdoms.FloorSleep;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * One asleep on the floor ({@link FloorSleep}) has no bed: vanilla would get them up for want of one, and the way they lie
 * comes from {@link FloorSleep#FLOOR} instead of a bed's facing (the body drawn lying, the view from the pillow).
 */
@Mixin(LivingEntity.class)
abstract class FloorSleepMixin {
	@Inject(method = "checkBedExists", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$floorIsBed(CallbackInfoReturnable<Boolean> cir) {
		if (((LivingEntity) (Object) this).hasAttached(FloorSleep.FLOOR)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$floorWay(CallbackInfoReturnable<Direction> cir) {
		Integer way = ((LivingEntity) (Object) this).getAttached(FloorSleep.FLOOR);
		if (way != null && ((LivingEntity) (Object) this).isSleeping()) {
			cir.setReturnValue(Direction.from2DDataValue(way));
		}
	}
}
