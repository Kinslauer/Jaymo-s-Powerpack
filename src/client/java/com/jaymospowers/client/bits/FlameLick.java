package com.jaymospowers.client.bits;

import com.jaymospowers.bits.FireLooks;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * {@link FireLooks#FLAME_LICK}: a tongue of flame (the game's own flame sprite, our own motion). Bigger than vanilla's
 * flame, it leaps up fast and keeps the sideways push it's given (the wind, or the body it burns on), so tongues lean;
 * it shrinks and reddens from yellow-white to a deep orange as it burns out. Lights itself.
 */
final class FlameLick extends SingleQuadParticle {
	/** Its size (blocks across) and how much bigger at most; how long it burns (ticks, and up to as much again). */
	static final float SIZE = 0.22F, SIZE_SPREAD = 0.18F;
	static final int LIFE = 9, LIFE_SPREAD = 8;
	/** How fast the hot air lifts it each tick, and how it slows. */
	static final double LIFT = 0.006;
	static final float FRICTION = 0.93F;
	static final float[] HOT = {1.0F, 0.94F, 0.72F}, COOL = {1.0F, 0.42F, 0.12F};

	private final float size;

	private FlameLick(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.friction = FRICTION;
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD + 1);
		this.size = SIZE + this.random.nextFloat() * SIZE_SPREAD;
		this.quadSize = this.size;
		this.setColor(HOT[0], HOT[1], HOT[2]);
	}

	static void register() {
		ParticleProviderRegistry.getInstance().register(FireLooks.FLAME_LICK,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new FlameLick(level, x, y, z, xd, yd, zd, sprites));
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.isAlive()) {
			return;
		}
		this.yd += LIFT;
		float t = this.age / (float)this.lifetime;
		this.setColor(Mth.lerp(t, HOT[0], COOL[0]), Mth.lerp(t, HOT[1], COOL[1]), Mth.lerp(t, HOT[2], COOL[2]));
		this.alpha = 1.0F - Mth.clamp((t - 0.7F) / 0.3F, 0.0F, 1.0F);
	}

	@Override
	public float getQuadSize(float partial) {
		float t = Mth.clamp((this.age + partial) / this.lifetime, 0.0F, 1.0F);
		return this.size * (1.0F - t * t * 0.8F);
	}

	@Override
	protected int getLightCoords(float partial) {
		return LightCoordsUtil.FULL_BRIGHT;
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
