package com.jaymoskingdoms.mixin.powers;

import com.jaymoskingdoms.fight.combat.Poisons;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Powers' thrown weapons: a poison-coated one drips its colour as it flies ({@link Poisons#flying}). */
@Mixin(targets = "com.jaymospowers.armory.ThrownWeapon")
abstract class CoatedFlightMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$drip(CallbackInfo ci) {
		Poisons.flying((AbstractArrow)(Object)this);
	}
}
