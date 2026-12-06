package com.jaymospowers.client.wounds;

import com.jaymospowers.core.wounds.Knockout;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/**
 * Floating sleep Z particle rising above an unconscious NPC ({@link Knockout#SLEEP_Z}): drifts upward with a gentle
 * sway, grows from a small z to a larger Z, and fades out.
 */
public final class SleepZParticle extends SingleQuadParticle {
	private static final int LIFE = 38;
	private static final float BASE_SIZE = 0.085F;
	private static final float PEAK_SIZE = 0.165F;

	private final float phase;
	private final float swayX, swayZ;

	private SleepZParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.xd = 0.0;
		this.yd = 0.022;
		this.zd = 0.0;
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.lifetime = LIFE + level.getRandom().nextInt(8);
		this.quadSize = BASE_SIZE;
		this.alpha = 0.0F;
		this.phase = level.getRandom().nextFloat() * Mth.TWO_PI;
		float angle = level.getRandom().nextFloat() * Mth.TWO_PI;
		this.swayX = Mth.cos(angle) * 0.008F;
		this.swayZ = Mth.sin(angle) * 0.008F;
		this.setColor(0.86F, 0.93F, 1.0F);
		this.roll = (level.getRandom().nextFloat() - 0.5F) * 0.25F;
		this.oRoll = this.roll;
	}

	public static void register() {
		ParticleProviderRegistry.getInstance().register(Knockout.SLEEP_Z,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new SleepZParticle(level, x, y, z, sprites));
	}

	@Override
	public void tick() {
		super.tick();
		float sway = Mth.sin(this.age * 0.2F + this.phase);
		this.xd = this.swayX * sway;
		this.zd = this.swayZ * sway;
		this.yd = 0.022;
		this.oRoll = this.roll;
		this.roll = sway * 0.18F;
		float t = (float) this.age / this.lifetime;
		if (t < 0.12F) {
			this.alpha = t / 0.12F;
		} else if (t > 0.72F) {
			this.alpha = Mth.clamp(1.0F - (t - 0.72F) / 0.28F, 0.0F, 1.0F);
		} else {
			this.alpha = 0.95F;
		}
	}

	@Override
	public float getQuadSize(float partial) {
		float t = Mth.clamp((this.age + partial) / this.lifetime, 0.0F, 1.0F);
		return Mth.lerp(Mth.clamp(t * 1.4F, 0.0F, 1.0F), BASE_SIZE, PEAK_SIZE);
	}

	@Override
	protected int getLightCoords(float partial) {
		return 0xF000F0;
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
