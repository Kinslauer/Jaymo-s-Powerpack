package com.jaymoskitchen.mixin;

import com.jaymoskitchen.hardcore.SurvivalPreset;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The survival setting ({@link SurvivalPreset}): what a player's hunger bar pays for anything is scaled by it (server side). */
@Mixin(Player.class)
abstract class SurvivalExhaustionMixin {
	@ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
	private float jaymoskitchen$survivalHunger(float exhaustion) {
		Player player = (Player) (Object) this;
		return player.level().isClientSide() ? exhaustion : exhaustion * SurvivalPreset.scale();
	}
}
