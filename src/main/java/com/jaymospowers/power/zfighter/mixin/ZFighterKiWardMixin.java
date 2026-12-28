package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.ZFighterKiWard;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The ki ward takes its share of what got past a guard: here, only blows that really land are asked about. */
@Mixin(Player.class)
abstract class ZFighterKiWardMixin {
	@ModifyVariable(method = "actuallyHurt", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$kiWard(float damage, @Local(argsOnly = true) DamageSource source) {
		return (Object) this instanceof ServerPlayer player ? ZFighterKiWard.soak(player, source, damage) : damage;
	}
}
