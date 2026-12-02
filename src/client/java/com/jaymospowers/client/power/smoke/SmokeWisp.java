package com.jaymospowers.client.power.smoke;

import com.jaymospowers.power.smoke.SmokeParticles;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/**
 * {@link SmokeParticles#WISP}: a thin curl of smoke (one of four hand-made curls, {@code textures/particle/smoke_wisp_*})
 * peeling off a cloud or a body of smoke. It keeps the push it's given, slows like smoke, and curls as it goes: its way
 * turns steadily to one side and the curl itself turns over, while it swells and thins out to nothing.
 */
final class SmokeWisp extends SingleQuadParticle {
	/** Size (vanilla scale is about 0.2 blocks; this is a multiple of it). */
	static final float SIZE = 4.5F, SIZE_SPREAD = 2.0F;
	static final int LIFE = 28, LIFE_SPREAD = 20;
	static final float FRICTION = 0.92F, LIFT = -0.012F;
	/** How fast its way turns (radians a tick) and how fast the curl turns over. */
	static final float CURL = 0.09F, SPIN = 0.07F;
	static final float GREY = 0.7F, GREY_SPREAD = 0.12F, ALPHA = 0.55F;
	/** It swells to this many times its size over its life; ticks it grows in over and fades out over. */
	static final float SWELL = 1.8F;
	static final int GROW = 4, FADE = 14;

	private final float curl;
	private final float spin;
	private final float size;

	private SmokeWisp(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.friction = FRICTION;
		this.gravity = LIFT;
		this.hasPhysics = false;
		this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD + 1);
		this.size = this.quadSize * (SIZE + this.random.nextFloat() * SIZE_SPREAD);
		this.quadSize = this.size;
		this.curl = (this.random.nextBoolean() ? 1.0F : -1.0F) * CURL * (0.6F + this.random.nextFloat() * 0.8F);
		this.spin = (this.random.nextBoolean() ? 1.0F : -1.0F) * SPIN * (0.5F + this.random.nextFloat());
		float grey = GREY + (this.random.nextFloat() - 0.5F) * GREY_SPREAD;
		this.setColor(grey, grey, grey * 1.03F);
		this.alpha = ALPHA;
		this.roll = this.random.nextFloat() * Mth.TWO_PI;
		this.oRoll = this.roll;
	}

	static void register() {
		ParticleProviderRegistry.getInstance().register(SmokeParticles.WISP,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new SmokeWisp(level, x, y, z, xd, yd, zd, sprites));
	}

	@Override
	public void tick() {
		// its way curls round to one side
		double cos = Mth.cos(this.curl), sin = Mth.sin(this.curl);
		double x = this.xd * cos - this.zd * sin;
		this.zd = this.xd * sin + this.zd * cos;
		this.xd = x;
		super.tick();
		this.oRoll = this.roll;
		this.roll += this.spin;
		float life = this.age / (float)this.lifetime;
		this.quadSize = this.size * (1.0F + (SWELL - 1.0F) * life);
		this.alpha = ALPHA * Mth.clamp((this.lifetime - this.age) / (float)FADE, 0.0F, 1.0F) * Mth.clamp((this.age + 1) / (float)GROW, 0.0F, 1.0F);
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
