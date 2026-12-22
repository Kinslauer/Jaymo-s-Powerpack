package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobTricks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A nanite drowned's trident leaves nanites in what it hits (see mob.NaniteMobTricks). */
@Mixin(ThrownTrident.class)
public abstract class NaniteTridentMixin {
	@Inject(method = "onHitEntity", at = @At("TAIL"))
	private void nanotech$coat(final EntityHitResult hit, final CallbackInfo ci) {
		final ThrownTrident self = (ThrownTrident) (Object) this;
		if (self.level() instanceof ServerLevel level) {
			NaniteMobTricks.tridentHit(level, self, hit.getEntity());
		}
	}
}
