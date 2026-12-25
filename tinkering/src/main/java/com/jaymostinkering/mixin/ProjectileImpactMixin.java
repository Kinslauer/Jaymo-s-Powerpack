package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.ProjectileImpactEvent;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Posts NeoForge's projectile impact event before a projectile hits anything; cancelling lets it pass through */
@Mixin(Projectile.class)
public abstract class ProjectileImpactMixin {
  @Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$impactEvent(HitResult hit, CallbackInfoReturnable<ProjectileDeflection> cir) {
    if (hit.getType() != HitResult.Type.MISS && NeoForge.EVENT_BUS.post(new ProjectileImpactEvent((Projectile) (Object) this, hit)).isCanceled()) {
      cir.setReturnValue(ProjectileDeflection.NONE);
    }
  }
}
