package com.jaymoskingdoms.client.creatures;

import com.jaymoskingdoms.blossomland.PyreKeeper;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** The pyre keeper's fire and the shadow it leaps from, both theblackchimera's ({@code kingdoms/art/pyre_keeper-CREDITS.md}). */
final class PyreParticles {
	private PyreParticles() {
	}

	static void register() {
		ParticleProviderRegistry.getInstance().register(PyreKeeper.FLAME,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new Flame(level, x, y, z, xd, yd, zd, sprites));
		ParticleProviderRegistry.getInstance().register(PyreKeeper.SHADOW,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new Shadow(level, x, y, z, sprites.first()));
	}

	/** A lick of fire that turns over as it climbs, running through its frames once as it burns out. */
	private static final class Flame extends SingleQuadParticle {
		static final int LIFE = 14, LIFE_MORE = 8;
		static final float SIZE = 0.3F, SPIN = 0.05F, CLIMB = 0.004F, DRAG = 0.94F, CLEAR = 0.85F;
		private final SpriteSet sprites;

		Flame(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites.first());
			this.sprites = sprites;
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.friction = DRAG;
			this.gravity = 0.0F;
			this.hasPhysics = false;
			this.quadSize = SIZE * (0.8F + this.random.nextFloat() * 0.5F);
			this.lifetime = LIFE + this.random.nextInt(LIFE_MORE);
			this.roll = this.random.nextFloat() * Mth.TWO_PI;
			this.oRoll = this.roll;
			this.setAlpha(CLEAR);
			this.setSpriteFromAge(sprites);
		}

		@Override
		public void tick() {
			this.oRoll = this.roll;
			super.tick();
			this.yd += CLIMB;
			this.roll += SPIN;
			this.setSpriteFromAge(this.sprites);
		}

		@Override
		public int getLightCoords(float partial) {
			return LightCoordsUtil.FULL_BRIGHT;
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}

	/** Its shadow, flat on the ground where it will come down: faint and small at first, dark and wide as it lands. */
	private static final class Shadow extends SingleQuadParticle {
		static final int LIFE = 35;
		static final float LEAST = 0.4F, MOST = 2.6F, DARKEST = 0.8F;

		Shadow(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
			super(level, x, y, z, sprite);
			this.gravity = 0.0F;
			this.hasPhysics = false;
			this.lifetime = LIFE;
			this.setAlpha(0.0F);
		}

		private float share(float partial) {
			return Mth.clamp((this.age + partial) / LIFE, 0.0F, 1.0F);
		}

		@Override
		public void tick() {
			super.tick();
			this.setAlpha(DARKEST * Math.min(1.0F, share(0.0F) * 1.6F));
		}

		@Override
		public float getQuadSize(float partial) {
			return Mth.lerp(share(partial), LEAST, MOST);
		}

		@Override
		public void extract(QuadParticleRenderState state, Camera camera, float partial) {
			this.extractRotatedQuad(state, camera, new Quaternionf().rotationX(-Mth.HALF_PI), partial);
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}
}
