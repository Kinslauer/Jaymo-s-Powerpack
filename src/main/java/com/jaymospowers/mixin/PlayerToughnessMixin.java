package com.jaymospowers.mixin;

import com.jaymospowers.core.wounds.PlayerToughness;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * {@link PlayerToughness}: a hit on a player, once armour and enchantments have taken their share, lands at a share of
 * itself, before absorption and the health (and so before Wounds lays it on the parts).
 */
@Mixin(Player.class)
abstract class PlayerToughnessMixin {
	@ModifyExpressionValue(method = "actuallyHurt", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/player/Player;getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"))
	private float jaymospowers$tougher(float amount, @Local(argsOnly = true) DamageSource source) {
		return PlayerToughness.felt((Player) (Object) this, source, amount);
	}
}
