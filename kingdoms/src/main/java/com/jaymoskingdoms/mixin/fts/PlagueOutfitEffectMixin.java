package com.jaymoskingdoms.mixin.fts;

import com.jaymoskingdoms.inhabitants.fts.PlagueOutfit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The plague doctor's outfit: a bad effect put on its wearer lasts less ({@link PlagueOutfit#shortened}). */
@Mixin(LivingEntity.class)
abstract class PlagueOutfitEffectMixin {
	@ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), argsOnly = true)
	private MobEffectInstance jaymoskingdoms$plagueOutfit(MobEffectInstance effect) {
		return PlagueOutfit.shortened((LivingEntity)(Object)this, effect);
	}
}
