package com.jaymoskitchen.client.climate;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.climate.WaterQuality;
import com.jaymoskitchen.season.Season;
import com.jaymoskitchen.season.Seasons;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

/**
 * What water looks like it is ({@link WaterQuality}; Andy's picks: "everyone sees foul water", no words). Every tick a few
 * spots of open water near you are looked at ({@link #TRIES}, within {@link #REACH}): foul water (a pond, a swamp, water
 * near filth) shows flecks of scum floating on it ({@link Scum}) and, out of winter, a little cloud of midges dancing over
 * it ({@link Midge}); clear running water shows a faint glint now and then ({@link Glint}). Lakes and the sea show nothing.
 */
public final class WaterSigns {
	// ---- tuning ----
	/** Spots looked at a tick, how far away (blocks across) and how far up or down from your feet. */
	static final int TRIES = 6, REACH = 16, DEPTH = 6;
	/** For a foul spot: the chance of a fleck of scum, and of a cloud of midges (of this many). */
	static final float SCUM_CHANCE = 0.5F, MIDGE_CHANCE = 0.06F;
	static final int MIDGES = 5;
	/** For a clear spot, by day: the chance of a glint. */
	static final float GLINT_CHANCE = 0.12F;

	private WaterSigns() {
	}

	public static void register() {
		ParticleProviderRegistry.getInstance().register(WaterQuality.SCUM,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new Scum(level, x, y, z, sprites));
		ParticleProviderRegistry.getInstance().register(WaterQuality.MIDGE,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new Midge(level, x, y, z, sprites));
		ParticleProviderRegistry.getInstance().register(WaterQuality.GLINT,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new Glint(level, x, y, z, sprites));
		ClientTickEvents.END_CLIENT_TICK.register(WaterSigns::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		Player player = minecraft.player;
		if (level == null || player == null || minecraft.isPaused()) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean winter = Seasons.now() == Season.WINTER;
		boolean day = level.isBrightOutside();
		BlockPos feet = player.blockPosition();
		for (int i = 0; i < TRIES; i++) {
			BlockPos surface = surface(level, feet.offset(random.nextInt(REACH * 2 + 1) - REACH, 0, random.nextInt(REACH * 2 + 1) - REACH));
			if (surface == null) {
				continue;
			}
			WaterQuality.Kind kind = WaterQuality.kind(level, surface);
			double x = surface.getX() + random.nextDouble(), z = surface.getZ() + random.nextDouble();
			double top = surface.getY() + level.getFluidState(surface).getHeight(level, surface);
			if (kind.foul()) {
				if (random.nextFloat() < SCUM_CHANCE) {
					level.addParticle(WaterQuality.SCUM, x, top + 0.01, z, 0.0, 0.0, 0.0);
				}
				if (!winter && random.nextFloat() < MIDGE_CHANCE) {
					double cloud = top + 0.4 + random.nextDouble() * 0.8;
					for (int m = 0; m < MIDGES; m++) {
						level.addParticle(WaterQuality.MIDGE, x + random.nextGaussian() * 0.25, cloud + random.nextGaussian() * 0.15,
							z + random.nextGaussian() * 0.25, 0.0, 0.0, 0.0);
					}
				}
			} else if (kind.clear() && day && random.nextFloat() < GLINT_CHANCE && level.canSeeSky(surface.above())) {
				level.addParticle(WaterQuality.GLINT, x, top + 0.02, z, 0.0, 0.0, 0.0);
			}
		}
	}

	/** The top of open water in this column near {@code around}'s height (water with air over it), or null. */
	private static BlockPos surface(ClientLevel level, BlockPos around) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(around.getX(), around.getY() + DEPTH, around.getZ());
		if (!level.isLoaded(at)) {
			return null;
		}
		for (int i = 0; i < DEPTH * 2; i++) {
			if (level.getFluidState(at).is(FluidTags.WATER)) {
				BlockPos above = at.above();
				return level.getBlockState(above).isAir() ? at.immutable() : null;
			}
			at.move(0, -1, 0);
		}
		return null;
	}

	/** A fleck of green-brown scum lying on the water, drifting a little, fading in and out. */
	static final class Scum extends SingleQuadParticle {
		static final float SIZE = 0.05F, SIZE_SPREAD = 0.05F, DRIFT = 0.003F;
		static final int LIFE = 80, LIFE_SPREAD = 60, FADE = 15;

		Scum(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.quadSize = SIZE + this.random.nextFloat() * SIZE_SPREAD;
			this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD + 1);
			this.gravity = 0.0F;
			this.friction = 0.96F;
			this.hasPhysics = false;
			this.xd = (this.random.nextFloat() - 0.5F) * DRIFT;
			this.zd = (this.random.nextFloat() - 0.5F) * DRIFT;
			this.yd = 0.0;
			float shade = 0.85F + this.random.nextFloat() * 0.15F;
			this.setColor(0.42F * shade, 0.45F * shade, 0.22F * shade);
			this.alpha = 0.0F;
			this.roll = this.random.nextFloat() * Mth.TWO_PI;
			this.oRoll = this.roll;
		}

		@Override
		public void tick() {
			super.tick();
			this.alpha = 0.8F * Math.min(KMth.clamp(this.age / (float)FADE, 0.0F, 1.0F), KMth.clamp((this.lifetime - this.age) / (float)FADE, 0.0F, 1.0F));
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}

	/** A midge: a dark speck darting about in its cloud. */
	static final class Midge extends SingleQuadParticle {
		static final float SIZE = 0.018F, DART = 0.02F;
		static final int LIFE = 50, LIFE_SPREAD = 40;
		private final double homeX, homeY, homeZ;

		Midge(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.homeX = x;
			this.homeY = y;
			this.homeZ = z;
			this.quadSize = SIZE;
			this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD + 1);
			this.gravity = 0.0F;
			this.friction = 0.8F;
			this.hasPhysics = false;
			this.setColor(0.12F, 0.12F, 0.1F);
		}

		@Override
		public void tick() {
			// darting at random, always pulled back towards where it hangs
			this.xd += (this.random.nextFloat() - 0.5F) * DART + (this.homeX - this.x) * 0.05;
			this.yd += (this.random.nextFloat() - 0.5F) * DART + (this.homeY - this.y) * 0.05;
			this.zd += (this.random.nextFloat() - 0.5F) * DART + (this.homeZ - this.z) * 0.05;
			super.tick();
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.OPAQUE;
		}
	}

	/** A glint of sun on clear water: a tiny star that flashes and is gone. */
	static final class Glint extends SingleQuadParticle {
		static final float SIZE = 0.06F;
		static final int LIFE = 6, LIFE_SPREAD = 6;
		private final float full;

		Glint(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.full = SIZE * (0.6F + this.random.nextFloat() * 0.6F);
			this.quadSize = this.full;
			this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD + 1);
			this.gravity = 0.0F;
			this.hasPhysics = false;
			this.xd = 0.0;
			this.yd = 0.0;
			this.zd = 0.0;
			this.alpha = 0.9F;
		}

		@Override
		public float getQuadSize(float partial) {
			float t = (this.age + partial) / this.lifetime;
			return this.full * Mth.sin(KMth.clamp(t, 0.0F, 1.0F) * Mth.PI);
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
}
