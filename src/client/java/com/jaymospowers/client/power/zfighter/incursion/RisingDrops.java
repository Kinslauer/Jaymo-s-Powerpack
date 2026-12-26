package com.jaymospowers.client.power.zfighter.incursion;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.smoke.mixin.ParticleAccess;
import com.jaymospowers.power.zfighter.incursion.Upfall;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.DripParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The first sign of a falling world's pull ({@link Upfall}): drops of water leave the grass, the leaves and open water and rise,
 * grains of dust with them off bare ground, thin at first and thick at the end. Falling rain and drips go up too
 * ({@link #turn}). Only for show, so each client makes its own, round its camera; far fewer in low-end mode.
 */
public final class RisingDrops {
	// ---- tuning ----
	/** Spots tried each tick as it first shows, as the worlds touch, and more while it rains; in low-end mode, one in this many. */
	private static final float FIRST = 3.0F, LAST = 9.0F, RAINING = 6.0F, LOW_END = 4.0F;
	/** How far round the camera (blocks), and how far over and under it ground is looked for. */
	private static final double ROUND = 22.0;
	private static final int OVER = 8, UNDER = 20;
	/** How fast they come to rise (blocks a tick, least and spread), how quickly, and how long they last (ticks). */
	private static final double DROP_RISE = 0.16, DROP_SPREAD = 0.16, DUST_RISE = 0.05, DUST_SPREAD = 0.07, GATHERS = 0.06;
	private static final int LASTS = 60, LASTS_SPREAD = 50, FADE = 10;
	/** Their size (half a quad, blocks). */
	private static final float DROP_SIZE = 0.09F, DUST_SIZE = 0.03F;

	private static @Nullable SpriteSet drops, dust;
	/** Whether what falls round the camera is falling up now, and how much of the pull is left. */
	private static boolean turned;
	private static float left;

	/** Whether a kind of particle is rain, or a drip. */
	private static final ClassValue<Boolean> FALLS = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			return DripParticle.class.isAssignableFrom(type) || type.getName().contains("particlerain");
		}
	};

	private RisingDrops() {
	}

	public static void init() {
		ParticleProviderRegistry registry = ParticleProviderRegistry.getInstance();
		registry.register(Upfall.DROP, sprites -> {
			drops = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> new Mote(level, x, y, z, sprites, true, 0xFFFFFF);
		});
		registry.register(Upfall.DUST, sprites -> {
			dust = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> new Mote(level, x, y, z, sprites, false, 0xB8A88C);
		});
		ClientTickEvents.END_CLIENT_TICK.register(RisingDrops::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			turned = turned && level != null;
			return;
		}
		Upfall.Pull pull = Upfall.on(level);
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		turned = pull != null && Upfall.reaches(level, eye.y);
		if (!turned || drops == null || dust == null) {
			return;
		}
		left = pull.left();
		float many = (Mth.lerp(pull.near(), FIRST, LAST) + RAINING * level.getRainLevel(1.0F)) * left / (LowEndMode.on() ? LOW_END : 1.0F);
		RandomSource random = level.getRandom();
		int tries = (int) many + (random.nextFloat() < many - (int) many ? 1 : 0);
		for (int i = 0; i < tries; i++) {
			// (thicker nearer the camera, where they're seen)
			double r = ROUND * random.nextDouble(), a = random.nextDouble() * Math.PI * 2.0;
			lift(minecraft, level, eye.x + Math.cos(a) * r, eye.y, eye.z + Math.sin(a) * r, random);
		}
	}

	/** One off the highest ground near the camera's height at (x, z), if there's any. */
	private static void lift(Minecraft minecraft, ClientLevel level, double x, double eye, double z, RandomSource random) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(x, eye + OVER, z).mutable();
		if (!level.getBlockState(pos).isAir()) {
			return;
		}
		for (int i = 0; i < OVER + UNDER; i++) {
			BlockState state = level.getBlockState(pos.setY(pos.getY() - 1));
			if (state.isAir()) {
				continue;
			}
			boolean water = state.getFluidState().is(FluidTags.WATER);
			if (!water && !state.getFluidState().isEmpty()) {
				return;
			}
			boolean wet = water || state.is(BlockTags.LEAVES) || state.is(BlockTags.SNOW) || state.is(BlockTags.ICE) || state.canBeReplaced()
				|| level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
			double y = pos.getY() + (water ? 0.92 : state.canBeReplaced() ? 0.5 : 1.02);
			if (wet && (water || random.nextInt(4) != 0) || level.getRainLevel(1.0F) > random.nextFloat()) {
				minecraft.particleEngine.add(new Mote(level, x, y, z, drops, true, 0xFFFFFF));
			} else {
				minecraft.particleEngine.add(new Mote(level, x, y, z, dust, false, state.getMapColor(level, pos).col));
			}
			return;
		}
	}

	/** (After each particle's tick) What fell this tick, if it's rain or a drip, has risen that much instead. */
	public static void turn(Particle particle) {
		if (!turned || !FALLS.get(particle.getClass())) {
			return;
		}
		ParticleAccess at = (ParticleAccess) particle;
		double fell = at.jaymospowers$yo() - at.jaymospowers$y();
		if (fell > 0.0) {
			// (as the pull goes, it hangs, and then falls again)
			particle.move(0.0, fell * 2.0 * left, 0.0);
		}
	}

	/** A drop, or a grain of dust. It gathers speed as it leaves the ground, and stops under whatever is over it. */
	private static final class Mote extends SingleQuadParticle {
		private final double rise;
		private final float most;

		Mote(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean drop, int rgb) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.rise = drop ? DROP_RISE + this.random.nextDouble() * DROP_SPREAD : DUST_RISE + this.random.nextDouble() * DUST_SPREAD;
			this.quadSize = (drop ? DROP_SIZE : DUST_SIZE) * (0.7F + this.random.nextFloat() * 0.6F);
			this.lifetime = LASTS + this.random.nextInt(LASTS_SPREAD + 1);
			this.gravity = 0.0F;
			this.friction = 1.0F;
			this.xd = this.yd = this.zd = 0.0;
			this.most = drop ? 0.75F : 0.9F;
			this.alpha = 0.0F;
			this.setColor((rgb >> 16 & 255) / 255.0F, (rgb >> 8 & 255) / 255.0F, (rgb & 255) / 255.0F);
		}

		@Override
		public void tick() {
			// (once the pull is gone it falls like anything else)
			this.yd += turned ? (this.rise * left - this.yd) * GATHERS : -0.04;
			super.tick();
			if (this.onGround && !turned) {
				this.remove();
				return;
			}
			this.alpha = this.most * Math.min(Mth.clamp(this.age / (float) FADE, 0.0F, 1.0F), Mth.clamp((this.lifetime - this.age) / (float) FADE, 0.0F, 1.0F));
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}
}
