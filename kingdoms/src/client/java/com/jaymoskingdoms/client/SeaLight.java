package com.jaymoskingdoms.client;

import com.jaymoskingdoms.astronomy.SunMoon;
import com.jaymoskingdoms.disasters.Storms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

/**
 * Light under the water (Andy's "Fill the oceans with life" picks, 2026-12-11: "Soft sunbeams slanting down in shallow
 * water by day, plus drifting motes"; his answer "shallow water, by day, in clear weather"). While the camera is under
 * open water in the Overworld no deeper than {@link #MAX_DEPTH}, by day and out of the rain, up to {@link #BEAMS} pale shafts
 * hang down from the surface round you, leaning away from the Sun, brightest where they enter and gone by
 * {@link #LENGTH} blocks down. Each one swells in, lingers and fades ({@link #LIFE_MIN} to {@link #LIFE_MAX} ticks), so the
 * light seems to shift with the waves; specks drift in them. They are drawn additively as flat ribbons turned to the
 * camera, with no texture, with or without a shader pack (with one, how they blend is the pack's to decide: not seen yet).
 */
public final class SeaLight {
	/** Shafts at once, how far round the camera they hang, and how far down they reach (blocks). */
	static final int BEAMS = 16, REACH = 18;
	static final float LENGTH = 22.0F;
	/** Deeper than this under the surface, no shafts (Andy: shallow water). */
	static final int MAX_DEPTH = 20;
	/** A shaft's life (ticks) and width (blocks). */
	static final int LIFE_MIN = 80, LIFE_MAX = 220;
	static final float WIDTH_MIN = 0.5F, WIDTH_MAX = 2.2F;
	/** How bright a shaft is at its top, at most (0..1 of additive light), its tint, and how fast it all comes and goes. */
	static final float BRIGHT = 0.16F, EASE = 0.02F;
	static final float RED = 0.75F, GREEN = 0.95F, BLUE = 1.0F;
	/** The Sun's height (sine of its altitude) from which there are shafts, and at which they are full. */
	static final float SUN_FROM = 0.08F, SUN_FULL = 0.35F;
	/** Specks in the light: the chance each tick for each shaft. */
	static final float MOTE_CHANCE = 0.12F;

	private static final float[] X = new float[BEAMS], Y = new float[BEAMS], Z = new float[BEAMS], W = new float[BEAMS], LEN = new float[BEAMS];
	private static final int[] AGE = new int[BEAMS], LIFE = new int[BEAMS];
	private static float strength, leanX, leanZ;

	private SeaLight() {
	}

	public static void register() {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		ClientTickEvents.END_CLIENT_TICK.register(SeaLight::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(SeaLight::render);
	}

	private static void clear() {
		strength = 0.0F;
		java.util.Arrays.fill(LIFE, 0);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		boolean under = minecraft.gameRenderer.mainCamera().getFluidInCamera() == FogType.WATER && level.dimension() == Level.OVERWORLD;
		int surface = under ? surface(level, eye) : Integer.MIN_VALUE;
		Vec3 sun = SunMoon.sun(level, eye);
		float rain = Mth.clamp(Math.max(level.getRainLevel(1.0F), Storms.clientRain), 0.0F, 1.0F);
		float want = 0.0F;
		if (surface != Integer.MIN_VALUE && surface - eye.y <= MAX_DEPTH) {
			want = Mth.clamp(((float)sun.y - SUN_FROM) / (SUN_FULL - SUN_FROM), 0.0F, 1.0F) * (1.0F - rain);
		}
		strength = strength < want ? Math.min(want, strength + EASE) : Math.max(want, strength - EASE);
		if (strength <= 0.0F) {
			java.util.Arrays.fill(LIFE, 0);
			return;
		}
		// they lean away from the Sun, less than its own slant: the water bends the light down
		double flat = Math.sqrt(sun.x * sun.x + sun.z * sun.z);
		float lean = (float)Math.min(0.45, flat / Math.max(0.2, sun.y) * 0.35);
		leanX = flat > 1.0E-4 ? (float)(-sun.x / flat) * lean : 0.0F;
		leanZ = flat > 1.0E-4 ? (float)(-sun.z / flat) * lean : 0.0F;
		RandomSource random = level.getRandom();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < BEAMS; i++) {
			if (AGE[i] >= LIFE[i]) {
				// a new one, somewhere round the camera under open sky
				float x = (float)eye.x + (random.nextFloat() * 2.0F - 1.0F) * REACH, z = (float)eye.z + (random.nextFloat() * 2.0F - 1.0F) * REACH;
				int top = surface(level, new Vec3(x, eye.y, z));
				if (top == Integer.MIN_VALUE || !level.canSeeSky(at.set(Mth.floor(x), top + 1, Mth.floor(z)))) {
					LIFE[i] = 0;
					AGE[i] = 0;
					continue;
				}
				X[i] = x;
				Y[i] = top + 0.9F;
				Z[i] = z;
				W[i] = WIDTH_MIN + random.nextFloat() * (WIDTH_MAX - WIDTH_MIN);
				LEN[i] = Math.min(LENGTH, floorBelow(level, x, top, z));
				LIFE[i] = LIFE_MIN + random.nextInt(LIFE_MAX - LIFE_MIN + 1);
				AGE[i] = 0;
				continue;
			}
			AGE[i]++;
			if (random.nextFloat() < MOTE_CHANCE * strength) {
				float down = random.nextFloat() * LEN[i] * 0.7F;
				level.addParticle(ParticleTypes.UNDERWATER, X[i] + leanX * down + (random.nextFloat() - 0.5F) * W[i], Y[i] - down,
					Z[i] + leanZ * down + (random.nextFloat() - 0.5F) * W[i], 0.0, 0.0, 0.0);
			}
		}
	}

	/** The top water block's height over {@code at}'s column (the camera's own water), or none if not under water there. */
	private static int surface(ClientLevel level, Vec3 at) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(at).mutable();
		if (!level.getFluidState(pos).is(FluidTags.WATER)) {
			// the camera's eye may be just above a column's bed; look a little up first
			pos.move(0, 1, 0);
			if (!level.getFluidState(pos).is(FluidTags.WATER)) {
				return Integer.MIN_VALUE;
			}
		}
		for (int i = 0; i < MAX_DEPTH + 4; i++) {
			if (!level.getFluidState(pos.above()).is(FluidTags.WATER)) {
				return pos.getY();
			}
			pos.move(0, 1, 0);
		}
		return Integer.MIN_VALUE;
	}

	/** How far down from {@code top} the water runs before something solid. */
	private static float floorBelow(ClientLevel level, float x, int top, float z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), top, Mth.floor(z));
		for (int i = 0; i < LENGTH; i++) {
			if (!level.getFluidState(pos).is(FluidTags.WATER)) {
				return i + 1.0F;
			}
			pos.move(0, -1, 0);
		}
		return LENGTH;
	}

	private static void render(LevelRenderContext context) {
		float show = strength;
		if (show <= 0.01F) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		float tick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < BEAMS; i++) {
				if (LIFE[i] <= 0 || AGE[i] >= LIFE[i]) {
					continue;
				}
				// swells in over the first fifth of its life and out over the last
				float life = (AGE[i] + tick) / LIFE[i];
				float fade = Mth.clamp(Math.min(life, 1.0F - life) * 5.0F, 0.0F, 1.0F);
				float bright = BRIGHT * show * fade;
				if (bright <= 0.004F) {
					continue;
				}
				float x0 = (float)(X[i] - camera.x), y0 = (float)(Y[i] - camera.y), z0 = (float)(Z[i] - camera.z);
				float len = LEN[i];
				float x1 = x0 + leanX * len, y1 = y0 - len, z1 = z0 + leanZ * len;
				// turned to the camera round its own axis: sideways is the axis crossed with the way to the camera
				float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
				float mx = (x0 + x1) * 0.5F, my = (y0 + y1) * 0.5F, mz = (z0 + z1) * 0.5F;
				float sx = ay * -mz - az * -my, sy = az * -mx - ax * -mz, sz = ax * -my - ay * -mx;
				float s = Mth.sqrt(sx * sx + sy * sy + sz * sz);
				if (s < 1.0E-4F) {
					continue;
				}
				float half = W[i] * 0.5F / s;
				sx *= half;
				sy *= half;
				sz *= half;
				// nearer than a couple of blocks it would wash the screen: fade it as the camera comes into it
				float near = Mth.clamp((Mth.sqrt(mx * mx + mz * mz) - 1.0F) / 3.0F, 0.0F, 1.0F);
				// (faded by alpha, not by a darker colour: Complementary takes a dark one for a lightning bolt and paints it solid)
				int top = ARGB.colorFromFloat(Math.min(bright * near, 1.0F), RED, GREEN, BLUE);
				int bottom = ARGB.colorFromFloat(0.0F, RED, GREEN, BLUE);
				vertex(buffer, pose, x0 - sx, y0 - sy, z0 - sz, top);
				vertex(buffer, pose, x1 - sx, y1 - sy, z1 - sz, bottom);
				vertex(buffer, pose, x1 + sx, y1 + sy, z1 + sz, bottom);
				vertex(buffer, pose, x0 + sx, y0 + sy, z0 + sz, top);
				// and the back, so it shows from either side
				vertex(buffer, pose, x0 + sx, y0 + sy, z0 + sz, top);
				vertex(buffer, pose, x1 + sx, y1 + sy, z1 + sz, bottom);
				vertex(buffer, pose, x1 - sx, y1 - sy, z1 - sz, bottom);
				vertex(buffer, pose, x0 - sx, y0 - sy, z0 - sz, top);
			}
		});
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int colour) {
		buffer.addVertex(pose, x, y, z).setColor(colour);
	}
}
