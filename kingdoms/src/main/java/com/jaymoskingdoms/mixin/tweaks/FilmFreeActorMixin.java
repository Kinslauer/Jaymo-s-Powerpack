package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.films.FilmActor;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A film's actor who walks through a stopped clock ({@link FilmActor#free}: the knight of the teaser's frozen field) isn't
 * held by the tick freeze the film puts on its own game, so he moves and is drawn between ticks as a player is. Nor is
 * anything else the film has let loose in it ({@link FilmActor#LOOSE}: the shield he lets fall).
 */
@Mixin(TickRateManager.class)
abstract class FilmFreeActorMixin {
	@Inject(method = "isEntityFrozen", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$filmActorWalksOn(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof FilmActor actor ? actor.free : !FilmActor.LOOSE.isEmpty() && FilmActor.LOOSE.contains(entity)) {
			cir.setReturnValue(false);
		}
	}
}
