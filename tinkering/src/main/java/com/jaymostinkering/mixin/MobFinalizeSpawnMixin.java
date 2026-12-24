package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.event.entity.living.FinalizeSpawnEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Remembers that a mob was readied for spawning, so {@link FinalizeSpawnEvent} can go out once it joins the level,
 * after its whole readying (its natural gear included) has run.
 */
@Mixin(Mob.class)
public abstract class MobFinalizeSpawnMixin implements FinalizeSpawnEvent.Pending {
  @Unique
  @Nullable
  private FinalizeSpawnEvent jaymostinkering$pendingFinalize;

  @Inject(method = "finalizeSpawn", at = @At("HEAD"))
  private void jaymostinkering$rememberFinalize(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data, CallbackInfoReturnable<SpawnGroupData> cir) {
    if (jaymostinkering$pendingFinalize == null) {
      jaymostinkering$pendingFinalize = new FinalizeSpawnEvent((Mob) (Object) this, level, difficulty, reason, data);
    }
  }

  @Override
  @Nullable
  public FinalizeSpawnEvent jaymostinkering$takePendingFinalize() {
    FinalizeSpawnEvent event = jaymostinkering$pendingFinalize;
    jaymostinkering$pendingFinalize = null;
    return event;
  }
}
