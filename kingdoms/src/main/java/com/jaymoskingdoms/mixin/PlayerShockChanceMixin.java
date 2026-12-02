package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.storm.StormAttributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every player carries the shock chance ({@link StormAttributes#SHOCK_CHANCE}), at its base of 100 (no chance of their
 * own until gear raises it). Stormcaller (MIT, Drehverschluss) added it to players through NeoForge's attribute event.
 */
@Mixin(Player.class)
abstract class PlayerShockChanceMixin {
	@Inject(method = "createAttributes", at = @At("RETURN"))
	private static void jaymoskingdoms$shockChance(CallbackInfoReturnable<AttributeSupplier.Builder> cir) {
		cir.getReturnValue().add(StormAttributes.SHOCK_CHANCE);
	}
}
