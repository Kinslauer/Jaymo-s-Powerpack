package com.jaymospowers.mixin;

import com.jaymospowers.power.zfighter.incursion.Upfall;
import com.jaymospowers.power.zfighter.pangaea.PangaeaRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Under a falling world, arrows and thrown things fly flatter ({@link Upfall#shotDrop}); on the joined land they come down as its ground weighs ({@link PangaeaRules#weight}). */
@Mixin(Entity.class)
abstract class UpfallShotMixin {
	@Inject(method = "getGravity", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$flatter(CallbackInfoReturnable<Double> cir) {
		Entity shot = (Entity) (Object) this;
		if ((shot instanceof Projectile || shot instanceof ItemEntity) && cir.getReturnValueD() > 0.0) {
			double share = (shot instanceof Projectile ? Upfall.shotDrop(shot.level(), shot.getY()) : 1.0) * PangaeaRules.weight(shot);
			if (share != 1.0) {
				cir.setReturnValue(cir.getReturnValueD() * share);
			}
		}
	}
}
