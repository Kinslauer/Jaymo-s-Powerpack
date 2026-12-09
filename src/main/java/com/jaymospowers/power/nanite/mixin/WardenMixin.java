package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.power.nanite.form.MobCopyRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The warden picks its targets its own way (it never asks the usual check), so a warden copy fools it here. */
@Mixin(Warden.class)
public abstract class WardenMixin {
	@ModifyReturnValue(method = "canTargetEntity", at = @At("RETURN"))
	private boolean nanotech$fooledByCopy(final boolean original, final Entity entity) {
		return original && !(entity instanceof LivingEntity living && (MobCopyRules.ignores((Warden) (Object) this, living)
			|| com.jaymospowers.power.nanite.form.ChameleonRules.lost((Warden) (Object) this, living) || com.jaymospowers.power.nanite.form.DecoyRules.lost((Warden) (Object) this, living)));
	}
}
