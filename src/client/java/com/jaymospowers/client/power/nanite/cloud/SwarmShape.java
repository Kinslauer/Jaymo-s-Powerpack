package com.jaymospowers.client.power.nanite.cloud;

import java.util.SplittableRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The scout swarm: the body comes apart into a buzzing cloud of its own cubes. Each cube loops around the
 * middle on its own tilted path, some one way and some the other, so the cloud churns like a swarm of bees.
 * When it flies, the cubes stream out behind it like a comet's tail, and it squeezes into tight spaces
 * instead of poking through walls.
 *
 * Nothing is added: every cube you can see on the body is in the cloud (the ones you can't see wait in the
 * middle, shrunk away).
 */
final class SwarmShape implements LiveShape {
	/** How far the cloud spreads from its middle (blocks). */
	static final float RADIUS = 0.72F;
	/** The middle of the cloud above the feet: the middle of the swarm's hitbox (0.6 tall). */
	static final float MIDDLE = 0.3F;
	/** Directions checked for room: +x, -x, +y, -y, +z, -z. */
	private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	private final int n;
	private final boolean[] hidden;
	/** Each cube's path: two arms of a tilted loop (3 each), how fast it goes round, and where it starts. */
	private final float[] armA;
	private final float[] armB;
	private final float[] rate;
	private final float[] start;
	/** How far behind each cube trails when the swarm flies (seconds). */
	private final float[] lag;
	/** Each cube tumbles: about this axis, this fast. */
	private final float[] tumbleAxis;
	private final float[] tumble;
	/** Now and then a cube catches the nanite light and sparkles: how often (times a second), and when. */
	private final float[] sparkleRate;
	private final float[] sparkleAt;

	private double lastX = Double.NaN;
	private double lastY;
	private double lastZ;
	private float lastTime = Float.NaN;
	/** How the swarm is moving, smoothed (blocks per second). */
	private final Vector3f velocity = new Vector3f();
	/** Free space around the middle, each way (blocks; smoothed). */
	private final float[] room = {RADIUS, RADIUS, RADIUS, RADIUS, RADIUS, RADIUS};

	private SwarmShape(final int n) {
		this.n = n;
		this.hidden = new boolean[n];
		this.armA = new float[n * 3];
		this.armB = new float[n * 3];
		this.rate = new float[n];
		this.start = new float[n];
		this.lag = new float[n];
		this.tumbleAxis = new float[n * 3];
		this.tumble = new float[n];
		this.sparkleRate = new float[n];
		this.sparkleAt = new float[n];
	}

	static SwarmShape of(final int n, final float[] phase, final byte[] priority) {
		final SwarmShape shape = new SwarmShape(n);
		final SplittableRandom random = new SplittableRandom(4242L);
		final Vector3f axis = new Vector3f();
		final Vector3f a = new Vector3f();
		final Vector3f b = new Vector3f();
		for (int i = 0; i < n; i++) {
			shape.hidden[i] = priority[i] <= 0;
			// a random tilt for the loop, and two arms across it
			randomDirection(random, axis);
			a.set(axis.y, -axis.x, 0.0F);
			if (a.lengthSquared() < 1.0E-4F) {
				a.set(1.0F, 0.0F, 0.0F);
			}
			a.normalize();
			axis.cross(a, b).normalize();
			// more cubes toward the middle than the edge, so it reads as one cloud
			final float radius = RADIUS * (0.12F + 0.88F * (float) Math.pow(random.nextDouble(), 0.7));
			final float squash = 0.55F + 0.45F * (float) random.nextDouble();
			shape.armA[i * 3] = a.x * radius;
			shape.armA[i * 3 + 1] = a.y * radius * 0.8F;
			shape.armA[i * 3 + 2] = a.z * radius;
			shape.armB[i * 3] = b.x * radius * squash;
			shape.armB[i * 3 + 1] = b.y * radius * squash * 0.8F;
			shape.armB[i * 3 + 2] = b.z * radius * squash;
			final float speed = 1.4F + 3.2F * (float) random.nextDouble();
			shape.rate[i] = random.nextBoolean() ? speed : -speed;
			shape.start[i] = phase[i];
			shape.lag[i] = 0.02F + 0.16F * (float) Math.pow(random.nextDouble(), 1.5);
			randomDirection(random, axis);
			shape.tumbleAxis[i * 3] = axis.x;
			shape.tumbleAxis[i * 3 + 1] = axis.y;
			shape.tumbleAxis[i * 3 + 2] = axis.z;
			shape.tumble[i] = (2.0F + 6.0F * (float) random.nextDouble()) * (random.nextBoolean() ? 1.0F : -1.0F);
			shape.sparkleRate[i] = Mth.TWO_PI * (0.5F + (float) random.nextDouble());
			shape.sparkleAt[i] = (float) (random.nextDouble() * Math.PI * 2.0);
		}
		return shape;
	}

	private static void randomDirection(final SplittableRandom random, final Vector3f out) {
		final float y = (float) (random.nextDouble() * 2.0 - 1.0);
		final float around = (float) (random.nextDouble() * Math.PI * 2.0);
		final float ring = (float) Math.sqrt(Math.max(0.0F, 1.0F - y * y));
		out.set(ring * Mth.cos(around), y, ring * Mth.sin(around));
	}

	@Override
	public void place(final PlayerFrame frame, final float time, final float half,
		final float[] targetPos, final float[] targetRot, final float[] targetSize) {
		final float dt = Float.isNaN(this.lastTime) ? 0.0F : Mth.clamp(time - this.lastTime, 0.0F, 0.1F);
		this.lastTime = time;
		if (!Double.isNaN(this.lastX) && dt > 1.0E-4F) {
			final double mx = frame.worldX - this.lastX;
			final double my = frame.worldY - this.lastY;
			final double mz = frame.worldZ - this.lastZ;
			if (mx * mx + my * my + mz * mz > 9.0) {
				this.velocity.zero(); // teleported
			} else {
				final float follow = 1.0F - (float) Math.exp(-dt / 0.12F);
				this.velocity.x += ((float) (mx / dt) - this.velocity.x) * follow;
				this.velocity.y += ((float) (my / dt) - this.velocity.y) * follow;
				this.velocity.z += ((float) (mz / dt) - this.velocity.z) * follow;
			}
		}
		this.lastX = frame.worldX;
		this.lastY = frame.worldY;
		this.lastZ = frame.worldZ;
		this.findRoom(frame, dt);

		final float middleY = MIDDLE + frame.crouchDrop;
		// the whole cloud swells and settles a little, slowly
		final float breathe = 1.0F + 0.08F * Mth.sin(time * 1.1F);
		final Quaternionf turn = new Quaternionf();
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			if (this.hidden[i]) {
				targetPos[p] = 0.0F;
				targetPos[p + 1] = middleY;
				targetPos[p + 2] = 0.0F;
				targetRot[i * 4] = 0.0F;
				targetRot[i * 4 + 1] = 0.0F;
				targetRot[i * 4 + 2] = 0.0F;
				targetRot[i * 4 + 3] = 1.0F;
				targetSize[p] = 0.0F;
				targetSize[p + 1] = 0.0F;
				targetSize[p + 2] = 0.0F;
				continue;
			}
			final float angle = this.start[i] + this.rate[i] * time;
			final float cos = Mth.cos(angle) * breathe;
			final float sin = Mth.sin(angle) * breathe;
			float x = this.armA[p] * cos + this.armB[p] * sin;
			float y = this.armA[p + 1] * cos + this.armB[p + 1] * sin;
			float z = this.armA[p + 2] * cos + this.armB[p + 2] * sin;
			// squeezed into whatever room there is, so cubes don't poke through walls
			x *= (x > 0.0F ? this.room[0] : this.room[1]) / RADIUS;
			y *= (y > 0.0F ? this.room[2] : this.room[3]) / RADIUS;
			z *= (z > 0.0F ? this.room[4] : this.room[5]) / RADIUS;
			// flying: each cube trails behind by its own little delay, so the cloud streams out like a tail
			final float behind = this.lag[i];
			x -= this.velocity.x * behind;
			y -= this.velocity.y * behind;
			z -= this.velocity.z * behind;
			targetPos[p] = x;
			targetPos[p + 1] = middleY + y;
			targetPos[p + 2] = z;
			turn.setAngleAxis(this.tumble[i] * time, this.tumbleAxis[p], this.tumbleAxis[p + 1], this.tumbleAxis[p + 2]);
			targetRot[i * 4] = turn.x;
			targetRot[i * 4 + 1] = turn.y;
			targetRot[i * 4 + 2] = turn.z;
			targetRot[i * 4 + 3] = turn.w;
			targetSize[p] = half;
			targetSize[p + 1] = half;
			targetSize[p + 2] = half;
		}
	}

	/** How brightly this cube sparkles right now (0 most of the time; a quick flash now and then). */
	@Override
	public float glow(final int i, final float time) {
		if (this.hidden[i]) {
			return 0.0F;
		}
		final float wave = Mth.sin(this.sparkleAt[i] + this.sparkleRate[i] * time);
		return wave > 0.97F ? (wave - 0.97F) / 0.03F * 0.55F : 0.0F;
	}

	/** How much free space there is around the middle each way (checked in steps, eased so it doesn't jump). */
	private void findRoom(final PlayerFrame frame, final float dt) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		final double cx = frame.worldX;
		final double cy = frame.worldY + MIDDLE;
		final double cz = frame.worldZ;
		final float blend = dt <= 0.0F ? 1.0F : 1.0F - (float) Math.exp(-dt / 0.08F);
		for (int side = 0; side < SIDES.length; side++) {
			float free = RADIUS;
			for (float d = 0.15F; d <= RADIUS + 0.1F; d += 0.15F) {
				pos.set(Mth.floor(cx + SIDES[side][0] * d), Mth.floor(cy + SIDES[side][1] * d), Mth.floor(cz + SIDES[side][2] * d));
				if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
					free = Math.max(0.12F, d - 0.12F);
					break;
				}
			}
			this.room[side] += (Math.min(free, RADIUS) - this.room[side]) * blend;
		}
	}

	/**
	 * Made of the suit, the swarm carries the suit's lights: about one cube in eight is a light, brightening as a slow
	 * wave runs through the cloud, and flying, the cubes that trail furthest behind glow, so the tail streams light.
	 */
	@Override
	public float lines(final int i, final float time) {
		if (this.hidden[i]) {
			return 0.0F;
		}
		float light = 0.0F;
		if (Math.floorMod(i * 0x9E3779B9, 8) == 0) {
			final float wave = Mth.sin(this.start[i] * 2.0F + time * 3.2F);
			light = 0.2F + 0.24F * Math.max(0.0F, wave);
		}
		final float speed = this.velocity.length();
		if (speed > 2.0F) {
			// lag runs 0.02 to 0.18 seconds: the quarter furthest behind glow, the most at the very end
			final float tail = Math.clamp((this.lag[i] - 0.12F) / 0.06F, 0.0F, 1.0F) * Math.min(1.0F, (speed - 2.0F) / 6.0F);
			light = Math.max(light, 0.3F * tail);
		}
		return light;
	}
}
