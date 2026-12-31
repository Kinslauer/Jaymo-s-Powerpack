package com.jaymoskingdoms.testmixin;

import com.jaymoskingdoms.night.undead.RisenBodies;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Tests' zombies and husks all rise in the plain body: one in a few would have a coffin's lid that stops the blow a test
 * means to land from behind, or be frailer than it reckons with. A test that wants another body gives it ({@code RisenBodiesTests}).
 */
@Mixin(RisenBodies.class)
abstract class PlainDeadMixin {
	@ModifyExpressionValue(method = "loaded", at = @At(value = "INVOKE",
		target = "Lcom/jaymoskingdoms/night/undead/RisenBodies;roll(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/monster/zombie/Zombie;)Lcom/jaymoskingdoms/night/undead/RisenBodies$Body;"))
	private static RisenBodies.Body jaymoskingdoms$plain(RisenBodies.Body rolled) {
		return RisenBodies.Body.NONE;
	}
}
