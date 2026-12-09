package com.jaymospowers.client.power.nanite.seed;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.SplittableRandom;
import com.jaymospowers.power.nanite.seed.NaniteMass;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/**
 * One lifted mass, as nanites: every block crumbles into its own texture's pixels as tiny cubes (the size of a body's
 * nanites), and those cubes do everything the mass does. They peel off the blocks and stream to where you look; carried,
 * they're a loose, living swarm in the blocks' shape that sloshes and trails as you swing it about; thrown, they pack
 * together and splat where they land; set down, they stream into the spot and settle onto the new blocks' faces. Water is
 * see-through droplets that pour down out of the swarm into the hole and splash.
 *
 * Positions are kept relative to a fixed spot in the world (where the mass first showed up), in blocks.
 */
final class MassSwarm {
	/** The most cubes one mass is drawn with; past that, each cube stands for 2 by 2 pixels (twice the size). */
	static int budget = 9000;

	final int entityId;
	final boolean water;
	private final double ox;
	private final double oy;
	private final double oz;
	final int n;
	private final float[] p;
	private final float[] v;
	/** Each grain's spot in the mass (blocks, from its middle, before turning with whoever holds it). */
	private final float[] home;
	private final int[] color;
	private final float[] half;
	private final float[] stiff;
	private final float[] phase;
	/** Lifting: when each grain lets go of its block (game seconds). */
	private final float[] releaseAt;
	/** Nanite light on each grain (0 to 1), cooling. */
	private final float[] glow;
	/** Gone (a drop that landed in the water). */
	private final boolean[] dead;
	/** A few grains roam loose around the swarm: how far (0 = not one of them). */
	private final float[] stray;

	// what the mass is doing (its entity)
	private double cx;
	private double cy;
	private double cz;
	private double lastCx = Double.NaN;
	private double lastCy;
	private double lastCz;
	private float velX;
	private float velY;
	private float velZ;
	private float yaw;
	byte mode;
	private byte lastMode = -1;
	private float modeSince;
	/** The mass is gone from the world (it became blocks, or went out of reach). */
	boolean gone;
	private float goneAt;
	float time = Float.NaN;
	/** How much of each grain is left (1, shrinking to 0 as the real blocks take over). */
	private float size = 1.0F;
	private final SplittableRandom random;

	private MassSwarm(final int entityId, final boolean water, final double ox, final double oy, final double oz, final int n) {
		this.entityId = entityId;
		this.water = water;
		this.ox = ox;
		this.oy = oy;
		this.oz = oz;
		this.n = n;
		this.p = new float[n * 3];
		this.v = new float[n * 3];
		this.home = new float[n * 3];
		this.color = new int[n];
		this.half = new float[n];
		this.stiff = new float[n];
		this.phase = new float[n];
		this.releaseAt = new float[n];
		this.glow = new float[n];
		this.dead = new boolean[n];
		this.stray = new float[n];
		this.random = new SplittableRandom(entityId * 7919L + 17L);
	}

	/**
	 * The swarm for a mass seen for the first time. {@code fresh}: it was only just lifted, so its grains start on the
	 * blocks they came from (at {@code home} plus their offsets) and peel off from there; otherwise they start in place.
	 */
	static MassSwarm of(final NaniteMass mass, final double x, final double y, final double z, final boolean fresh, final float now) {
		final NaniteMass.Blocks blocks = mass.blocks();
		final boolean water = blocks.water();
		final int count = blocks.count();
		final net.minecraft.world.phys.Vec3 middle = blocks.middle();
		final LongOpenHashSet occupied = new LongOpenHashSet();
		for (int i = 0; i < count; i++) {
			occupied.add(BlockPos.asLong(blocks.offsets()[i * 3], blocks.offsets()[i * 3 + 1], blocks.offsets()[i * 3 + 2]));
		}
		final BlockPos tintAt = BlockPos.containing(x, y, z);
		// how fine: every pixel, or (a very big mass) every 2 by 2
		int total = 0;
		for (int i = 0; i < count; i++) {
			total += water ? 216 : Grains.of(blocks.state(i), tintAt).count();
		}
		final boolean coarse = !water && total > budget;
		final int dropsPerBlock = water ? Mth.clamp(budget / Math.max(1, count), 8, 216) : 0;
		// first count what will be shown (sides against another block of it are hidden inside)
		int n = 0;
		for (int i = 0; i < count; i++) {
			if (water) {
				n += dropsPerBlock;
				continue;
			}
			final Grains.Set set = coarse ? Grains.coarse(blocks.state(i), tintAt) : Grains.of(blocks.state(i), tintAt);
			final int covered = covered(blocks, i, occupied);
			for (int g = 0; g < set.count(); g++) {
				if (set.cull()[g] < 0 || (covered & (1 << set.cull()[g])) == 0) {
					n++;
				}
			}
		}
		final MassSwarm swarm = new MassSwarm(mass.getId(), water, x, y, z, Math.max(1, n));
		final BlockPos from = mass.home();
		int k = 0;
		final int waterColor = mass.level() instanceof net.minecraft.client.multiplayer.ClientLevel client
			? net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(client, tintAt) : 0x3F76E4;
		for (int i = 0; i < count; i++) {
			final float bx = (float) (blocks.offsets()[i * 3] - middle.x);
			final float by = (float) (blocks.offsets()[i * 3 + 1] - middle.y);
			final float bz = (float) (blocks.offsets()[i * 3 + 2] - middle.z);
			if (water) {
				final int across = Math.max(2, Math.round((float) Math.cbrt(dropsPerBlock)));
				for (int d = 0; d < dropsPerBlock && k < swarm.n; d++) {
					final int a = d % across;
					final int b = (d / across) % across;
					final int c = d / (across * across) % across;
					swarm.home[k * 3] = bx + (a + 0.2F + 0.6F * swarm.rand()) / across;
					swarm.home[k * 3 + 1] = by + (b + 0.2F + 0.6F * swarm.rand()) / across * 0.9F;
					swarm.home[k * 3 + 2] = bz + (c + 0.2F + 0.6F * swarm.rand()) / across;
					// mostly the water's own blue, a few catching the light
					final float shade = swarm.rand() < 0.12F ? 1.5F + 0.3F * swarm.rand() : 0.85F + 0.3F * swarm.rand();
					swarm.color[k] = (0x9C << 24) | scale(waterColor, shade);
					swarm.half[k] = 0.5F / 16.0F * (0.75F + 0.35F * swarm.rand());
					k++;
				}
				continue;
			}
			final Grains.Set set = coarse ? Grains.coarse(blocks.state(i), tintAt) : Grains.of(blocks.state(i), tintAt);
			final int covered = covered(blocks, i, occupied);
			for (int g = 0; g < set.count() && k < swarm.n; g++) {
				if (set.cull()[g] >= 0 && (covered & (1 << set.cull()[g])) != 0) {
					continue;
				}
				swarm.home[k * 3] = bx + set.spots()[g * 3];
				swarm.home[k * 3 + 1] = by + set.spots()[g * 3 + 1];
				swarm.home[k * 3 + 2] = bz + set.spots()[g * 3 + 2];
				swarm.color[k] = set.colors()[g];
				swarm.half[k] = (coarse ? 1.0F : 0.5F) / 16.0F * 0.86F;
				k++;
			}
		}
		for (int g = 0; g < swarm.n; g++) {
			swarm.stiff[g] = 0.65F + 0.7F * swarm.rand();
			swarm.phase[g] = swarm.rand() * 40.0F;
			swarm.stray[g] = swarm.rand() < 0.07F ? 0.12F + 0.25F * swarm.rand() : 0.0F;
		}
		// where they start: on the blocks they came from (just lifted), or already in the swarm
		final double startX = fresh ? from.getX() + middle.x : x;
		final double startY = fresh ? from.getY() + middle.y : y;
		final double startZ = fresh ? from.getZ() + middle.z : z;
		float lowest = Float.MAX_VALUE;
		float highest = -Float.MAX_VALUE;
		for (int g = 0; g < swarm.n; g++) {
			lowest = Math.min(lowest, swarm.home[g * 3 + 1]);
			highest = Math.max(highest, swarm.home[g * 3 + 1]);
		}
		for (int g = 0; g < swarm.n; g++) {
			swarm.p[g * 3] = (float) (startX - x) + swarm.home[g * 3];
			swarm.p[g * 3 + 1] = (float) (startY - y) + swarm.home[g * 3 + 1];
			swarm.p[g * 3 + 2] = (float) (startZ - z) + swarm.home[g * 3 + 2];
			if (fresh) {
				// the top lets go first, the bottom last, a little at random
				final float up = (swarm.home[g * 3 + 1] - lowest) / Math.max(0.01F, highest - lowest);
				swarm.releaseAt[g] = now + 0.03F + 0.3F * (1.0F - up) + 0.08F * swarm.rand();
			} else {
				swarm.releaseAt[g] = now - 1.0F;
			}
		}
		swarm.time = now;
		swarm.cx = x;
		swarm.cy = y;
		swarm.cz = z;
		return swarm;
	}

	private static int covered(final NaniteMass.Blocks blocks, final int i, final LongOpenHashSet occupied) {
		final int ox = blocks.offsets()[i * 3];
		final int oy = blocks.offsets()[i * 3 + 1];
		final int oz = blocks.offsets()[i * 3 + 2];
		int covered = 0;
		for (int face = 0; face < 6; face++) {
			final int dx = face == 0 ? -1 : face == 1 ? 1 : 0;
			final int dy = face == 2 ? -1 : face == 3 ? 1 : 0;
			final int dz = face == 4 ? -1 : face == 5 ? 1 : 0;
			if (occupied.contains(BlockPos.asLong(ox + dx, oy + dy, oz + dz))) {
				covered |= 1 << face;
			}
		}
		return covered;
	}

	private float rand() {
		return (float) this.random.nextDouble();
	}

	private static int scale(final int rgb, final float by) {
		final int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * by));
		final int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * by));
		final int b = Math.min(255, Math.round((rgb & 0xFF) * by));
		return (r << 16) | (g << 8) | b;
	}

	/** The mass, as its entity is right now (its middle, its turn, what it's doing). */
	void follow(final double x, final double y, final double z, final float yaw, final byte mode) {
		this.cx = x;
		this.cy = y;
		this.cz = z;
		this.yaw = yaw;
		this.mode = mode;
	}

	/** Its entity is gone (it became blocks or water; or went out of reach). */
	void lose(final float now) {
		if (!this.gone) {
			this.gone = true;
			this.goneAt = now;
		}
	}

	/** Done: nothing left to show. */
	boolean finished() {
		return this.size <= 0.0F;
	}

	// ------------------------------------------------------------------ moving

	void update(final float now) {
		final float dt = Mth.clamp(now - this.time, 0.0F, 0.1F);
		this.time = now;
		if (dt <= 0.0F) {
			return;
		}
		// the middle's own speed (for the grains to keep up with it without trailing far behind)
		if (!Double.isNaN(this.lastCx)) {
			final float k = Math.min(1.0F, dt * 12.0F);
			this.velX += ((float) ((this.cx - this.lastCx) / dt) - this.velX) * k;
			this.velY += ((float) ((this.cy - this.lastCy) / dt) - this.velY) * k;
			this.velZ += ((float) ((this.cz - this.lastCz) / dt) - this.velZ) * k;
		}
		final float speed = (float) Math.sqrt(this.velX * this.velX + this.velY * this.velY + this.velZ * this.velZ);
		if (this.mode != this.lastMode) {
			this.changed(this.lastMode, this.mode, speed);
			this.lastMode = this.mode;
			this.modeSince = now;
		}
		this.lastCx = this.cx;
		this.lastCy = this.cy;
		this.lastCz = this.cz;

		final boolean landed = this.mode == NaniteMass.LANDED || this.gone;
		final boolean pouring = this.water && landed;
		// how loose, how big and how quick the swarm is, by what it's doing
		final float loose;
		final float spread;
		final float omega;
		switch (this.mode) {
			case NaniteMass.THROWN -> {
				loose = 0.35F;
				spread = 0.82F;
				omega = 17.0F;
			}
			case NaniteMass.RETURNING -> {
				loose = 0.6F;
				spread = 0.9F;
				omega = 13.0F;
			}
			case NaniteMass.PLACING -> {
				loose = Math.max(0.0F, 0.5F - (now - this.modeSince) * 1.5F);
				spread = 1.0F;
				omega = 13.0F;
			}
			case NaniteMass.LANDED -> {
				loose = 0.0F;
				spread = 1.0F;
				omega = 22.0F;
			}
			default -> {
				loose = 1.0F;
				spread = 1.0F;
				omega = 9.0F;
			}
		}
		// the real blocks take over: the grains settle onto their faces, then shrink away into them
		if (landed && !this.water) {
			final float since = now - (this.mode == NaniteMass.LANDED ? this.modeSince : this.goneAt);
			this.size = 1.0F - smooth((since - 0.12F) / 0.3F);
		} else if (this.gone && !this.water) {
			this.size = 1.0F - smooth((now - this.goneAt) / 0.3F);
		}
		final float yawRad = -this.yaw * Mth.DEG_TO_RAD;
		final float cos = Mth.cos(yawRad);
		final float sin = Mth.sin(yawRad);
		final float mx = (float) (this.cx - this.ox);
		final float my = (float) (this.cy - this.oy);
		final float mz = (float) (this.cz - this.oz);
		final int steps = Math.max(1, (int) Math.ceil(dt / (1.0F / 120.0F)));
		final float h = dt / steps;
		final float wobble = this.water ? 0.07F : 0.035F;
		int alive = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.dead[i]) {
				continue;
			}
			alive++;
			final int o = i * 3;
			this.glow[i] *= (float) Math.exp(-3.0 * dt);
			if (now < this.releaseAt[i]) {
				continue; // still part of the block it came from
			}
			if (this.releaseAt[i] > now - dt && this.releaseAt[i] <= now) {
				// letting go: a little hop off the block, lighting up as the nanites wake
				this.v[o] += (this.rand() - 0.5F) * 0.8F;
				this.v[o + 1] += 0.9F + this.rand() * 0.8F;
				this.v[o + 2] += (this.rand() - 0.5F) * 0.8F;
				this.glow[i] = 0.3F + 0.2F * this.rand();
			}
			// water being set down pours out of the swarm as it goes, a drop at a time over half a second (a falling
			// stream, not a cube of drops dropped into the hole)
			final boolean pourNow = pouring || this.water && this.mode == NaniteMass.PLACING
				&& now - this.modeSince > 0.5F * (this.phase[i] / Mth.TWO_PI - (float) Math.floor(this.phase[i] / Mth.TWO_PI));
			if (pourNow) {
				// out of the swarm and down into the hole, splashing into the water there
				this.v[o + 1] -= 24.0F * dt;
				this.v[o] *= (float) Math.exp(-1.5 * dt);
				this.v[o + 2] *= (float) Math.exp(-1.5 * dt);
				for (int a = 0; a < 3; a++) {
					this.p[o + a] += this.v[o + a] * dt;
				}
				final double wx = this.ox + this.p[o];
				final double wy = this.oy + this.p[o + 1];
				final double wz = this.oz + this.p[o + 2];
				final net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
				if (level != null && this.v[o + 1] < 0.0F) {
					final BlockPos at = BlockPos.containing(wx, wy, wz);
					if (!level.getFluidState(at).isEmpty() && wy < at.getY() + level.getFluidState(at).getHeight(level, at)
						|| com.jaymospowers.client.power.nanite.world.NaniteWorld.at(wx, wy, wz) == com.jaymospowers.client.power.nanite.world.NaniteWorld.SOLID) {
						this.dead[i] = true;
						SeedLook.splash(wx, wy, wz, this.color[i]);
					}
				}
				if (now - this.modeSince > 3.0F) {
					this.dead[i] = true;
				}
				continue;
			}
			// where it belongs right now: its spot in the mass (turned), plus a little life
			float lx = this.home[o] * spread;
			float ly = this.home[o + 1] * spread;
			float lz = this.home[o + 2] * spread;
			if (loose > 0.0F) {
				final float ph = this.phase[i];
				lx += loose * wobble * Mth.sin(now * 2.3F + ph);
				ly += loose * wobble * Mth.sin(now * 1.9F + ph * 1.7F);
				lz += loose * wobble * Mth.sin(now * 2.7F + ph * 0.6F);
				final float r = this.stray[i] * loose;
				if (r > 0.0F) {
					// a stray: wheeling round its spot, like a nanite on an errand
					final float spin = now * (1.6F + (ph % 1.0F)) + ph;
					lx += r * Mth.cos(spin);
					ly += r * 0.6F * Mth.sin(spin * 1.3F);
					lz += r * Mth.sin(spin);
				}
			}
			final float tx = mx + lx * cos + lz * sin;
			final float ty = my + ly;
			final float tz = mz - lx * sin + lz * cos;
			final float w = omega * this.stiff[i];
			final float kk = w * w;
			final float damp = 2.0F * w;
			for (int sub = 0; sub < steps; sub++) {
				this.v[o] += (kk * (tx - this.p[o]) + damp * (this.velX - this.v[o])) * h;
				this.v[o + 1] += (kk * (ty - this.p[o + 1]) + damp * (this.velY - this.v[o + 1])) * h;
				this.v[o + 2] += (kk * (tz - this.p[o + 2]) + damp * (this.velZ - this.v[o + 2])) * h;
				this.p[o] += this.v[o] * h;
				this.p[o + 1] += this.v[o + 1] * h;
				this.p[o + 2] += this.v[o + 2] * h;
			}
		}
		if (this.water && (landed || this.gone)) {
			this.size = alive == 0 ? 0.0F : 1.0F;
			if (this.gone && now - this.goneAt > 3.0F) {
				this.size = 0.0F;
			}
		}
	}

	/** What it's doing changed: thrown things that stop splat, set-down things click into place. */
	private void changed(final byte from, final byte to, final float speed) {
		if (from == NaniteMass.THROWN && (to == NaniteMass.LANDED || to == NaniteMass.PLACING || to == NaniteMass.RETURNING)) {
			// it hit something: the grains splash out the way it was going, then gather onto the new blocks
			final float s = Math.max(1.0F, speed);
			final float dx = this.velX / s;
			final float dy = this.velY / s;
			final float dz = this.velZ / s;
			for (int i = 0; i < this.n; i++) {
				final int o = i * 3;
				final float spray = 0.25F + 0.35F * this.rand();
				this.v[o] += (dx * 0.5F + (this.rand() - 0.5F)) * s * spray;
				this.v[o + 1] += (Math.abs(dy) * 0.3F + this.rand() * 0.6F) * s * spray;
				this.v[o + 2] += (dz * 0.5F + (this.rand() - 0.5F)) * s * spray;
				if (this.rand() < 0.25F) {
					this.glow[i] = Math.max(this.glow[i], 0.35F + 0.3F * this.rand()); // (a glint here and there, not a glowing lump)
				}
			}
		}
		if (to == NaniteMass.THROWN) {
			for (int i = 0; i < this.n; i++) {
				if (this.rand() < 0.15F) {
					this.glow[i] = Math.max(this.glow[i], 0.3F + 0.3F * this.rand());
				}
			}
		}
	}

	private static float smooth(final float x) {
		if (x <= 0.0F) {
			return 0.0F;
		}
		if (x >= 1.0F) {
			return 1.0F;
		}
		return x * x * (3.0F - 2.0F * x);
	}

	// ------------------------------------------------------------------ drawing

	/** The grains, relative to the camera at {@code ex, ey, ez}. */
	void draw(final CubeBatch batch, final com.mojang.blaze3d.vertex.VertexConsumer buffer, final double ex, final double ey, final double ez,
		final int light) {
		final float fx = (float) (this.ox - ex);
		final float fy = (float) (this.oy - ey);
		final float fz = (float) (this.oz - ez);
		final float grow = this.size;
		if (grow <= 0.0F) {
			return;
		}
		for (int i = 0; i < this.n; i++) {
			if (this.dead[i]) {
				continue;
			}
			final int o = i * 3;
			final float h = this.half[i] * grow;
			// a falling drop is drawn out along its fall
			final float stretch = this.water ? 1.0F + Math.min(2.5F, Math.abs(this.v[o + 1]) * 0.12F) : 1.0F;
			batch.cubeToward(buffer, fx + this.p[o], fy + this.p[o + 1], fz + this.p[o + 2], h, h * stretch, this.color[i], light,
				net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, !this.water);
		}
	}

	/** The nanite light on grains that have it (letting go, splashing, a few at random while carried). */
	void drawGlow(final com.mojang.blaze3d.vertex.VertexConsumer buffer, final org.joml.Matrix4f m, final double ex, final double ey, final double ez,
		final float[] axes, final org.joml.Vector3f at) {
		final float fx = (float) (this.ox - ex);
		final float fy = (float) (this.oy - ey);
		final float fz = (float) (this.oz - ez);
		if (this.size <= 0.0F) {
			return;
		}
		// a few at random light up for a moment while it's carried: it's alive
		if (this.mode == NaniteMass.CARRIED && !this.gone) {
			for (int k = 0; k < 2; k++) {
				final int i = this.random.nextInt(this.n);
				if (this.rand() < 0.5F) {
					this.glow[i] = Math.max(this.glow[i], 0.6F);
				}
			}
		}
		for (int i = 0; i < this.n; i++) {
			final float g = this.glow[i];
			if (g < 0.06F || this.dead[i]) {
				continue;
			}
			final int o = i * 3;
			m.transformPosition(fx + this.p[o], fy + this.p[o + 1], fz + this.p[o + 2], at);
			com.jaymospowers.client.power.nanite.look.Glow.box(buffer, at.x, at.y, at.z, axes, com.jaymospowers.client.power.nanite.look.Glow.color(g * 0.9F, 0.45F));
		}
	}

	/** Roughly where the swarm is (world), for its light. */
	BlockPos where() {
		return BlockPos.containing(this.cx, this.cy, this.cz);
	}

	/** Its middle (world), and the share of grains still hanging on their blocks (for the tests). */
	String describe() {
		int waiting = 0;
		int dead = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.time < this.releaseAt[i]) {
				waiting++;
			}
			if (this.dead[i]) {
				dead++;
			}
		}
		return String.format("swarm %d grains (%s), mode %d, size %.2f, waiting %d, gone %d, at %.2f %.2f %.2f", this.n, this.water ? "water" : "blocks",
			this.mode, this.size, waiting, dead, this.cx, this.cy, this.cz);
	}
}
