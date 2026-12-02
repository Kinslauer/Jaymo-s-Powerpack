package com.jaymospowers.power.arsenal.mixin;

import com.jaymospowers.power.arsenal.ArsenalFar;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A charged shot of the Far stance (arrow, bolt, trident) lands: a full one goes off like TNT (ArsenalFar#hit). */
@Mixin(AbstractArrow.class)
abstract class ArsenalArrowMixin {
	@Inject(method = "onHitEntity", at = @At("TAIL"))
	private void jaymospowers$farHitEntity(EntityHitResult hit, CallbackInfo ci) {
		ArsenalFar.hit((AbstractArrow) (Object) this, hit.getLocation());
	}

	@Inject(method = "onHitBlock", at = @At("TAIL"))
	private void jaymospowers$farHitBlock(BlockHitResult hit, CallbackInfo ci) {
		ArsenalFar.hit((AbstractArrow) (Object) this, hit.getLocation());
	}
}
