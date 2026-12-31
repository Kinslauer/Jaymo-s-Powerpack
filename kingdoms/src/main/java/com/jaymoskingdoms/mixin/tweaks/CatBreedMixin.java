package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.world.animals.Breeds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.feline.Cat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Two different breeds of cat give their crossbreed ({@link Breeds#bred}). */
@Mixin(Cat.class)
abstract class CatBreedMixin {
	@Inject(method = "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/animal/feline/Cat;",
		at = @At("RETURN"))
	private void jaymoskingdoms$crossbreed(ServerLevel level, AgeableMob partner, CallbackInfoReturnable<Cat> cir) {
		Breeds.bred(level, (Cat)(Object)this, partner, cir.getReturnValue());
	}
}
