package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.blood.Splat;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3f;

/**
 * Drops of blood in flight: they fall, slow in the air, and each tick look along the way they move for a block (one ray
 * a drop a tick); where they strike one they leave a splat there ({@link Stains#splat}). Into water they cloud it
 * ({@link Water}); into lava they're lost. Drawn as small streaks along the way they fly, facing the camera, in one batch.
 *
 * <p>Cost: at most {@link #MAX} drops ({@link #MAX_REDUCED} on the lighter setting), one ray each a tick, four corners
 * each a frame; a splat from the server throws at most {@link #PER_SPLAT} ({@link #PER_SPLAT_REDUCED}).
 */
final class Drops {
	static final int MAX = 256, MAX_REDUCED = 96, PER_SPLAT = 20, PER_SPLAT_REDUCED = 8;
	/** Ticks a drop flies before it's given up on. */
	static final int LIFE = 100;
	/** Pull down and air slowing, a tick. */
	static final double GRAVITY = 0.045, DRAG = 0.985;
	/** How far off (blocks) a splat from the server is still thrown. */
	static final double RANGE = 48.0;
	/** How wide (blocks) a drop of size 1 is drawn, and how long its streak is (ticks of its speed). */
	static final float WIDTH = 0.07F, STREAK = 0.8F;

	private static final double[] X = new double[MAX], Y = new double[MAX], Z = new double[MAX], OX = new double[MAX], OY = new double[MAX],
		OZ = new double[MAX], VX = new double[MAX], VY = new double[MAX], VZ = new double[MAX];
	private static final float[] SIZE = new float[MAX];
	private static final int[] COLOR = new int[MAX], AGE = new int[MAX];
	/** A bit of blood drawn up off a stain by blood magic: it rises and is gone, never landing. */
	private static final boolean[] RISING = new boolean[MAX];
	/** How long a rising bit lasts (ticks), and how fast it climbs. */
	static final int RISE_LIFE = 18;
	static final double RISE_SPEED = 0.05;
	/** Powers' drops in flight, drawn here this frame as streaks like Kitchen's own: x, y, z, vx, vy, vz each, and colour and size. */
	static final int MAX_STREAKS = 512;
	private static final float[] STREAKS = new float[MAX_STREAKS * 6], STREAK_SIZE = new float[MAX_STREAKS];
	private static final int[] STREAK_COLOR = new int[MAX_STREAKS];
	private static int streaks;
	private static int count;
	private static final RandomSource RANDOM = RandomSource.create();

	private Drops() {
	}

	static int count() {
		return count;
	}

	static void clear() {
		count = 0;
		streaks = 0;
	}

	/** A drop of {@code color} blood {@code size} big at {@code x, y, z}, moving {@code vx, vy, vz} (blocks a tick). */
	static void add(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		int cap = BloodSettings.reduced() ? MAX_REDUCED : MAX;
		if (count >= cap) {
			return;
		}
		int i = count++;
		X[i] = OX[i] = x;
		Y[i] = OY[i] = y;
		Z[i] = OZ[i] = z;
		VX[i] = vx;
		VY[i] = vy;
		VZ[i] = vz;
		COLOR[i] = color;
		SIZE[i] = size;
		AGE[i] = 0;
		RISING[i] = false;
	}

	/** A pixel peeled off a stain by blood magic: a small red bit that rises from {@code x, y, z} and is gone. */
	static void rise(double x, double y, double z, int color) {
		int before = count;
		add(x, y, z, (RANDOM.nextFloat() - 0.5F) * 0.02F, RISE_SPEED, (RANDOM.nextFloat() - 0.5F) * 0.02F, color, 0.35F);
		if (count > before) {
			RISING[count - 1] = true;
			AGE[count - 1] = LIFE - RISE_LIFE;
		}
	}

	/**
	 * One of Powers' drops seen this frame at {@code x, y, z} flying {@code vx, vy, vz}: drawn as a streak like Kitchen's
	 * drops (Andy's pick: flying drops as small red streaks). Kept only for the frame it's given in.
	 */
	static void streak(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		if (streaks >= MAX_STREAKS) {
			return;
		}
		int o = streaks * 6;
		STREAKS[o] = (float) x;
		STREAKS[o + 1] = (float) y;
		STREAKS[o + 2] = (float) z;
		STREAKS[o + 3] = (float) vx;
		STREAKS[o + 4] = (float) vy;
		STREAKS[o + 5] = (float) vz;
		STREAK_COLOR[streaks] = color;
		STREAK_SIZE[streaks] = size;
		streaks++;
	}

	/** Whether there's anything to draw: drops, or streaks given this frame. */
	static boolean any() {
		return count > 0 || streaks > 0;
	}

	/** The server's splat: its drops thrown. */
	static void splat(Splat splat) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!BloodSettings.on() || minecraft.level == null || minecraft.player == null) {
			return;
		}
		if (minecraft.player.distanceToSqr(splat.x(), splat.y(), splat.z()) > RANGE * RANGE) {
			return;
		}
		int n = Math.min(Math.round(splat.count() * BloodSettings.amount()),
			Math.round((BloodSettings.reduced() ? PER_SPLAT_REDUCED : PER_SPLAT) * Math.max(1.0F, BloodSettings.amount())));
		boolean aimed = splat.ax() != 0.0F || splat.ay() != 0.0F || splat.az() != 0.0F;
		for (int k = 0; k < n; k++) {
			double x = splat.x() + Mth.clamp(RANDOM.nextGaussian(), -2.0, 2.0) * splat.sx();
			double y = splat.y() + Mth.clamp(RANDOM.nextGaussian(), -2.0, 2.0) * splat.sy();
			double z = splat.z() + Mth.clamp(RANDOM.nextGaussian(), -2.0, 2.0) * splat.sz();
			double vx, vy, vz;
			if (aimed) {
				vx = splat.ax() + (RANDOM.nextFloat() - 0.5F) * 2.0F * splat.speed();
				vy = splat.ay() + (RANDOM.nextFloat() - 0.5F) * 2.0F * splat.speed();
				vz = splat.az() + (RANDOM.nextFloat() - 0.5F) * 2.0F * splat.speed();
			} else if (splat.speed() < 0.02F) {
				// a drip: it just falls
				vx = (RANDOM.nextFloat() - 0.5F) * 0.01F;
				vy = -0.02;
				vz = (RANDOM.nextFloat() - 0.5F) * 0.01F;
			} else {
				// every way round, a little upward
				double yaw = RANDOM.nextFloat() * Mth.TWO_PI, pitch = (RANDOM.nextFloat() - 0.35F) * Math.PI;
				double speed = splat.speed() * (0.5 + RANDOM.nextFloat());
				vx = Math.cos(yaw) * Math.cos(pitch) * speed;
				vy = Math.sin(pitch) * speed + 0.06;
				vz = Math.sin(yaw) * Math.cos(pitch) * speed;
			}
			add(x, y, z, vx, vy, vz, splat.color(), 0.5F + 0.8F * RANDOM.nextFloat());
		}
	}

	static void tick(ClientLevel level) {
		for (int i = count - 1; i >= 0; i--) {
			OX[i] = X[i];
			OY[i] = Y[i];
			OZ[i] = Z[i];
			if (RISING[i]) {
				// drawn up: it climbs, slows and is gone
				X[i] += VX[i];
				Y[i] += VY[i];
				Z[i] += VZ[i];
				VY[i] *= 0.96;
				if (++AGE[i] > LIFE) {
					kill(i);
				}
				continue;
			}
			VY[i] -= GRAVITY;
			VX[i] *= DRAG;
			VY[i] *= DRAG;
			VZ[i] *= DRAG;
			Vec3 from = new Vec3(X[i], Y[i], Z[i]), to = new Vec3(X[i] + VX[i], Y[i] + VY[i], Z[i] + VZ[i]);
			if (++AGE[i] > LIFE || !level.hasChunkAt(BlockPos.containing(to))) {
				kill(i);
				continue;
			}
			BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.BLOCK) {
				if (level.getFluidState(hit.getBlockPos()).isEmpty()) {
					Stains.splat(level, hit, new Vec3(VX[i], VY[i], VZ[i]), COLOR[i], SIZE[i]);
				} else if (level.getFluidState(hit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER)) {
					// into water: a cloud, and the water reddens
					Water.spill(level, hit.getLocation().x, hit.getLocation().y, hit.getLocation().z, COLOR[i], SIZE[i]);
				}
				kill(i);
				continue;
			}
			X[i] = to.x;
			Y[i] = to.y;
			Z[i] = to.z;
		}
	}

	/** Drop {@code i} gone: the last one takes its place. */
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
			COLOR[i] = COLOR[last];
			SIZE[i] = SIZE[last];
			AGE[i] = AGE[last];
			RISING[i] = RISING[last];
		}
	}

	static void render(LevelRenderContext context, ClientLevel level) {
		if (count == 0 && streaks == 0) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int own = count, n = count + streaks;
		// what this frame needs, taken now (the drawing comes later in the frame)
		float[] at = new float[n * 6];
		int[] colors = new int[n], lights = new int[n];
		float[] widths = new float[n];
		int alpha = Math.round(0xE0 * BloodSettings.opacity());
		for (int s = 0; s < streaks; s++) {
			int i = own + s, o = s * 6;
			at[i * 6] = (float) (STREAKS[o] - camera.x);
			at[i * 6 + 1] = (float) (STREAKS[o + 1] - camera.y);
			at[i * 6 + 2] = (float) (STREAKS[o + 2] - camera.z);
			at[i * 6 + 3] = STREAKS[o + 3] * STREAK;
			at[i * 6 + 4] = STREAKS[o + 4] * STREAK;
			at[i * 6 + 5] = STREAKS[o + 5] * STREAK;
			colors[i] = alpha << 24 | STREAK_COLOR[s] & 0xFFFFFF;
			lights[i] = LightCoordsUtil.getLightCoords(level, BlockPos.containing(STREAKS[o], STREAKS[o + 1], STREAKS[o + 2]));
			widths[i] = WIDTH * STREAK_SIZE[s];
		}
		streaks = 0;
		for (int i = 0; i < own; i++) {
			double x = Mth.lerp(partial, OX[i], X[i]), y = Mth.lerp(partial, OY[i], Y[i]), z = Mth.lerp(partial, OZ[i], Z[i]);
			at[i * 6] = (float) (x - camera.x);
			at[i * 6 + 1] = (float) (y - camera.y);
			at[i * 6 + 2] = (float) (z - camera.z);
			at[i * 6 + 3] = (float) (VX[i] * STREAK);
			at[i * 6 + 4] = (float) (VY[i] * STREAK);
			at[i * 6 + 5] = (float) (VZ[i] * STREAK);
			colors[i] = (RISING[i] ? Math.round(alpha * (LIFE - AGE[i]) / (float) RISE_LIFE) : alpha) << 24 | COLOR[i] & 0xFFFFFF;
			lights[i] = LightCoordsUtil.getLightCoords(level, BlockPos.containing(x, y, z));
			widths[i] = WIDTH * SIZE[i];
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(StainSheet.id(0)), (pose, buffer) -> {
			for (int i = 0; i < n; i++) {
				Vector3f head = new Vector3f(at[i * 6], at[i * 6 + 1], at[i * 6 + 2]);
				Vector3f along = new Vector3f(at[i * 6 + 3], at[i * 6 + 4], at[i * 6 + 5]);
				if (along.lengthSquared() < widths[i] * widths[i]) {
					along.set(0.0F, widths[i], 0.0F);
				}
				// across the streak, square to it and to the way to the camera
				Vector3f toCamera = new Vector3f(head).negate();
				Vector3f across = new Vector3f(along).cross(toCamera);
				if (across.lengthSquared() < 1.0E-8F) {
					across.set(widths[i], 0.0F, 0.0F);
				} else {
					across.normalize(widths[i] * 0.5F);
				}
				Vector3f tail = new Vector3f(head).sub(along);
				Vector3f facing = new Vector3f(along).cross(across);
				// wound to face the camera
				boolean flip = facing.dot(toCamera) < 0.0F;
				Vector3f[] corners = {new Vector3f(tail).sub(across), new Vector3f(head).sub(across), new Vector3f(head).add(across), new Vector3f(tail).add(across)};
				float[][] uv = {{0.0F, 1.0F}, {0.0F, 0.0F}, {1.0F, 0.0F}, {1.0F, 1.0F}};
				for (int k = 0; k < 4; k++) {
					int c = flip ? 3 - k : k;
					Vector3f p = corners[c];
					buffer.addVertex(pose, p.x, p.y, p.z).setColor(colors[i]).setUv(StainSheet.u(0, uv[c][0]), StainSheet.v(0, uv[c][1]))
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(lights[i]).setNormal(pose, 0.0F, 1.0F, 0.0F);
				}
			}
		});
	}
}
