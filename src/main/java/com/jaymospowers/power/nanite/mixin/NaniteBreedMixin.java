package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Two nanite parents always have a nanite baby (one nanite parent: half the time). */
@Mixin(Animal.class)
public abstract class NaniteBreedMixin {
	@ModifyExpressionValue(method = "spawnChildFromBreeding", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/animal/Animal;getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/AgeableMob;"))
	private AgeableMob nanotech$naniteBaby(final AgeableMob baby, @Local(argsOnly = true) final ServerLevel level,
		@Local(argsOnly = true) final Animal partner) {
		final Animal self = (Animal) (Object) this;
		if (baby != null) {
			final int parents = (NaniteMobs.is(self) ? 1 : 0) + (NaniteMobs.is(partner) ? 1 : 0);
			if (parents == 2 || parents == 1 && self.getRandom().nextBoolean()) {
				NaniteMobs.set(baby, true);
			}
		}
		return baby;
	}
}
