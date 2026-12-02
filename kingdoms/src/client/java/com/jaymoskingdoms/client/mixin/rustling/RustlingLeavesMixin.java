package com.jaymoskingdoms.client.mixin.rustling;

import com.jaymoskingdoms.client.compat.RustlingLeaves;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Rustling Leaves (MIT; optional, shipped unchanged) follows our wind and Kitchen's seasons ({@link RustlingLeaves}). Its
 * leaf manager picks a world wind in {@code windSource()} and sets the season once a second in {@code updateSeason};
 * both are private, so they're hooked here. Applied only with the mod installed, and does nothing if a method is gone.
 */
@Pseudo
@Mixin(targets = "com.pockyl.rustling_leaves.client.LeafManager", remap = false)
abstract class RustlingLeavesMixin {
	@SuppressWarnings({"rawtypes", "unchecked"})
	@Inject(method = "windSource", at = @At("RETURN"), cancellable = true, require = 0)
	private static void jaymoskingdoms$ourWind(CallbackInfoReturnable cir) {
		Object theirs = cir.getReturnValue();
		Object ours = RustlingLeaves.wind(theirs);
		if (ours != theirs) {
			cir.setReturnValue(ours);
		}
	}

	@Inject(method = "updateSeason", at = @At("TAIL"), require = 0)
	private static void jaymoskingdoms$ourSeason(Vec3 camera, CallbackInfo ci) {
		RustlingLeaves.season(camera);
	}
}
