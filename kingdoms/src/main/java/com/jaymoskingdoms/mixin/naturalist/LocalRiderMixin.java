package com.jaymoskingdoms.mixin.naturalist;

import com.jaymoskingdoms.world.animals.AnimalMeet;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {"com.crispytwig.naturalist.world.entity.animal.elephant.Elephant",
	"com.crispytwig.naturalist.world.entity.animal.giraffe.Giraffe",
	"com.crispytwig.naturalist.world.entity.animal.ostrich.Ostrich"}, remap = false)
abstract class LocalRiderMixin {
	@Inject(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), remap = false)
	private void jaymoskingdoms$ride(Vec3 movement, CallbackInfo ci) {
		AnimalMeet.steer((TamableAnimal)(Object)this);
	}
}
