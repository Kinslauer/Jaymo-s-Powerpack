package com.jaymospowers.rig.mixin;

import com.jaymospowers.rig.RigOctoArms;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (Andy's nanite suit pick f2) With the Octo Core's arms out, a knockback is held: they dig in and you stay put (RigOctoArms#holds). */
@Mixin(LivingEntity.class)
public abstract class RigOctoBraceMixin {
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$octoBrace(final double strength, final double x, final double z, final DamageSource source, final float power,
		final boolean extra, final CallbackInfo ci) {
		if (RigOctoArms.holds((LivingEntity) (Object) this, strength)) {
			ci.cancel();
		}
	}
}
