package com.jaymospowers.mixin;

import com.jaymospowers.wreaths.WreathAllies;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A mob fighting for a sigil wreath's wearer never goes for their side, nor one running or shut in crystal for anybody ({@link WreathAllies#spares}). */
@Mixin(Mob.class)
abstract class WreathTargetMixin {
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$wreathSpares(@Nullable LivingEntity target, CallbackInfo ci) {
		if (target != null && WreathAllies.spares((Mob) (Object) this, target)) {
			ci.cancel();
		}
	}
}
