package com.jaymospowers.mixin;

import com.jaymospowers.core.within.WithinFoes;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Within opponent's blast (a creeper's, a ghast's fireball) hurts as any does but breaks none of the realm's blocks. */
@Mixin(ServerExplosion.class)
abstract class WithinFoeBlastMixin {
	@Inject(method = "interactWithBlocks", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$withinFoeBlast(List<BlockPos> blown, CallbackInfo ci) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		if (WithinFoes.isFoe(self.getDirectSourceEntity()) || WithinFoes.isFoe(self.getIndirectSourceEntity())) {
			ci.cancel();
		}
	}
}
