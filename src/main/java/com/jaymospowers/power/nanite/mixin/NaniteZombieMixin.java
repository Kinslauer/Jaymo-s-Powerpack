package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobTricks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A nanite zombie can sink into the ground to heal, and climb back out near you (see mob.NaniteMobTricks). */
@Mixin(Zombie.class)
public abstract class NaniteZombieMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void nanotech$dig(final CallbackInfo ci) {
		final Zombie self = (Zombie) (Object) this;
		if (self.level() instanceof ServerLevel level) {
			NaniteMobTricks.zombieTick(level, self);
		}
	}
}
