package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.seas.Schools;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.fish.AbstractSchoolingFish;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A schooling fish the world spawns on its own and that leads its pack has its school filled out ({@link Schools}). */
@Mixin(AbstractSchoolingFish.class)
abstract class SchoolSpawnMixin {
	@Inject(method = "finalizeSpawn", at = @At("RETURN"))
	private void jaymoskingdoms$fillSchool(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData given, CallbackInfoReturnable<SpawnGroupData> cir) {
		Schools.spawned((AbstractSchoolingFish)(Object)this, reason, given, cir.getReturnValue());
	}
}
