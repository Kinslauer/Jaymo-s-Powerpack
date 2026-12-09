package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.client.power.nanite.look.Glow;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Tiny streaks of light thrown off by hits, splats, bursts and deaths. Local space, staying put in the world. */
final class Sparks {
	private static final int MAX = 220;

	private final float[] pos = new float[MAX * 3];
	private final float[] vel = new float[MAX * 3];
	private final float[] life = new float[MAX];
	private final float[] lifeMax = new float[MAX];
	private int count;

	void add(final float x, final float y, final float z, final float vx, final float vy, final float vz, final float seconds) {
		if (this.count >= MAX) {
			return;
		}
		final int i = this.count++;
		this.pos[i * 3] = x;
		this.pos[i * 3 + 1] = y;
		this.pos[i * 3 + 2] = z;
		this.vel[i * 3] = vx;
		this.vel[i * 3 + 1] = vy;
		this.vel[i * 3 + 2] = vz;
		this.life[i] = seconds;
		this.lifeMax[i] = seconds;
	}

	boolean any() {
		return this.count > 0;
	}

	void step(final float dt, final float moveX, final float moveY, final float moveZ) {
		final float drag = (float) Math.exp(-2.6F * dt);
		for (int i = 0; i < this.count; i++) {
			this.life[i] -= dt;
			if (this.life[i] <= 0.0F) {
				this.remove(i--);
				continue;
			}
			final int p = i * 3;
			this.vel[p] *= drag;
			this.vel[p + 1] = this.vel[p + 1] * drag - 5.0F * dt;
			this.vel[p + 2] *= drag;
			this.pos[p] += this.vel[p] * dt - moveX;
			this.pos[p + 1] += this.vel[p + 1] * dt - moveY;
			this.pos[p + 2] += this.vel[p + 2] * dt - moveZ;
		}
	}

	private void remove(final int i) {
		final int last = --this.count;
		if (i != last) {
			System.arraycopy(this.pos, last * 3, this.pos, i * 3, 3);
			System.arraycopy(this.vel, last * 3, this.vel, i * 3, 3);
			this.life[i] = this.life[last];
			this.lifeMax[i] = this.lifeMax[last];
		}
	}

	void draw(final Matrix4f m, final VertexConsumer buffer) {
		final Vector3f head = new Vector3f();
		final Vector3f tail = new Vector3f();
		for (int i = 0; i < this.count; i++) {
			final int p = i * 3;
			final float left = this.life[i] / this.lifeMax[i];
			final float speed = (float) Math.sqrt(this.vel[p] * this.vel[p] + this.vel[p + 1] * this.vel[p + 1] + this.vel[p + 2] * this.vel[p + 2]);
			final float length = Math.min(0.5F, 0.03F + speed * 0.035F);
			final float scale = length / Math.max(speed, 1.0E-3F);
			m.transformPosition(this.pos[p], this.pos[p + 1], this.pos[p + 2], head);
			m.transformPosition(
				this.pos[p] - this.vel[p] * scale, this.pos[p + 1] - this.vel[p + 1] * scale, this.pos[p + 2] - this.vel[p + 2] * scale, tail
			);
			final int color = Glow.color((float) Math.pow(left, 0.6) * 0.95F, 0.35F + 0.6F * left);
			Glow.streak(buffer, head.x, head.y, head.z, tail.x, tail.y, tail.z, 0.022F + 0.02F * left, color, Glow.clear(color));
		}
	}
}
