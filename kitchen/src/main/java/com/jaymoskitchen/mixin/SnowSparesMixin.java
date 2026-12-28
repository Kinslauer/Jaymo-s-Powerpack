package com.jaymoskitchen.mixin;

import com.jaymoskitchen.snow.util.SnowBlow;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Snow never kills: a snowball's blow leaves its last half heart, whatever has made more of it on the way ({@link SnowBlow#least}). */
@Mixin(LivingEntity.class)
abstract class SnowSparesMixin {
	@ModifyVariable(method = "setHealth", at = @At("HEAD"), argsOnly = true)
	private float jaymoskitchen$snowSpares(float health) {
		return SnowBlow.least((LivingEntity) (Object) this, health);
	}
}
