package com.jaymoskingdoms.client.mixin.tweaks;

import com.google.common.collect.Iterables;
import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a lore film plays, the people and creatures of the place are put by on this screen
 * ({@link LoreFilmClient#hides}), and so is what this game itself would draw round them, which no packet carries: the
 * flames at a smith's forge hand, a burning body's fire and smoke, a potion's swirls, an arrow's trail. Two ways in:
 * <ul>
 * <li>the list of what is there to be drawn leaves the hidden out, so every look that walks that list (ours and Jaymo's
 * Powers' and Kitchen's) finds nobody to dress;</li>
 * <li>a particle made while one of the hidden is having its own tick is not made, and the sky is not lit by a bolt of
 * the world's lightning having its tick.</li>
 * </ul>
 * The film's own cast (numbers under zero), its own particles and the place's blocks are untouched, and nothing
 * changes in the world.
 */
@Mixin(ClientLevel.class)
abstract class FilmHiddenDoingsMixin {
	/** Whether the one having its tick just now is hidden by a film. */
	@Unique
	private boolean jaymoskingdoms$hiddenTicks;

	@Inject(method = "entitiesForRendering", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$filmOwnCast(CallbackInfoReturnable<Iterable<Entity>> cir) {
		if (LoreFilmClient.locked()) {
			cir.setReturnValue(Iterables.filter(cir.getReturnValue(), entity -> !LoreFilmClient.hides(entity)));
		}
	}

	@Inject(method = "tickNonPassenger", at = @At("HEAD"))
	private void jaymoskingdoms$hiddenTickBegins(Entity entity, CallbackInfo ci) {
		this.jaymoskingdoms$hiddenTicks = LoreFilmClient.hides(entity);
	}

	@Inject(method = "tickNonPassenger", at = @At("RETURN"))
	private void jaymoskingdoms$hiddenTickEnds(Entity entity, CallbackInfo ci) {
		this.jaymoskingdoms$hiddenTicks = false;
	}

	@Inject(method = "tickPassenger", at = @At("HEAD"))
	private void jaymoskingdoms$hiddenRiderTickBegins(Entity vehicle, Entity passenger, CallbackInfo ci) {
		this.jaymoskingdoms$hiddenTicks = LoreFilmClient.hides(passenger);
	}

	@Inject(method = "tickPassenger", at = @At("RETURN"))
	private void jaymoskingdoms$hiddenRiderTickEnds(Entity vehicle, Entity passenger, CallbackInfo ci) {
		this.jaymoskingdoms$hiddenTicks = false;
	}

	@Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hiddenMakeNoParticles(ParticleOptions particle, boolean overrideLimiter, boolean alwaysShow, double x, double y, double z,
		double xd, double yd, double zd, CallbackInfo ci) {
		if (this.jaymoskingdoms$hiddenTicks) {
			ci.cancel();
		}
	}

	@Inject(method = "setSkyFlashTime", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hiddenLightNoSky(int skyFlashTime, CallbackInfo ci) {
		if (this.jaymoskingdoms$hiddenTicks) {
			ci.cancel();
		}
	}
}
