package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;

/**
 * Tiny cubes shed into the world: nanites peeling off a glider's wing tips, foam off a boat's sides, drops thrown up at
 * its bow. Each drifts on, slows, and shrinks away. The same size as the body's own cubes (or smaller), never light: real
 * little cubes. Local space (the player's), staying put in the world.
 */
final class Motes {
	private static final int MAX = 600;

	private final float[] pos = new float[MAX * 3];
	private final float[] vel = new float[MAX * 3];
	private final float[] life = new float[MAX];
	private final float[] lifeMax = new float[MAX];
	private final float[] half = new float[MAX];
	private final float[] gravity = new float[MAX];
	private final float[] drag = new float[MAX];
	private final int[] color = new int[MAX];
	/** Lowest it can go (local height), or {@link CubeCloud#NO_FLOOR}: foam rides the water there. */
	private final float[] floor = new float[MAX];
	private int count;

	/** A new one: where, how fast, for how long, its color and half size, how hard it falls and how quickly the air slows it. */
	void add(final float x, final float y, final float z, final float vx, final float vy, final float vz, final float seconds, final int argb,
		final float halfSize, final float fall, final float slow, final float lowest) {
		if (this.count >= MAX) {
			return;
		}
		final int i = this.count++;
		final int p = i * 3;
		this.pos[p] = x;
		this.pos[p + 1] = y;
		this.pos[p + 2] = z;
		this.vel[p] = vx;
		this.vel[p + 1] = vy;
		this.vel[p + 2] = vz;
		this.life[i] = seconds;
		this.lifeMax[i] = seconds;
		this.color[i] = argb;
		this.half[i] = halfSize;
		this.gravity[i] = fall;
		this.drag[i] = slow;
		this.floor[i] = lowest;
	}

	boolean any() {
		return this.count > 0;
	}

	void clear() {
		this.count = 0;
	}

	void step(final float dt, final float moveX, final float moveY, final float moveZ) {
		for (int i = 0; i < this.count; i++) {
			this.life[i] -= dt;
			if (this.life[i] <= 0.0F) {
				this.remove(i--);
				continue;
			}
			final int p = i * 3;
			final float keep = (float) Math.exp(-this.drag[i] * dt);
			this.vel[p] *= keep;
			this.vel[p + 1] = this.vel[p + 1] * keep - this.gravity[i] * dt;
			this.vel[p + 2] *= keep;
			this.pos[p] += this.vel[p] * dt - moveX;
			this.pos[p + 1] += this.vel[p + 1] * dt - moveY;
			this.pos[p + 2] += this.vel[p + 2] * dt - moveZ;
			if (this.floor[i] > CubeCloud.NO_FLOOR) {
				this.floor[i] -= moveY;
				if (this.pos[p + 1] < this.floor[i]) {
					this.pos[p + 1] = this.floor[i];
					this.vel[p + 1] = 0.0F;
				}
			}
		}
	}

	private void remove(final int i) {
		final int last = --this.count;
		if (i != last) {
			System.arraycopy(this.pos, last * 3, this.pos, i * 3, 3);
			System.arraycopy(this.vel, last * 3, this.vel, i * 3, 3);
			this.life[i] = this.life[last];
			this.lifeMax[i] = this.lifeMax[last];
			this.half[i] = this.half[last];
			this.gravity[i] = this.gravity[last];
			this.drag[i] = this.drag[last];
			this.color[i] = this.color[last];
			this.floor[i] = this.floor[last];
		}
	}

	/** As tiny shaded cubes, each shrinking away over the last part of its life. */
	void draw(final PoseStack.Pose pose, final VertexConsumer buffer, final int light, final int overlay) {
		final CubeBatch batch = CubeBatch.of(pose);
		final org.joml.Vector3f at = new org.joml.Vector3f();
		for (int i = 0; i < this.count; i++) {
			final float left = this.life[i] / this.lifeMax[i];
			float size = this.half[i] * Math.min(1.0F, left / 0.45F);
			final int p = i * 3;
			// (right in front of the camera, it shrinks away rather than fill the view)
			pose.pose().transformPosition(this.pos[p], this.pos[p + 1], this.pos[p + 2], at);
			size *= Math.min(1.0F, Math.max(0.0F, at.length() - 0.4F) / 1.2F);
			if (size < 1.0E-4F) {
				continue;
			}
			batch.cube(buffer, this.pos[p], this.pos[p + 1], this.pos[p + 2], size, this.color[i], light, overlay, true);
		}
	}
}
