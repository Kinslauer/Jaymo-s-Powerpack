package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.Clash;
import com.jaymoskitchen.pw.combat.Grounded;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fiery Combat's beast hook: vanilla and modded Mob melee joins the same swing, clash and feedback path as players. */
@Mixin(Mob.class)
abstract class FieryCombatMobMixin {
	@Inject(method = "doHurtTarget", at = @At("HEAD"))
	private void jaymoskitchen$fieryMobSwing(ServerLevel level, Entity target, CallbackInfoReturnable<Boolean> cir) {
		Mob self = (Mob) (Object) this;
		if (target instanceof LivingEntity) {
			Clash.swing(self);
			if (!Grounded.underway(self)) {
				Grounded.begin(self, 4);
			}
		}
	}
}
