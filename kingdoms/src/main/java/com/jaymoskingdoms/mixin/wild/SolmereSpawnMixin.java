package com.jaymoskingdoms.mixin.wild;

import com.jaymoskingdoms.wild.SolmereBeasts;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A beast born on Solmere's wild islands is hardier than its kind at home ({@link SolmereBeasts#spawned}). */
@Mixin(Mob.class)
abstract class SolmereSpawnMixin {
	@Inject(method = "finalizeSpawn", at = @At("RETURN"))
	private void jaymoskingdoms$hardy(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData data,
		CallbackInfoReturnable<SpawnGroupData> cir) {
		SolmereBeasts.spawned((Mob) (Object) this, reason);
	}
}
