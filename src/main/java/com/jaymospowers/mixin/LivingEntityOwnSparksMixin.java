package com.jaymospowers.mixin;

import com.jaymospowers.combat.OwnSparks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Every blow a body takes is worked out as its dealer's ({@link OwnSparks}): what it sparks off armour, a body of metal or
 * a raised guard isn't shown to the player who struck it.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityOwnSparksMixin {
	@WrapMethod(method = "hurtServer")
	private boolean jaymospowers$ownSparks(ServerLevel level, DamageSource source, float amount, Operation<Boolean> original) {
		return OwnSparks.as(OwnSparks.striker(source), () -> original.call(level, source, amount));
	}
}
