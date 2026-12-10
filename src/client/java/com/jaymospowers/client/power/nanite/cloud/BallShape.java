package com.jaymospowers.client.power.nanite.cloud;

import java.util.Arrays;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The ball: the body's own cubes packed into a round ball, layer inside layer, that rolls as you move.
 *
 * Nothing is added or left out. Every cube you can see on the body gets a spot in the ball: the head's
 * cubes end up on top, the feet's at the bottom, the front of the body on the front of the ball. So as it
 * rolls, you can watch the skin's colors turn over. It squashes when it lands or hits a wall and springs
 * back, and it stretches a little when it flies fast.
 *
 * Each spot is a direction from the middle of the ball plus how far out (the outer layer first, each
 * next layer one cube further in), in the ball's own turn. Rolling changes that turn.
 */
final class BallShape implements LiveShape {
	/** As wide as the ball's hitbox (0.8 blocks). */
	static final float RADIUS = 0.4F;
	private static final float GOLDEN = 2.3999632F;
	/** Layers sit one cube apart. */
	private static final float STEP = 1.0F / 16.0F;
	/** A little more than one cube for each patch of a layer, so no gaps show. */
	private static final float FILL = 1.08F;
	/** The squash spring: about 5.5 wobbles a second, settling fast. */
	private static final float SPRING = 34.6F;
	private static final float SPRING_DAMPING = 0.3F;
	/** Peak squash for a hit at this speed (share of the ball's size, per block a second), and the most it ever squashes. */
	private static final float SQUASH_PER_SPEED = 0.021F;
	private static final float MOST_SQUASH = 0.34F;

	private final int n;
	/** Each cube's spot, in the ball's own turn: the direction from the middle. */
	private final float[] dir;
	/** How far out each cube sits (0 for cubes that can't be seen: they wait in the middle, shrunk away). */
	private final float[] out;
	/** Each cube's own turn: standing on the ball's surface, one face out. */
	private final float[] own;
	private final boolean[] hidden;
	private final boolean[] outside;
	private final float[] phase;

	/** The ball's turn: starts as the body's turn when it rolled up, then follows the rolling. */
	private final Quaternionf roll;
	/** How fast it's turning (radians per second, about each world axis). */
	private final Vector3f spin = new Vector3f();
	private final Vector3f velocity = new Vector3f();
	private double lastX = Double.NaN;
	private double lastY;
	private double lastZ;
	private float lastTime = Float.NaN;
	/** The fastest it was falling since it last stopped falling (blocks per second). */
	private float falling;
	/** How flat it is right now (0 round; below 0 it's stretched along the same line), how fast that's changing, and along which line. */
	private float squash;
	private float squashSpeed;
	private final Vector3f squashAxis = new Vector3f(0.0F, 1.0F, 0.0F);

	private BallShape(final int n, final float bodyYaw) {
		this.n = n;
		this.dir = new float[n * 3];
		this.out = new float[n];
		this.own = new float[n * 4];
		this.hidden = new boolean[n];
		this.outside = new boolean[n];
		this.phase = new float[n];
		final float yaw = bodyYaw * Mth.DEG_TO_RAD;
		final Vector3f left = new Vector3f(Mth.cos(yaw), 0.0F, Mth.sin(yaw));
		final Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
		final Vector3f forward = new Vector3f(-Mth.sin(yaw), 0.0F, Mth.cos(yaw));
		this.roll = new Matrix3f(left, up, forward).getNormalizedRotation(new Quaternionf());
	}

	/**
	 * Hands out the spots: each cube's place on the body (positions relative to the feet, the body turned
	 * {@code bodyYaw} degrees) decides where on the ball it goes.
	 */
	static BallShape of(final int n, final float[] pos, final float[] phase, final byte[] priority, final float bodyYaw) {
		final BallShape shape = new BallShape(n, bodyYaw);
		final float yaw = bodyYaw * Mth.DEG_TO_RAD;
		final float leftX = Mth.cos(yaw);
		final float leftZ = Mth.sin(yaw);
		final float forwardX = -Mth.sin(yaw);
		final float forwardZ = Mth.cos(yaw);

		// the cubes that can be seen: how high each sits on the body, and which way it faces from the body's middle
		int m = 0;
		for (int i = 0; i < n; i++) {
			shape.phase[i] = phase[i];
			shape.hidden[i] = priority[i] <= 0;
			if (!shape.hidden[i]) {
				m++;
			}
		}
		if (m == 0) {
			return shape;
		}
		final int[] cubes = new int[m];
		final float[] cubeHeight = new float[n];
		final float[] cubeAround = new float[n];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (shape.hidden[i]) {
				continue;
			}
			cubes[k++] = i;
			final float x = pos[i * 3] * leftX + pos[i * 3 + 2] * leftZ;
			final float z = pos[i * 3] * forwardX + pos[i * 3 + 2] * forwardZ;
			cubeHeight[i] = pos[i * 3 + 1];
			cubeAround[i] = (float) Math.atan2(x, z);
		}

		// the spots: layers from the outside in, each spread evenly over its sphere (a sunflower pattern)
		final float[] spotDir = new float[m * 3];
		final float[] spotOut = new float[m];
		final boolean[] spotOutside = new boolean[m];
		int made = 0;
		for (int layer = 0; made < m; layer++) {
			float radius = RADIUS - STEP * 0.5F - layer * STEP;
			int count;
			if (radius < STEP * 0.75F) {
				radius = STEP * 0.4F; // whatever's left fills the very middle
				count = m - made;
			} else {
				count = Math.min(m - made, Math.max(1, Math.round(4.0F * Mth.PI * radius * radius / (STEP * STEP) * FILL)));
			}
			for (int s = 0; s < count; s++) {
				final float y = 1.0F - 2.0F * (s + 0.5F) / count;
				final float ring = (float) Math.sqrt(Math.max(0.0F, 1.0F - y * y));
				final float a = s * GOLDEN + layer * 0.9F;
				spotDir[(made + s) * 3] = ring * Mth.sin(a);
				spotDir[(made + s) * 3 + 1] = y;
				spotDir[(made + s) * 3 + 2] = ring * Mth.cos(a);
				spotOut[made + s] = radius;
				spotOutside[made + s] = layer == 0;
			}
			made += count;
		}

		// Match them up: split both into bands by height (highest first), then go around each band in step.
		final Integer[] cubeOrder = new Integer[m];
		final Integer[] spotOrder = new Integer[m];
		for (int j = 0; j < m; j++) {
			cubeOrder[j] = cubes[j];
			spotOrder[j] = j;
		}
		Arrays.sort(cubeOrder, (a, b) -> Float.compare(cubeHeight[b], cubeHeight[a]));
		Arrays.sort(spotOrder, (a, b) -> Float.compare(spotDir[b * 3 + 1], spotDir[a * 3 + 1]));
		final int bands = Math.max(1, Math.round((float) Math.sqrt(m) * 0.55F));
		for (int band = 0; band < bands; band++) {
			final int from = (int) ((long) m * band / bands);
			final int to = (int) ((long) m * (band + 1) / bands);
			Arrays.sort(cubeOrder, from, to, (a, b) -> Float.compare(cubeAround[a], cubeAround[b]));
			Arrays.sort(spotOrder, from, to, (a, b) -> Float.compare(
				(float) Math.atan2(spotDir[a * 3], spotDir[a * 3 + 2]), (float) Math.atan2(spotDir[b * 3], spotDir[b * 3 + 2])));
		}
		final Quaternionf turn = new Quaternionf();
		for (int j = 0; j < m; j++) {
			final int i = cubeOrder[j];
			final int s = spotOrder[j];
			System.arraycopy(spotDir, s * 3, shape.dir, i * 3, 3);
			shape.out[i] = spotOut[s];
			shape.outside[i] = spotOutside[s];
			turn.rotationTo(0.0F, 1.0F, 0.0F, spotDir[s * 3], spotDir[s * 3 + 1], spotDir[s * 3 + 2]);
			shape.own[i * 4] = turn.x;
			shape.own[i * 4 + 1] = turn.y;
			shape.own[i * 4 + 2] = turn.z;
			shape.own[i * 4 + 3] = turn.w;
		}
		for (int i = 0; i < n; i++) {
			if (shape.hidden[i]) {
				shape.own[i * 4 + 3] = 1.0F;
			}
		}
		return shape;
	}

	@Override
	public void place(final PlayerFrame frame, final float time, final float half,
		final float[] targetPos, final float[] targetRot, final float[] targetSize) {
		final float dt = Float.isNaN(this.lastTime) ? 0.0F : Mth.clamp(time - this.lastTime, 0.0F, 0.1F);
		this.lastTime = time;

		// how it's moving, and whether it just hit something
		if (!Double.isNaN(this.lastX) && dt > 1.0E-4F) {
			final double mx = frame.worldX - this.lastX;
			final double my = frame.worldY - this.lastY;
			final double mz = frame.worldZ - this.lastZ;
			if (mx * mx + my * my + mz * mz > 9.0) {
				this.velocity.zero(); // teleported
				this.spin.zero();
				this.falling = 0.0F;
			} else {
				final float vx = (float) (mx / dt);
				final float vy = (float) (my / dt);
				final float vz = (float) (mz / dt);
				this.hits(vx, vy, vz);
				this.velocity.set(vx, vy, vz);
			}
		}
		this.lastX = frame.worldX;
		this.lastY = frame.worldY;
		this.lastZ = frame.worldZ;

		// rolling: on the ground it turns exactly as far as it rolls; in the air it keeps spinning
		final boolean onGround = frame.floorY > -0.08F && Math.abs(this.velocity.y) < 2.5F;
		if (onGround) {
			final float follow = 1.0F - (float) Math.exp(-dt / 0.035F);
			// (a giant's boulder is drawn bigger, see CubeCloud.placeTargets: it turns slower for the same speed)
			final float radius = RADIUS * Math.max(0.1F, frame.scale);
			this.spin.x += (this.velocity.z / radius - this.spin.x) * follow;
			this.spin.y += (0.0F - this.spin.y) * follow;
			this.spin.z += (-this.velocity.x / radius - this.spin.z) * follow;
		} else {
			this.spin.mul((float) Math.exp(-dt * 0.25F));
		}
		final float rate = this.spin.length();
		if (rate * dt > 1.0E-6F) {
			this.roll.premul(new Quaternionf().rotateAxis(rate * dt, this.spin.x / rate, this.spin.y / rate, this.spin.z / rate));
			this.roll.normalize();
		}

		// the squash springs back, wobbling a little
		final int steps = Math.max(1, (int) Math.ceil(dt / 0.006F));
		final float h = dt / steps;
		for (int s = 0; s < steps; s++) {
			this.squashSpeed += (-SPRING * SPRING * this.squash - 2.0F * SPRING_DAMPING * SPRING * this.squashSpeed) * h;
			this.squash += this.squashSpeed * h;
		}
		this.squash = Mth.clamp(this.squash, -0.3F, 0.4F);

		// flying fast: stretched a little along the way it's going
		final float speed = this.velocity.length();
		final float stretch = onGround ? 0.0F : Mth.clamp((speed - 5.0F) / 25.0F, 0.0F, 0.16F);
		final float stretchX = speed > 1.0E-3F ? this.velocity.x / speed : 0.0F;
		final float stretchY = speed > 1.0E-3F ? this.velocity.y / speed : 1.0F;
		final float stretchZ = speed > 1.0E-3F ? this.velocity.z / speed : 0.0F;

		final Vector3f axis = this.squashAxis;
		final float sq = this.squash;
		// the side touching what it hit stays put; the middle moves toward it
		final float middleX = -axis.x * RADIUS * sq;
		final float middleY = RADIUS + frame.crouchDrop - axis.y * RADIUS * sq;
		final float middleZ = -axis.z * RADIUS * sq;
		final Vector3f p = new Vector3f();
		final Quaternionf cube = new Quaternionf();
		for (int i = 0; i < this.n; i++) {
			if (this.hidden[i]) {
				targetPos[i * 3] = middleX;
				targetPos[i * 3 + 1] = middleY;
				targetPos[i * 3 + 2] = middleZ;
				targetRot[i * 4] = this.roll.x;
				targetRot[i * 4 + 1] = this.roll.y;
				targetRot[i * 4 + 2] = this.roll.z;
				targetRot[i * 4 + 3] = this.roll.w;
				targetSize[i * 3] = 0.0F;
				targetSize[i * 3 + 1] = 0.0F;
				targetSize[i * 3 + 2] = 0.0F;
				continue;
			}
			// the outer layer is a skin of nanites holding a shape: slow ripples cross it (fixed to the world, so they don't
			// spin with the rolling, and livelier the faster it goes) and each cube shivers on its own
			final float radius = this.out[i];
			p.set(this.dir[i * 3], this.dir[i * 3 + 1], this.dir[i * 3 + 2]);
			this.roll.transform(p);
			float swell = 0.0F;
			if (this.outside[i]) {
				swell = (0.008F + 0.012F * Math.min(1.0F, speed / 8.0F))
					* Mth.sin(p.x * 5.0F + p.y * 3.0F + time * 3.1F) * Mth.sin(p.z * 4.0F - p.y * 2.0F + time * 2.3F)
					+ 0.004F * Mth.sin(time * 2.4F + this.phase[i]);
			}
			p.mul(radius + swell);
			if (sq != 0.0F) {
				final float along = p.dot(axis);
				p.x += -axis.x * along * sq + (p.x - axis.x * along) * sq * 0.5F;
				p.y += -axis.y * along * sq + (p.y - axis.y * along) * sq * 0.5F;
				p.z += -axis.z * along * sq + (p.z - axis.z * along) * sq * 0.5F;
			}
			if (stretch > 0.0F) {
				final float along = p.x * stretchX + p.y * stretchY + p.z * stretchZ;
				p.x += stretchX * along * stretch - (p.x - stretchX * along) * stretch * 0.5F;
				p.y += stretchY * along * stretch - (p.y - stretchY * along) * stretch * 0.5F;
				p.z += stretchZ * along * stretch - (p.z - stretchZ * along) * stretch * 0.5F;
			}
			targetPos[i * 3] = middleX + p.x;
			targetPos[i * 3 + 1] = middleY + p.y;
			targetPos[i * 3 + 2] = middleZ + p.z;
			cube.set(this.own[i * 4], this.own[i * 4 + 1], this.own[i * 4 + 2], this.own[i * 4 + 3]).premul(this.roll);
			targetRot[i * 4] = cube.x;
			targetRot[i * 4 + 1] = cube.y;
			targetRot[i * 4 + 2] = cube.z;
			targetRot[i * 4 + 3] = cube.w;
			targetSize[i * 3] = half;
			targetSize[i * 3 + 1] = half;
			targetSize[i * 3 + 2] = half;
		}
	}

	/**
	 * Landing, or hitting a wall: either shows up as a sudden change in how it's moving
	 * ({@code vx, vy, vz}: now; {@link #velocity}: a moment ago).
	 */
	private void hits(final float vx, final float vy, final float vz) {
		// landing: it was falling, and now it isn't (it stopped, or it's bouncing back up)
		if (vy < -1.5F) {
			this.falling = Math.max(this.falling, -vy);
		} else if (this.falling > 0.0F) {
			if (vy > -0.35F * this.falling) {
				if (this.falling > 3.0F) {
					this.kick(0.0F, 1.0F, 0.0F, this.falling);
				}
				// touching the ground grips it: from here it spins only as fast as it rolls
				this.spin.set(vz / RADIUS, 0.0F, -vx / RADIUS);
				this.falling = 0.0F;
			}
		}
		// a wall: a sudden loss of speed the way it was going
		final float beforeX = this.velocity.x;
		final float beforeZ = this.velocity.z;
		final float before = (float) Math.sqrt(beforeX * beforeX + beforeZ * beforeZ);
		if (before > 3.0F) {
			final float dirX = beforeX / before;
			final float dirZ = beforeZ / before;
			final float along = vx * dirX + vz * dirZ;
			if (along < before - 3.5F) {
				this.kick(-dirX, 0.0F, -dirZ, before - along);
			}
		}
	}

	/** Squash against something hit at {@code speed} blocks a second; {@code x, y, z} points away from it. */
	private void kick(final float x, final float y, final float z, final float speed) {
		final float amount = Math.min(MOST_SQUASH, speed * SQUASH_PER_SPEED);
		if (amount < 0.03F || amount < this.squash) {
			return; // a small bump while it's still squashed from a bigger one
		}
		final float length = (float) Math.sqrt(x * x + y * y + z * z);
		if (this.squashAxis.dot(x / length, y / length, z / length) < 0.9F) {
			this.squash = 0.0F; // a new direction: start from round
		}
		this.squashAxis.set(x / length, y / length, z / length);
		this.squash = Math.max(0.0F, this.squash);
		// starting speed for the spring so the squash peaks near {@code amount}
		this.squashSpeed = amount * SPRING / (float) Math.exp(-SPRING_DAMPING * Mth.HALF_PI);
	}
}
