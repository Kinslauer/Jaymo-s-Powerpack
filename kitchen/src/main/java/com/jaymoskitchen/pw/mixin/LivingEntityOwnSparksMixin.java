package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.OwnSparks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Every blow a body takes is worked out as its dealer's ({@link OwnSparks}): the crit and enchanted-hit stars it throws
 * aren't shown to the player who struck it.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityOwnSparksMixin {
	@WrapMethod(method = "hurtServer")
	private boolean jaymoskitchen$ownSparks(ServerLevel level, DamageSource source, float amount, Operation<Boolean> original) {
		return OwnSparks.as(OwnSparks.striker(source), () -> original.call(level, source, amount));
	}
}
