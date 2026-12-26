package com.jaymospowers.client.power.smoke.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A particle's place and speed, for {@code SmokeParticlePush}. */
@Mixin(Particle.class)
public interface ParticleAccess {
	@Accessor("x")
	double jaymospowers$x();

	@Accessor("y")
	double jaymospowers$y();

	@Accessor("yo")
	double jaymospowers$yo();

	@Accessor("z")
	double jaymospowers$z();

	@Accessor("xd")
	double jaymospowers$xd();

	@Accessor("yd")
	double jaymospowers$yd();

	@Accessor("zd")
	double jaymospowers$zd();
}
