package com.jaymoskingdoms.mixin.heritage;

import com.jaymoskingdoms.world.hunters.MutationGifts;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What a mutation ({@link MutationGifts}) does to a living body: the blows it takes (fire on a water body, magic on a spirit,
 * smite on a necrotic one), effects that can't take hold, healing turned about for the dead, and a hollow body's wall climb:
 * it holds on where it presses into a wall (its slower pace is set with the other climb changes in {@code AgilityTravelMixin}).
 * The climb runs on both sides, so the client's own movement climbs too.
 */
@Mixin(LivingEntity.class)
abstract class MutationEntityMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$mutatedBlows(float amount, ServerLevel level, DamageSource source) {
		return MutationGifts.taken((LivingEntity) (Object) this, source, amount);
	}

	@Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$mutatedImmunity(MobEffectInstance effect, CallbackInfoReturnable<Boolean> cir) {
		if (MutationGifts.immune((LivingEntity) (Object) this, effect)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "isInvertedHealAndHarm", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$countedUndead(CallbackInfoReturnable<Boolean> cir) {
		if (MutationGifts.inverted((LivingEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hollowClimb(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Player player && MutationGifts.climbs(player) && player.horizontalCollision) {
			cir.setReturnValue(true);
		}
	}
}
