package com.jaymoskitchen.pw.client.fishing;

import com.jaymoskitchen.pw.fishing.life.FishCues;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/** {@link FishCues#RING}: a ring lying flat on the water where a fish broke it, spreading as it fades. */
final class FishRing extends SingleQuadParticle {
	/** How wide it starts (a share of its widest), how long it lasts (ticks, and this many more a block across), how clear it is. */
	private static final float START = 0.2F, ALPHA = 0.6F;
	private static final int LIFE = 14, LIFE_A_BLOCK = 7;

	private final float widest;

	private FishRing(ClientLevel level, double x, double y, double z, double widest, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.widest = (float) Mth.clamp(widest, 0.2, 6.0);
		this.lifetime = LIFE + Math.round(LIFE_A_BLOCK * this.widest);
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.alpha = ALPHA;
		this.setColor(0.86F, 0.94F, 1.0F);
	}

	static void register() {
		ParticleProviderRegistry.getInstance().register(FishCues.RING,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new FishRing(level, x, y, z, xd, sprites));
	}

	@Override
	public void tick() {
		super.tick();
		this.alpha = ALPHA * (1.0F - this.age / (float) this.lifetime);
	}

	@Override
	public float getQuadSize(float partial) {
		float t = Mth.clamp((this.age + partial) / this.lifetime, 0.0F, 1.0F);
		// fast at first, slowing as it spreads
		return this.widest * 0.5F * Mth.lerp(1.0F - (1.0F - t) * (1.0F - t), START, 1.0F);
	}

	@Override
	public SingleQuadParticle.FacingCameraMode getFacingCameraMode() {
		return (rotation, camera, partial) -> rotation.rotationX(-Mth.HALF_PI);
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
