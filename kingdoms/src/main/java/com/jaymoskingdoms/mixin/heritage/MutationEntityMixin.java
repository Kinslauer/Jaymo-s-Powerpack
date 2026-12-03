package com.jaymoskingdoms.mixin.heritage;

import com.jaymoskingdoms.MutationGifts;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What a mutation ({@link MutationGifts}) does to a living body: the blows it takes (fire on a water body, magic on a spirit,
 * smite on a necrotic one), effects that can't take hold, healing turned about for the dead, and a hollow body's wall climb:
 * it holds on where it presses into a wall, and climbs at a share of a ladder's speed. The climb runs on both sides, so the
 * client's own movement climbs too.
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

	@Inject(method = "handleRelativeFrictionAndCalculateMovement", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$hollowClimbSpeed(Vec3 input, float friction, CallbackInfoReturnable<Vec3> cir) {
		Vec3 movement = cir.getReturnValue();
		if ((Object) this instanceof Player player && movement.y == 0.2 && player.onClimbable()) {
			double share = MutationGifts.climbShare(player);
			if (share < 1.0) {
				cir.setReturnValue(new Vec3(movement.x, 0.2 * share, movement.z));
			}
		}
	}
}
