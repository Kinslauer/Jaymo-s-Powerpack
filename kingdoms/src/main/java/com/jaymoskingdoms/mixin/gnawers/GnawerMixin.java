package com.jaymoskingdoms.mixin.gnawers;

import com.jaymoskingdoms.monsters.corpse.GnawerWays;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The gnawers and ghouls (Find a Way): a climber against a wall of up to four blocks counts as on a ladder, as a spider does
 * ({@link GnawerWays#climbing}); and one under the ground can't be picked, so no crosshair, arrow or swing finds it
 * ({@link GnawerWays#buried}).
 */
@Mixin(LivingEntity.class)
abstract class GnawerMixin {
	@Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$gnawerClimb(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Mob mob && GnawerWays.climbing(mob)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$buried(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Mob mob && GnawerWays.buried(mob)) {
			cir.setReturnValue(false);
		}
	}
}
