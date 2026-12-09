package com.jaymoskingdoms.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * (spirit-stands a1, a4) The hurt about to be taken off a creature that isn't a player (players have theirs in
 * {@link PlayerBlockingMixin}): a side blow Ambrose's guard half took for the friend he stands over lands at his share, and
 * inside his Hearthlight his wards soak more ({@link com.jaymoskingdoms.spirits.SpiritStance#dealt}).
 */
@Mixin(LivingEntity.class)
abstract class SpiritWardMixin {
	@ModifyVariable(method = "actuallyHurt", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$spiritWard(float amount, ServerLevel level, DamageSource source) {
		LivingEntity self = (LivingEntity) (Object) this;
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) ? amount : com.jaymoskingdoms.spirits.SpiritStance.dealt(self, source, amount);
	}
}
