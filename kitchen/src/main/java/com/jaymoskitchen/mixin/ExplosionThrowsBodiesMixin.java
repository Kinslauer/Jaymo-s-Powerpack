package com.jaymoskitchen.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bodies lying near an explosion or a wind charge's burst are thrown by it, and the deaths it causes too (BlastThrows). */
@Mixin(ServerExplosion.class)
abstract class ExplosionThrowsBodiesMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Inject(method = "explode", at = @At("HEAD"))
	private void jaymoskitchen$throwBodies(CallbackInfoReturnable<Integer> cir) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		com.jaymoskitchen.ragdoll.BlastThrows.exploded(level, self.center(), self.radius(), self.getDirectSourceEntity());
	}
}
