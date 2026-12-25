package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobTricks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every mob, every tick: a nanite spider or slime may do its trick (see mob.NaniteMobTricks). */
@Mixin(Mob.class)
public abstract class NaniteMobTickMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void nanotech$tricks(final CallbackInfo ci) {
		final Mob self = (Mob) (Object) this;
		if (self.level() instanceof ServerLevel level) {
			NaniteMobTricks.mobTick(level, self);
		}
	}
}
