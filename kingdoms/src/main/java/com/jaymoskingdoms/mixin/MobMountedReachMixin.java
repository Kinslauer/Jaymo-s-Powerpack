package com.jaymoskingdoms.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-01): diggers "couldnt attack whoever was mounted, and neither could they back". The game's melee reach only
 * goes out sideways, from the rider's own feet up: something shorter than a horse's back (a digger, a goblin) and a rider
 * could never touch. A rider strikes down, and is struck, as far as the mount's feet.
 */
@Mixin(Mob.class)
abstract class MobMountedReachMixin {
	/** On a mount no taller than this (blocks): not off a dragon's back. */
	@Unique
	private static final float jaymoskingdoms$TALLEST = 2.5F;

	@ModifyReturnValue(method = "getAttackBoundingBox(D)Lnet/minecraft/world/phys/AABB;", at = @At("RETURN"))
	private AABB jaymoskingdoms$strikeDown(AABB box) {
		return jaymoskingdoms$down((Mob) (Object) this, box);
	}

	@WrapOperation(method = "isWithinMeleeAttackRange", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getHitbox()Lnet/minecraft/world/phys/AABB;"))
	private AABB jaymoskingdoms$struckFromBelow(LivingEntity target, Operation<AABB> original) {
		return jaymoskingdoms$down(target, original.call(target));
	}

	@Unique
	private static AABB jaymoskingdoms$down(LivingEntity who, AABB box) {
		return who.getVehicle() instanceof LivingEntity mount && mount.getBbHeight() <= jaymoskingdoms$TALLEST ? box.setMinY(Math.min(box.minY, mount.getY())) : box;
	}
}
