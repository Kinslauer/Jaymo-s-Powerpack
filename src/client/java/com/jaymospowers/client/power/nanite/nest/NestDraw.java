package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.client.power.nanite.look.Glow;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Drawing a nanite nest's creatures: solid boxes (lit like the mob) and glowing ones (added light, as the nanites' glow). */
final class NestDraw {
	private NestDraw() {
	}

	private static final int[][] FACES = {{0, 4, 6, 2}, {5, 1, 3, 7}, {5, 4, 0, 1}, {3, 2, 6, 7}, {1, 0, 2, 3}, {4, 5, 7, 6}};
	private static final float[][] NORMALS = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

	/** A solid box from (x0, y0, z0) to (x1, y1, z1), in the pose's space; drawn with a plain white texture. */
	static void box(final PoseStack.Pose pose, final VertexConsumer buffer, final float x0, final float y0, final float z0, final float x1, final float y1,
		final float z1, final int argb, final int light, final int overlay) {
		final Matrix4f m = pose.pose();
		final Vector3f[] corners = new Vector3f[8];
		for (int c = 0; c < 8; c++) {
			corners[c] = m.transformPosition((c & 1) != 0 ? x1 : x0, (c & 2) != 0 ? y1 : y0, (c & 4) != 0 ? z1 : z0, new Vector3f());
		}
		final Vector3f n = new Vector3f();
		for (int face = 0; face < 6; face++) {
			pose.transformNormal(NORMALS[face][0], NORMALS[face][1], NORMALS[face][2], n);
			for (int c : FACES[face]) {
				buffer.addVertex(corners[c].x, corners[c].y, corners[c].z, argb, 0.5F, 0.5F, overlay, light, n.x, n.y, n.z);
			}
		}
	}

	/** A box around (cx, cy, cz), half-sizes (hx, hy, hz). */
	static void cube(final PoseStack.Pose pose, final VertexConsumer buffer, final float cx, final float cy, final float cz, final float hx, final float hy,
		final float hz, final int argb, final int light, final int overlay) {
		box(pose, buffer, cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz, argb, light, overlay);
	}

	/** A glowing box around (cx, cy, cz), half-sizes (hx, hy, hz), color ARGB (alpha: how bright). */
	static void glow(final PoseStack.Pose pose, final VertexConsumer buffer, final float cx, final float cy, final float cz, final float hx, final float hy,
		final float hz, final int argb) {
		final Matrix4f m = pose.pose();
		final Vector3f p = m.transformPosition(cx, cy, cz, new Vector3f());
		final Vector3f a = new Vector3f();
		final float[] axes = new float[9];
		final float[] half = {hx, hy, hz};
		for (int j = 0; j < 3; j++) {
			m.transformDirection(j == 0 ? half[0] : 0.0F, j == 1 ? half[1] : 0.0F, j == 2 ? half[2] : 0.0F, a);
			axes[j * 3] = a.x;
			axes[j * 3 + 1] = a.y;
			axes[j * 3 + 2] = a.z;
		}
		Glow.box(buffer, p.x, p.y, p.z, axes, argb);
	}

	/** A glowing line from a to b (a thin box along it), color ARGB. */
	static void line(final PoseStack.Pose pose, final VertexConsumer buffer, final Vector3f a, final Vector3f b, final float thick, final int argb) {
		final Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
		final Vector3f along = new Vector3f(b).sub(a);
		final float length = along.length();
		if (length < 1.0E-4F) {
			return;
		}
		along.normalize();
		final Vector3f side = Math.abs(along.y) < 0.9F ? new Vector3f(along).cross(0, 1, 0).normalize() : new Vector3f(along).cross(1, 0, 0).normalize();
		final Vector3f up = new Vector3f(along).cross(side).normalize();
		final Matrix4f m = pose.pose();
		final Vector3f p = m.transformPosition(mid.x, mid.y, mid.z, new Vector3f());
		final float[] axes = new float[9];
		final Vector3f t = new Vector3f();
		m.transformDirection(along.x * length / 2.0F, along.y * length / 2.0F, along.z * length / 2.0F, t);
		axes[0] = t.x;
		axes[1] = t.y;
		axes[2] = t.z;
		m.transformDirection(side.x * thick, side.y * thick, side.z * thick, t);
		axes[3] = t.x;
		axes[4] = t.y;
		axes[5] = t.z;
		m.transformDirection(up.x * thick, up.y * thick, up.z * thick, t);
		axes[6] = t.x;
		axes[7] = t.y;
		axes[8] = t.z;
		Glow.box(buffer, p.x, p.y, p.z, axes, argb);
	}

	/**
	 * A cone of light from `apex` along `dir` (unit), `length` long, `r0` wide at the apex and `r1` at its end, from
	 * `start` (ARGB) at the apex fading to `end` at its far end; open, seen from inside and out.
	 */
	static void cone(final PoseStack.Pose pose, final VertexConsumer buffer, final Vector3f apex, final Vector3f dir, final float length, final float r0,
		final float r1, final int start, final int end, final int segments) {
		final Vector3f u = Math.abs(dir.y) < 0.9F ? new Vector3f(dir).cross(0, 1, 0).normalize() : new Vector3f(dir).cross(1, 0, 0).normalize();
		final Vector3f v = new Vector3f(dir).cross(u).normalize();
		final Matrix4f m = pose.pose();
		final Vector3f far = new Vector3f(dir).mul(length).add(apex);
		final Vector3f p = new Vector3f();
		for (int s = 0; s < segments; s++) {
			final double a = s * Math.PI * 2.0 / segments;
			final double b = (s + 1) * Math.PI * 2.0 / segments;
			final float ca = (float) Math.cos(a);
			final float sa = (float) Math.sin(a);
			final float cb = (float) Math.cos(b);
			final float sb = (float) Math.sin(b);
			final float[][] quad = {
				{apex.x + (u.x * ca + v.x * sa) * r0, apex.y + (u.y * ca + v.y * sa) * r0, apex.z + (u.z * ca + v.z * sa) * r0},
				{far.x + (u.x * ca + v.x * sa) * r1, far.y + (u.y * ca + v.y * sa) * r1, far.z + (u.z * ca + v.z * sa) * r1},
				{far.x + (u.x * cb + v.x * sb) * r1, far.y + (u.y * cb + v.y * sb) * r1, far.z + (u.z * cb + v.z * sb) * r1},
				{apex.x + (u.x * cb + v.x * sb) * r0, apex.y + (u.y * cb + v.y * sb) * r0, apex.z + (u.z * cb + v.z * sb) * r0}};
			final int[] colors = {start, end, end, start};
			for (int i = 0; i < 4; i++) {
				m.transformPosition(quad[i][0], quad[i][1], quad[i][2], p);
				buffer.addVertex(p.x, p.y, p.z).setColor(colors[i]);
			}
		}
	}

	static int argb(final float alpha, final int rgb) {
		return Math.clamp((int) (alpha * 255.0F), 0, 255) << 24 | rgb & 0xFFFFFF;
	}

	static int mix(final int a, final int b, final float k) {
		final float c = Math.clamp(k, 0.0F, 1.0F);
		final int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * c);
		final int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * c);
		final int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * c);
		return r << 16 | g << 8 | bl;
	}

	/** A steady random number in [0, 1) from two ints. */
	static float hash(final int a, final int b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 40) / (float) (1L << 24);
	}
}
