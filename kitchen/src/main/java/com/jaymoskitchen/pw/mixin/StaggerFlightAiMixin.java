package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.StaggerFlight;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A staggered mob running to heal or to die alone ({@link StaggerFlight}): its own mind (goals, targets, a brain's plans)
 * is held and it is steered instead, while its legs, eyes and jumps still work.
 */
@Mixin(Mob.class)
abstract class StaggerFlightAiMixin {
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$staggerFlight(CallbackInfo ci) {
		Mob self = (Mob) (Object) this;
		if (StaggerFlight.drives(self)) {
			StaggerFlight.steer(self);
			self.getNavigation().tick();
			self.getMoveControl().tick();
			self.getLookControl().tick();
			self.getJumpControl().tick();
			ci.cancel();
		}
	}
}
