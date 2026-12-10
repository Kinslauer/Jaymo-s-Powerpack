package com.jaymospowers.mixin;

import com.jaymospowers.combat.Mowing;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A scythe swing's own blow on each foe it caught ({@link Mowing}): cut harder the more it caught, and once landed the
 * draw cut slides the foe sideways (the whirl throws it out). Blows that don't go through a player's attack (the
 * Warlord's Cleave, the Soul Scythe's reaping) are left alone.
 */
@Mixin(Player.class)
abstract class MowingBlowMixin {
	@ModifyArg(method = "attack", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 1)
	private float jaymospowers$mow(float damage, @Local(argsOnly = true) Entity target) {
		return Mowing.blow((Player) (Object) this, target, damage);
	}

	@Inject(method = "attack", at = @At("RETURN"))
	private void jaymospowers$drawCut(Entity target, CallbackInfo ci) {
		Mowing.landed((Player) (Object) this, target);
	}
}
