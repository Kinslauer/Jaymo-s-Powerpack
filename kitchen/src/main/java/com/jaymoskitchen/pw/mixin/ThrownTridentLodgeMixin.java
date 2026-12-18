package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.armory.Lodged;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Kitchen's copy of Powers' (for Vanilla+). A thrown trident is a point too (Andy's pick, 2026-12-18: "tridents" among what sticks): one that hurt what it struck
 * stays in it ({@link Lodged#stickThrown}), unless it has Loyalty (it comes home) or nobody may take it up (a drowned's).
 */
@Mixin(ThrownTrident.class)
abstract class ThrownTridentLodgeMixin {
	@Shadow
	@Final
	private static EntityDataAccessor<Byte> ID_LOYALTY;

	@Unique
	private boolean jaymoskitchen$hurt;

	@WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
	private boolean jaymoskitchen$noteHurt(Entity entity, DamageSource source, float amount, Operation<Boolean> original) {
		boolean hurt = original.call(entity, source, amount);
		this.jaymoskitchen$hurt = hurt;
		return hurt;
	}

	@Inject(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Entity;projectileReceivesSideEffectsOnHit(Z)Z"), cancellable = true)
	private void jaymoskitchen$stick(EntityHitResult hit, CallbackInfo ci) {
		boolean hurt = this.jaymoskitchen$hurt;
		this.jaymoskitchen$hurt = false;
		ThrownTrident self = (ThrownTrident) (Object) this;
		if (hurt && self.pickup != AbstractArrow.Pickup.DISALLOWED && self.getEntityData().get(ID_LOYALTY) <= 0
			&& hit.getEntity() instanceof LivingEntity living
			&& Lodged.stickThrown(self, living, self.getWeaponItem(), hit.getLocation(), self.getDeltaMovement())) {
			ci.cancel();
		}
	}
}
