package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A film's shot puts out, on its own screen, a town's cooking fire that stands under its camera's way. The smoke that
 * fire already has in the air would hang there for up to six seconds more, so each puff remembers the column it rose
 * from (a campfire's smoke starts within its own block, and the wind carries it off from there) and goes out with its
 * fire. Smoke from any other fire is left alone.
 */
@Mixin(CampfireSmokeParticle.class)
abstract class FilmQuenchedSmokeMixin extends Particle {
	@Unique
	private int jaymoskingdoms$fireX;
	@Unique
	private int jaymoskingdoms$fireZ;

	private FilmQuenchedSmokeMixin(ClientLevel level, double x, double y, double z) {
		super(level, x, y, z);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void jaymoskingdoms$whoseSmoke(CallbackInfo ci) {
		this.jaymoskingdoms$fireX = Mth.floor(this.x);
		this.jaymoskingdoms$fireZ = Mth.floor(this.z);
	}

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$outWithItsFire(CallbackInfo ci) {
		if (LoreFilmClient.quenched(this.jaymoskingdoms$fireX, this.jaymoskingdoms$fireZ)) {
			this.remove();
			ci.cancel();
		}
	}
}
