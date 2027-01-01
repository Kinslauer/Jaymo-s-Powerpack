package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TwinGuns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Two pistols aimed at once shoot looser than one ({@link TwinGuns#loosened}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.item.ModernKineticGunItem", remap = false)
abstract class TaczTwinSpreadMixin {
	@WrapMethod(method = "doBulletSpread", require = 0, remap = false)
	private void jaymospowers$pairSpread(@Coerce Object data, ItemStack gun, LivingEntity shooter, Projectile bullet, int count, float speed,
		float inaccuracy, float pitch, float yaw, Operation<Void> original) {
		original.call(data, gun, shooter, bullet, count, speed, TwinGuns.loosened(shooter, gun, inaccuracy), pitch, yaw);
	}
}
