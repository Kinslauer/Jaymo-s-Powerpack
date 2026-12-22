package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.power.nanite.form.MobCopyRules;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Who a mob can go after (finding a target, keeping one, and the brain-driven mobs all ask this; every mob's own
 * version of this check asks the base one too). A mob copy fools its own kind, and a blended-in chameleon (or a player
 * whose decoy is out, or a hiding nanite sheep) is lost to any mob more than a few blocks away.
 */
@Mixin(LivingEntity.class)
public abstract class MobCopyTargetMixin {
	@ModifyReturnValue(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("RETURN"))
	private boolean nanotech$fooledByCopy(final boolean original, final LivingEntity target) {
		return original && !MobCopyRules.ignores((LivingEntity) (Object) this, target)
			&& !com.jaymospowers.power.nanite.form.ChameleonRules.lost((LivingEntity) (Object) this, target)
			&& !com.jaymospowers.power.nanite.form.DecoyRules.lost((LivingEntity) (Object) this, target)
			&& !com.jaymospowers.power.nanite.mob.NaniteAbilities.hidden((LivingEntity) (Object) this, target);
	}
}
