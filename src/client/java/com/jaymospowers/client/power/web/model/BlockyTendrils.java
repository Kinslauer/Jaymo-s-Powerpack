package com.jaymospowers.client.power.web.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/**
 * Voxel-styled segmented tendril geometry (ported from {@code dev.hestia.blockytendrils.BlockyShape} and
 * {@code SegmentSurface} in Symbiotes Unleashed, with author permission). Emits crisp 4-sided blocky prisms along a
 * curve with consistent perpendicular frames, stepped voxel tiling UVs, subtle per-face shading, and sealed end caps.
 */
public final class BlockyTendrils {
	/** Default side shading multipliers so boxy tendrils read with crisp Minecraft-style depth under any lighting. */
	private static final int[] SIDE_SHADE = {255, 224, 198, 232};

	private BlockyTendrils() {
	}

	/**
	 * Draws a multi-segment blocky tendril chain through {@code points}, tapering smoothly from {@code startRadius}
	 * to {@code endRadius} (blocks) with stepped voxel UV tiling along the strand length.
	 */
	public static void chain(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] points, double startRadius,
		double endRadius, int light, float vScroll) {
		if (points.length < 2) {
			return;
		}
		Vec3 prevU = null;
		float vCursor = vScroll;
		for (int i = 0; i < points.length - 1; i++) {
			Vec3 a = points[i];
			Vec3 b = points[i + 1];
			Vec3 delta = b.subtract(a);
			double len = delta.length();
			if (len < 1.0E-5D) {
				continue;
			}
			Vec3 dir = delta.scale(1.0D / len);
			Vec3 u;
			if (prevU != null) {
				Vec3 proj = prevU.subtract(dir.scale(prevU.dot(dir)));
				u = proj.lengthSqr() > 1.0E-6D ? proj.normalize() : fallbackAxis(dir);
			} else {
				u = fallbackAxis(dir);
			}
			Vec3 v = dir.cross(u).normalize();
			prevU = u;

			double f0 = i / (double)(points.length - 1);
			double f1 = (i + 1) / (double)(points.length - 1);
			double r0 = startRadius + (endRadius - startRadius) * f0;
			double r1 = startRadius + (endRadius - startRadius) * f1;
			float vNext = vCursor + (float)(len * 3.5D);
			segment(buffer, pose, a, b, dir, u, v, r0, r1, vCursor, vNext, i == 0, i == points.length - 2, light);
			vCursor = vNext;
		}
	}

	/** Emits one 4-sided blocky segment between {@code a} and {@code b} with optional start/end caps. */
	public static void segment(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 dir, Vec3 u, Vec3 v,
		double ra, double rb, float v0, float v1, boolean capStart, boolean capEnd, int light) {
		Vec3[] ea = {
			u.scale(ra).add(v.scale(ra)),
			u.scale(-ra).add(v.scale(ra)),
			u.scale(-ra).add(v.scale(-ra)),
			u.scale(ra).add(v.scale(-ra))
		};
		Vec3[] eb = {
			u.scale(rb).add(v.scale(rb)),
			u.scale(-rb).add(v.scale(rb)),
			u.scale(-rb).add(v.scale(-rb)),
			u.scale(rb).add(v.scale(-rb))
		};
		Vec3[] normals = {v, u.reverse(), v.reverse(), u};
		for (int k = 0; k < 4; k++) {
			int next = (k + 1) & 3;
			int shade = SIDE_SHADE[k];
			float u0 = k * 0.25F;
			float u1 = u0 + 0.25F;
			quad(buffer, pose, a.add(ea[k]), a.add(ea[next]), b.add(eb[next]), b.add(eb[k]),
				u0, v0, u1, v1, normals[k], shade, light);
		}
		if (capStart && ra > 0.004D) {
			quad(buffer, pose, a.add(ea[0]), a.add(ea[3]), a.add(ea[2]), a.add(ea[1]),
				0.0F, 0.0F, 0.25F, 0.25F, dir.reverse(), 210, light);
		}
		if (capEnd && rb > 0.004D) {
			quad(buffer, pose, b.add(eb[0]), b.add(eb[1]), b.add(eb[2]), b.add(eb[3]),
				0.25F, 0.0F, 0.5F, 0.25F, dir, 240, light);
		}
	}

	private static Vec3 fallbackAxis(Vec3 dir) {
		Vec3 ref = Math.abs(dir.y) < 0.92D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
		return dir.cross(ref).normalize();
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
		float u0, float v0, float u1, float v1, Vec3 n, int shade, int light) {
		vertex(buffer, pose, p0, u0, v0, n, shade, light);
		vertex(buffer, pose, p1, u1, v0, n, shade, light);
		vertex(buffer, pose, p2, u1, v1, n, shade, light);
		vertex(buffer, pose, p3, u0, v1, n, shade, light);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, float u, float v, Vec3 n, int shade, int light) {
		buffer.addVertex(pose, (float)p.x, (float)p.y, (float)p.z)
			.setColor(shade, shade, shade, 255)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, (float)n.x, (float)n.y, (float)n.z);
	}
}
