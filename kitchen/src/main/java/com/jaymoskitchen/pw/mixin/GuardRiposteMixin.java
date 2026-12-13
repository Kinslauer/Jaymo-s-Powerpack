package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.Guard;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (0.17.67) The blow that answers a parry lands harder (see Guard#riposte). */
@Mixin(LivingEntity.class)
abstract class GuardRiposteMixin {
	/** Custom beast blows may bypass Mob.doHurtTarget; record their direct melee swing before Fabric's clash gate. */
	@Inject(method = "hurtServer", at = @At("HEAD"))
	private void jaymoskitchen$mobSwing(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
		if (damage > 0.0F && source.getDirectEntity() instanceof Mob mob && source.getEntity() == mob
			&& !source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
			com.jaymoskitchen.pw.combat.Clash.swing(mob);
		}
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymoskitchen$riposte(float damage, @Local(argsOnly = true) DamageSource source) {
		return com.jaymoskitchen.pw.combat.Vulnerable.damage((LivingEntity) (Object) this, source,
			Guard.riposte((LivingEntity) (Object) this, source, com.jaymoskitchen.pw.combat.CombatMode.share((LivingEntity) (Object) this, source, damage)));
	}
}
