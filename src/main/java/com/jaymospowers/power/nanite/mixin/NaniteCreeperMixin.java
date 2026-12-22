package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobTricks;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A nanite creeper's blast is a little smaller, and throws up a shower of nanite goo (see mob.NaniteMobTricks). The goo
 * comes out just after the blast (or the blast would fling it high into the sky).
 */
@Mixin(Creeper.class)
public abstract class NaniteCreeperMixin {
	@Shadow
	private int explosionRadius;

	@Inject(method = "explodeCreeper", at = @At("HEAD"))
	private void nanotech$smaller(final CallbackInfo ci) {
		final Creeper self = (Creeper) (Object) this;
		if (self.level() instanceof ServerLevel && NaniteMobs.is(self)) {
			this.explosionRadius = Math.max(1, this.explosionRadius - 1);
		}
	}

	@Inject(method = "explodeCreeper", at = @At("TAIL"))
	private void nanotech$goo(final CallbackInfo ci) {
		final Creeper self = (Creeper) (Object) this;
		if (self.level() instanceof ServerLevel level && NaniteMobs.is(self)) {
			NaniteMobTricks.creeperGoo(level, self);
		}
	}
}
