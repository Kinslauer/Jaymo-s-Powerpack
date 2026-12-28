package com.jaymospowers.fight.testmixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Tests' zombies and husks are all made grown. One in twenty would be a baby, and some of those come riding a chicken: made
 * grown by the test it's still up there, and nobody can grab, trip or throw a rider.
 */
@Mixin(Zombie.class)
abstract class GrownDeadMixin {
	@ModifyReturnValue(method = "getSpawnAsBabyOdds", at = @At("RETURN"))
	private static boolean jaymospowers$grown(boolean baby) {
		return false;
	}
}
