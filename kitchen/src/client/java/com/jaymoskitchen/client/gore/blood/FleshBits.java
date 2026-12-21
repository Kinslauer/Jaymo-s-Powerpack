/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/Blood.java (the bits of flesh: Blood#burst,
 * Blood#tickDrops for a bit, Blood#fallOffGone) and client/gore/BloodRenderer.java (a bit drawn as a small cube).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: kept in fixed arrays with a cap (fewer on the lighter setting) instead of a list of objects; drawn from a
 * snapshot taken once a frame with nothing made new; where a bit comes to rest it leaves a small Kitchen stain
 * (StainApi#pool) instead of Limb by Limb's splatter; a bit is turned about its height so the lumps aren't all squared up.
 */
package com.jaymoskitchen.client.gore.blood;

import com.jaymoskitchen.client.splat.StainApi;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Bits of flesh thrown out of a tear (Andy's pick, 2026-12-21: "Bits of flesh burst out at the tear and lie about"): small
 * lumps that fly, bounce off what they hit, lie where they stop for {@link TearTuning#BIT_SECONDS} and fade, and fall on when
 * the block under them goes. Each leaves a small stain where it comes to rest (Kitchen's own blood). The chunks a blow takes
 * out of a body (Powers' gouges) and Kitchen's gibs are their own things and stay as they are.
 *
 * <p>Cost: at most {@link TearTuning#MOST_BITS} ({@link TearTuning#MOST_BITS_REDUCED} on the lighter setting); one ray a tick
 * for each bit in flight, a block check every {@link TearTuning#SUPPORT_CHECK_TICKS} for each lying still; a cube (24 corners)
 * each a frame within {@link TearTuning#DRAW_DISTANCE}, from arrays kept for it, nothing made new while drawing.
 */
public final class FleshBits {
	private static final int MAX = TearTuning.MOST_BITS;
	private static final double[] X = new double[MAX], Y = new double[MAX], Z = new double[MAX], OX = new double[MAX], OY = new double[MAX],
		OZ = new double[MAX], VX = new double[MAX], VY = new double[MAX], VZ = new double[MAX];
	private static final float[] SIZE = new float[MAX], SIN = new float[MAX], COS = new float[MAX];
	private static final int[] COLOR = new int[MAX], AGE = new int[MAX];
	/** When each came to rest ({@link Heartbeat#now}); -1 while it moves. */
	private static final long[] RESTING = new long[MAX], BORN = new long[MAX];
	private static int count;
	private static final RandomSource RANDOM = RandomSource.create();
	private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();

	/** This frame's bits to draw: x, y, z (from the camera), half size, sin and cos of the turn each; colour (ARGB) and light. */
	private static final float[] DRAW = new float[MAX * 6];
	private static final int[] DRAW_COLOR = new int[MAX], DRAW_LIGHT = new int[MAX];
	private static int drawn;
	/** The face shades: top, bottom, and the four sides (a lump lit from above). */
	private static final float[] SHADE = {1.0F, 0.5F, 0.8F, 0.8F, 0.65F, 0.65F};
	/** Each face's corners (as ±1 on x, y, z) and its normal. */
	private static final float[][] FACES = {
		{-1, 1, -1, -1, 1, 1, 1, 1, 1, 1, 1, -1, 0, 1, 0},
		{-1, -1, -1, 1, -1, -1, 1, -1, 1, -1, -1, 1, 0, -1, 0},
		{-1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1, -1, 0, 0, -1},
		{-1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1, 0, 0, 1},
		{-1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1, -1, 0, 0},
		{1, -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1, 0, 0}};
	/** Draws {@link #DRAW}: made once, so nothing is made new each frame. */
	private static final SubmitNodeCollector.CustomGeometryRenderer CUBES = (pose, buffer) -> {
		float u0 = StainApi.solidU(0.25F), u1 = StainApi.solidU(0.75F), v0 = StainApi.solidV(0.25F), v1 = StainApi.solidV(0.75F);
		for (int i = 0; i < drawn; i++) {
			int o = i * 6;
			float cx = DRAW[o], cy = DRAW[o + 1], cz = DRAW[o + 2], half = DRAW[o + 3], sin = DRAW[o + 4], cos = DRAW[o + 5];
			int color = DRAW_COLOR[i], light = DRAW_LIGHT[i];
			for (int f = 0; f < FACES.length; f++) {
				float[] face = FACES[f];
				int shaded = shade(color, SHADE[f]);
				float nx = face[12] * cos - face[14] * sin, nz = face[12] * sin + face[14] * cos;
				for (int k = 0; k < 4; k++) {
					float lx = face[k * 3] * half, ly = face[k * 3 + 1] * half * 0.8F, lz = face[k * 3 + 2] * half;
					float px = cx + lx * cos - lz * sin, pz = cz + lx * sin + lz * cos;
					buffer.addVertex(pose, px, cy + ly, pz).setColor(shaded).setUv(k == 0 || k == 3 ? u0 : u1, k < 2 ? v0 : v1)
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, face[13], nz);
				}
			}
		}
	};

	private FleshBits() {
	}

	static int count() {
		return count;
	}

	static void clear() {
		count = 0;
		drawn = 0;
	}

	/**
	 * {@code bits} bits of flesh of a body with {@code color} blood (RGB), out of {@code x, y, z} round the way
	 * {@code dx, dy, dz} (a unit vector), carried along by the body's own {@code moveX, moveY, moveZ}.
	 */
	static void burst(double x, double y, double z, double dx, double dy, double dz, double moveX, double moveY, double moveZ, int color, int bits) {
		for (int n = 0; n < bits; n++) {
			double ax = dx + RANDOM.nextGaussian() * TearTuning.BURST_CONE * 0.6, ay = dy + RANDOM.nextGaussian() * TearTuning.BURST_CONE * 0.6,
				az = dz + RANDOM.nextGaussian() * TearTuning.BURST_CONE * 0.6;
			double len = Math.sqrt(ax * ax + ay * ay + az * az);
			if (len < 1.0E-4) {
				continue;
			}
			double speed = Mth.lerp(RANDOM.nextDouble(), TearTuning.BIT_SPEED_MIN, TearTuning.BIT_SPEED_MAX);
			add(x, y, z, ax / len * speed + moveX, ay / len * speed + moveY + 0.05, az / len * speed + moveZ, color,
				Mth.lerp(RANDOM.nextFloat(), TearTuning.BIT_MIN, TearTuning.BIT_MAX));
		}
	}

	private static void add(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		int cap = Heartbeat.thin() ? TearTuning.MOST_BITS_REDUCED : MAX;
		while (count >= cap) {
			// the oldest goes first
			int oldest = 0;
			for (int i = 1; i < count; i++) {
				if (BORN[i] < BORN[oldest]) {
					oldest = i;
				}
			}
			kill(oldest);
		}
		int i = count++;
		X[i] = OX[i] = x;
		Y[i] = OY[i] = y;
		Z[i] = OZ[i] = z;
		VX[i] = vx;
		VY[i] = vy;
		VZ[i] = vz;
		SIZE[i] = size;
		float turn = RANDOM.nextFloat() * Mth.TWO_PI;
		SIN[i] = Mth.sin(turn);
		COS[i] = Mth.cos(turn);
		// flesh: the blood's colour toward raw meat, each bit a little darker or lighter
		COLOR[i] = mix(color & 0xFFFFFF, 0x9A3A36, 0.55F, 0.75F + RANDOM.nextFloat() * 0.25F);
		AGE[i] = 0;
		RESTING[i] = -1;
		BORN[i] = Heartbeat.now();
	}

	static void tick(ClientLevel level) {
		long now = Heartbeat.now();
		boolean check = now % TearTuning.SUPPORT_CHECK_TICKS == 0;
		long life = (TearTuning.BIT_SECONDS + TearTuning.BIT_FADE_SECONDS) * 20L;
		for (int i = count - 1; i >= 0; i--) {
			OX[i] = X[i];
			OY[i] = Y[i];
			OZ[i] = Z[i];
			if (RESTING[i] >= 0) {
				if (now - RESTING[i] > life) {
					kill(i);
				} else if (check && !holds(level, X[i], Y[i] - SIZE[i] * 0.4 - TearTuning.FALLEN_OFF, Z[i])) {
					// the block under it went: it falls on
					RESTING[i] = -1;
					AGE[i] = 0;
				}
				continue;
			}
			if (++AGE[i] > TearTuning.BIT_LIFE || !level.hasChunkAt(POS.set(X[i], Y[i], Z[i]))) {
				kill(i);
				continue;
			}
			VY[i] -= TearTuning.DROP_GRAVITY;
			VX[i] *= TearTuning.DROP_DRAG;
			VY[i] *= TearTuning.DROP_DRAG;
			VZ[i] *= TearTuning.DROP_DRAG;
			Vec3 from = new Vec3(X[i], Y[i], Z[i]), to = new Vec3(X[i] + VX[i], Y[i] + VY[i], Z[i] + VZ[i]);
			BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() != HitResult.Type.BLOCK) {
				X[i] = to.x;
				Y[i] = to.y;
				Z[i] = to.z;
				continue;
			}
			// back off the face it hit, losing most of its speed, until it lies still
			Direction face = hit.getDirection();
			double nx = face.getStepX(), ny = face.getStepY(), nz = face.getStepZ();
			Vec3 at = hit.getLocation();
			double half = SIZE[i] * 0.4;
			X[i] = at.x + nx * half;
			Y[i] = at.y + ny * half;
			Z[i] = at.z + nz * half;
			double into = VX[i] * nx + VY[i] * ny + VZ[i] * nz;
			VX[i] = (VX[i] - (1 + TearTuning.BIT_BOUNCE) * into * nx) * 0.5;
			VY[i] = (VY[i] - (1 + TearTuning.BIT_BOUNCE) * into * ny) * 0.5;
			VZ[i] = (VZ[i] - (1 + TearTuning.BIT_BOUNCE) * into * nz) * 0.5;
			if (face == Direction.UP && Math.sqrt(VX[i] * VX[i] + VY[i] * VY[i] + VZ[i] * VZ[i]) < TearTuning.BIT_REST_SPEED) {
				RESTING[i] = now;
				VX[i] = VY[i] = VZ[i] = 0.0;
				// a little blood where it lies, Kitchen's own stain
				StainApi.pool(level, at.x, at.y, at.z, COLOR[i], SIZE[i] * TearTuning.BIT_STAIN, 1.0F, 1.0F, 0.8F, false);
			}
		}
	}

	/** Whether something at {@code x, y, z} holds a bit up. */
	private static boolean holds(ClientLevel level, double x, double y, double z) {
		POS.set(x, y, z);
		return !level.getBlockState(POS).getCollisionShape(level, POS).isEmpty();
	}

	/** Bit {@code i} gone: the last one takes its place. */
	private static void kill(int i) {
		int last = --count;
		if (i != last) {
			X[i] = X[last];
			Y[i] = Y[last];
			Z[i] = Z[last];
			OX[i] = OX[last];
			OY[i] = OY[last];
			OZ[i] = OZ[last];
			VX[i] = VX[last];
			VY[i] = VY[last];
			VZ[i] = VZ[last];
			SIZE[i] = SIZE[last];
			SIN[i] = SIN[last];
			COS[i] = COS[last];
			COLOR[i] = COLOR[last];
			AGE[i] = AGE[last];
			RESTING[i] = RESTING[last];
			BORN[i] = BORN[last];
		}
	}

	static void render(LevelRenderContext context) {
		ClientLevel level = Minecraft.getInstance().level;
		if (count == 0 || level == null || !Heartbeat.shown()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		long now = Heartbeat.now();
		float alpha = StainApi.opacity();
		double far = TearTuning.DRAW_DISTANCE * TearTuning.DRAW_DISTANCE;
		int n = 0;
		for (int i = 0; i < count; i++) {
			double x = Mth.lerp(partial, OX[i], X[i]), y = Mth.lerp(partial, OY[i], Y[i]), z = Mth.lerp(partial, OZ[i], Z[i]);
			double rx = x - camera.x, ry = y - camera.y, rz = z - camera.z;
			if (rx * rx + ry * ry + rz * rz > far) {
				continue;
			}
			float fade = RESTING[i] < 0 ? 1.0F : Mth.clamp((TearTuning.BIT_SECONDS + TearTuning.BIT_FADE_SECONDS - (now - RESTING[i] + partial) / 20.0F)
				/ TearTuning.BIT_FADE_SECONDS, 0.0F, 1.0F);
			if (fade <= 0.0F) {
				continue;
			}
			int o = n * 6;
			DRAW[o] = (float) rx;
			DRAW[o + 1] = (float) ry;
			DRAW[o + 2] = (float) rz;
			DRAW[o + 3] = SIZE[i] * 0.5F;
			DRAW[o + 4] = SIN[i];
			DRAW[o + 5] = COS[i];
			DRAW_COLOR[n] = Math.round(0xFF * fade * Math.max(0.6F, alpha)) << 24 | COLOR[i];
			DRAW_LIGHT[n] = LightCoordsUtil.getLightCoords(level, POS.set(x, y, z));
			n++;
		}
		drawn = n;
		if (n == 0) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(StainApi.sheet()), CUBES);
	}

	/** {@code rgb}'s colour this much ({@code shade}) as bright, the alpha kept. */
	private static int shade(int argb, float shade) {
		int r = Math.round((argb >> 16 & 0xFF) * shade), g = Math.round((argb >> 8 & 0xFF) * shade), b = Math.round((argb & 0xFF) * shade);
		return argb & 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** {@code a} mixed {@code t} of the way to {@code b} (RGB), then {@code bright} as bright. */
	private static int mix(int a, int b, float t, float bright) {
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF) * bright);
		int g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF) * bright);
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF) * bright);
		return Math.clamp(r, 0, 255) << 16 | Math.clamp(g, 0, 255) << 8 | Math.clamp(bl, 0, 255);
	}
}
