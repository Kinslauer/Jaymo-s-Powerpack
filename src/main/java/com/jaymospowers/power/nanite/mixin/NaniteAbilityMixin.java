package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.goat.Goat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A nanite goat climbs straight up walls (like a spider: against a wall counts as on a ladder). See mob.NaniteAbilities. */
@Mixin(LivingEntity.class)
public abstract class NaniteAbilityMixin {
	@ModifyReturnValue(method = "onClimbable", at = @At("RETURN"))
	private boolean nanotech$goatClimbs(final boolean original) {
		final LivingEntity self = (LivingEntity) (Object) this;
		return original || self instanceof Goat goat && goat.horizontalCollision && NaniteMobs.is(goat);
	}
}
