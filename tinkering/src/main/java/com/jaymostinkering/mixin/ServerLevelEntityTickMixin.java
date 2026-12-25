package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.tick.EntityTickEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Posts NeoForge's entity tick events around each entity's tick on the server */
@Mixin(ServerLevel.class)
public abstract class ServerLevelEntityTickMixin {
  @WrapOperation(method = "tickNonPassenger", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;tick()V"))
  private void jaymostinkering$tickEvents(Entity entity, Operation<Void> original) {
    if (!NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(entity)).isCanceled()) {
      original.call(entity);
      NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(entity));
    }
  }

  @WrapOperation(method = "tickPassenger", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;rideTick()V"))
  private void jaymostinkering$rideTickEvents(Entity entity, Operation<Void> original) {
    if (!NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(entity)).isCanceled()) {
      original.call(entity);
      NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(entity));
    }
  }
}
