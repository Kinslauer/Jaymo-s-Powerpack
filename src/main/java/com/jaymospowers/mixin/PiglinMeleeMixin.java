package com.jaymospowers.mixin;

import com.jaymospowers.fight.ArmedHumanoids;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.MeleeAttack;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.monster.piglin.PiglinBruteAi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({PiglinAi.class, PiglinBruteAi.class})
abstract class PiglinMeleeMixin {
	@Redirect(method = "initFightActivity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/ai/behavior/MeleeAttack;create(I)Lnet/minecraft/world/entity/ai/behavior/OneShot;"))
	private static OneShot<Mob> jaymospowers$melee(int cooldown) {
		return ArmedHumanoids.brain(MeleeAttack.create(cooldown), cooldown);
	}
}
