package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The combat's stun ({@link DarktideStatus}): a stunned mob thinks nothing and stops walking, but still falls and can still be shoved. */
@Mixin(Mob.class)
abstract class MobStunMixin {
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$combatStun(CallbackInfo ci) {
		Mob self = (Mob) (Object) this;
		if (DarktideStatus.stunned(self)) {
			self.getNavigation().stop();
			self.setXxa(0.0F);
			self.setYya(0.0F);
			self.setZza(0.0F);
			self.setJumping(false);
			ci.cancel();
		}
	}
}
