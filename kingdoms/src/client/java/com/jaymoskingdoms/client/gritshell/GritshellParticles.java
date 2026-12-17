package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.gritshell.Gritshells;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;

/**
 * The gritshell's particles, on the Gritshell mod's sprites and numbers: thrown mud and shards that fall and fade,
 * the slimy breath and dry dust that drift up through their frames, and the splat mud leaves where it lands.
 */
final class GritshellParticles extends SingleQuadParticle {
	private enum Kind {
		/** Thrown mud: falls, slows, fades over its life. */
		MUD(0.2F, 30, 1.0F, 0.8F, true, true, false),
		/** Shards of mud or shell: fall and stay solid. */
		SHARD(0.15F, 30, 1.0F, 0.98F, false, false, false),
		/** Breath and dust: rise slowly through their frames. */
		SMOKE(0.3F, 8, -0.1F, 0.96F, false, true, true),
		/** Mud left where a lump landed: stays put, fades its last second. */
		SPLASH(0.6F, 100, 0.0F, 0.0F, false, true, false);

		final float size, gravity, friction;
		final int life;
		final boolean fades, translucent, animated;

		Kind(float size, int life, float gravity, float friction, boolean fades, boolean translucent, boolean animated) {
			this.size = size;
			this.life = life;
			this.gravity = gravity;
			this.friction = friction;
			this.fades = fades;
			this.translucent = translucent;
			this.animated = animated;
		}
	}

	private static final int SPLASH_FADE = 20;

	private final Kind kind;
	private final SpriteSet sprites;

	private GritshellParticles(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites, Kind kind) {
		super(level, x, y, z, sprites.first());
		this.kind = kind;
		this.sprites = sprites;
		this.xd = kind == Kind.SPLASH ? 0.0 : xd;
		this.yd = kind == Kind.SPLASH ? 0.0 : yd;
		this.zd = kind == Kind.SPLASH ? 0.0 : zd;
		this.gravity = kind.gravity;
		this.friction = kind.friction;
		this.hasPhysics = kind != Kind.SPLASH;
		this.lifetime = kind == Kind.SMOKE ? (int) (kind.life / (this.random.nextFloat() * 0.8F + 0.2F)) : kind.life;
		this.quadSize = kind == Kind.SMOKE ? this.quadSize * 3.0F * 0.75F : kind.size;
		this.roll = kind == Kind.SPLASH ? this.random.nextFloat() * Mth.TWO_PI : 0.0F;
		this.oRoll = this.roll;
		if (kind.animated) {
			this.setSpriteFromAge(sprites);
		} else {
			this.setSprite(sprites.get(this.random));
		}
	}

	static void register() {
		ParticleProviderRegistry registry = ParticleProviderRegistry.getInstance();
		registry.register(Gritshells.MUD, sprites -> (o, level, x, y, z, xd, yd, zd, r) -> new GritshellParticles(level, x, y, z, xd, yd, zd, sprites, Kind.MUD));
		registry.register(Gritshells.MUD_SHARD, sprites -> (o, level, x, y, z, xd, yd, zd, r) -> new GritshellParticles(level, x, y, z, xd, yd, zd, sprites, Kind.SHARD));
		registry.register(Gritshells.SHELL_SHARD, sprites -> (o, level, x, y, z, xd, yd, zd, r) -> new GritshellParticles(level, x, y, z, xd, yd, zd, sprites, Kind.SHARD));
		registry.register(Gritshells.SLIMY_SMOKE, sprites -> (o, level, x, y, z, xd, yd, zd, r) -> new GritshellParticles(level, x, y, z, xd, yd, zd, sprites, Kind.SMOKE));
		registry.register(Gritshells.DRY_DUST_SMOKE, sprites -> (o, level, x, y, z, xd, yd, zd, r) -> new GritshellParticles(level, x, y, z, xd, yd, zd, sprites, Kind.SMOKE));
		registry.register(Gritshells.MUD_SPLASH, sprites -> (o, level, x, y, z, xd, yd, zd, r) -> new GritshellParticles(level, x, y, z, xd, yd, zd, sprites, Kind.SPLASH));
	}

	@Override
	public void tick() {
		super.tick();
		if (this.kind.animated) {
			this.setSpriteFromAge(this.sprites);
		}
		if (this.kind.fades) {
			this.alpha = Math.max(0.0F, (float) (this.lifetime - this.age) / this.lifetime);
		} else if (this.kind == Kind.SPLASH) {
			int left = this.lifetime - this.age;
			this.alpha = left < SPLASH_FADE ? Math.max(0.0F, (float) left / SPLASH_FADE) : 1.0F;
		}
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return this.kind.translucent ? SingleQuadParticle.Layer.TRANSLUCENT : SingleQuadParticle.Layer.OPAQUE;
	}
}
