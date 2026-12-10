package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.Blows;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.20.68) {@link ArmourWear}: armour absorbs more of each hit, heavy and blunt weapons wear it faster, and NPCs' armour
 * wears too (vanilla's {@code LivingEntity#hurtArmor} does nothing; only {@code Player} overrides it). And what the
 * blow is meets what the armour is ({@link Blows#meetArmour}: a cut, a thrust or a blunt blow on padding, mail or plate),
 * before the armour wears and takes its share.
 */
@Mixin(LivingEntity.class)
abstract class ArmourWearLivingMixin {
	@ModifyVariable(method = "getDamageAfterArmorAbsorb", at = @At("HEAD"), argsOnly = true)
	private float jaymoskitchen$blowMeetsArmour(float damage, @Local(argsOnly = true) DamageSource source) {
		return Blows.meetArmour((LivingEntity) (Object) this, source, damage);
	}
}
