package com.jaymospowers.baubles.rings.mixin;

import com.jaymospowers.baubles.rings.RingEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The Hearthkeeper's ring slows hunger ({@link RingEffects#exhaustion}). */
@Mixin(Player.class)
abstract class RingPlayerMixin {
	@ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$ringHunger(float exhaustion) {
		return (Object) this instanceof ServerPlayer player ? RingEffects.exhaustion(player, exhaustion) : exhaustion;
	}
}
