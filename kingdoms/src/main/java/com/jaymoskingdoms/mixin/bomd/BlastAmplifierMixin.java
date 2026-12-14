package com.jaymoskingdoms.mixin.bomd;

import com.jaymoskingdoms.bomd.NetherArena;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A blast near a Blast Amplifier goes off 30% stronger ({@link NetherArena#amplified}; Bosses of Mass Destruction's
 * {@code ExplosionMixin}, LGPL-3.0, miyo6032, which changed the strength as the level made the blast; here it's changed as
 * the blast goes off, before it reckons what it breaks and whom it hurts).
 */
@Mixin(ServerExplosion.class)
abstract class BlastAmplifierMixin {
	@Shadow
	@Final
	@Mutable
	private float radius;

	@Inject(method = "explode", at = @At("HEAD"))
	private void jaymoskingdoms$amplify(CallbackInfoReturnable<Integer> cir) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		this.radius = NetherArena.amplified(self.level(), self.center(), this.radius);
	}
}
