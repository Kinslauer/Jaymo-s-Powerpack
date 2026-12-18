package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczReloadPace;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A Gunslinger's gun just drawn comes up to the eye quicker ({@link TaczReloadPace#aimTime}), as TaCZ's server counts it. */
@Pseudo
@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityAim", remap = false)
abstract class TaczAimHasteMixin {
	@Shadow(remap = false)
	@Final
	private LivingEntity shooter;

	@ModifyExpressionValue(method = "tickAimingProgress", require = 0,
		at = @At(value = "INVOKE", target = "Lcom/tacz/guns/resource/pojo/data/gun/GunData;getAimTime()F"))
	private float jaymospowers$haste(float time) {
		return TaczReloadPace.aimTime(this.shooter.getMainHandItem(), time);
	}
}
