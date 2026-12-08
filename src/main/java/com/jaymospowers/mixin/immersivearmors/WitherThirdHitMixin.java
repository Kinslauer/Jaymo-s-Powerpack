package com.jaymospowers.mixin.immersivearmors;

import com.jaymospowers.core.ImmersiveArmorsRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Limits Immersive Armors' Wither Armor retaliation to every 3rd hit taken by the wearer (keeping its Wither damage
 * resistance unchanged). Skipped cleanly when Immersive Armors is not installed.
 */
@Pseudo
@Mixin(targets = "immersive_armors.armor_effects.WitherArmorEffect", remap = false)
abstract class WitherThirdHitMixin {
	@Redirect(
		method = "applyArmorToDamage",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;)Z"),
		require = 0
	)
	private boolean jaymospowers$witherEveryThirdHit(LivingEntity attacker, MobEffectInstance effect, LivingEntity victim, DamageSource source, float amount, ItemStack stack) {
		if (!ImmersiveArmorsRules.witherThirdHit(victim)) {
			return false;
		}
		return attacker.addEffect(effect);
	}
}
