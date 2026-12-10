package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Pondering;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where a person's head goes ({@link Pondering#steer}): round as they think, ahead of the body as they walk. Set last, so it holds. */
@Mixin(LookControl.class)
abstract class PonderLookMixin {
	@Shadow
	@Final
	protected Mob mob;

	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymoskingdoms$ponder(CallbackInfo ci) {
		Pondering.steer(this.mob, (LookControl) (Object) this);
	}
}
