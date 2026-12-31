package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.world.animals.Breeds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Two different breeds of dog give their crossbreed ({@link Breeds#bred}). */
@Mixin(Wolf.class)
abstract class WolfBreedMixin {
	@Inject(method = "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/animal/wolf/Wolf;",
		at = @At("RETURN"))
	private void jaymoskingdoms$crossbreed(ServerLevel level, AgeableMob partner, CallbackInfoReturnable<Wolf> cir) {
		Breeds.bred(level, (Wolf)(Object)this, partner, cir.getReturnValue());
	}
}
