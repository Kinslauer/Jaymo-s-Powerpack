package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.server.DecoyPower;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A mob going after a player whose decoy is out (and who's too far off to make out) goes after the decoy instead. */
@Mixin(Mob.class)
public abstract class DecoyTargetMixin {
	@ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
	private @Nullable LivingEntity nanotech$decoy(final @Nullable LivingEntity target) {
		return DecoyPower.redirect((Mob) (Object) this, target);
	}
}
