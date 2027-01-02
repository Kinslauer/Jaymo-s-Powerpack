package com.jaymospowers.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** {@link NumberedHealthMixin} for players, who keep their golden hearts a way of their own. */
@Mixin(Player.class)
abstract class NumberedHealthPlayerMixin {
	@ModifyVariable(method = "internalSetAbsorptionAmount", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$numberedHearts(float amount) {
		return Float.isNaN(amount) ? 0.0F : amount;
	}
}
