package com.jaymoskingdoms.client.storm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

/**
 * The lightning drawn on the storm's bodies: jagged lines as strips facing the camera (a white core in a soft yellow glow),
 * flat slits, and round flashes, in vanilla's lightning look ({@link RenderTypes#lightning}). Every point is from the entity
 * (world axes), and so is the camera. Ported from Stormcaller's ArcGeometry (MIT, Drehverschluss); the bolts that fly
 * between bodies are our typed effects ({@code storm.StormFx}), not these.
 */
final class StormArcs {
	static final RenderType TYPE = RenderTypes.lightning();
	/** Spell Engine's electric yellow. */
	private static final int GLOW_R = 255, GLOW_G = 255, GLOW_B = 102;

	private StormArcs() {
	}

	/** A jagged line from {@code a} to {@code b}: the ends stay put, the middle zigzags most. */
	static List<Vec3> jagged(Vec3 a, Vec3 b, float jag, float maxJag, float segmentLen, int maxSegments, RandomSource random) {
		Vec3 delta = b.subtract(a);
		double length = delta.length();
		List<Vec3> points = new ArrayList<>();
		points.add(a);
		if (length < 1.0E-4) {
			points.add(b);
			return points;
		}
		Vec3 dir = delta.scale(1.0 / length);
		Vec3 helper = Math.abs(dir.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
		Vec3 u = dir.cross(helper).normalize(), v = dir.cross(u).normalize();
		int segments = Mth.clamp((int)Math.round(length / segmentLen), 3, maxSegments);
		double amplitude = Math.min(length * jag, maxJag);
		for (int i = 1; i < segments; i++) {
			double t = (double)i / segments, envelope = Math.sqrt(Math.sin(Math.PI * t)) * amplitude;
			points.add(a.add(delta.scale(t)).add(u.scale((random.nextDouble() * 2.0 - 1.0) * envelope))
				.add(v.scale((random.nextDouble() * 2.0 - 1.0) * envelope)));
		}
		points.add(b);
		return points;
	}

	/** {@code points} as a strip facing {@code cam}: a glow either side and a white core. */
	static void strip(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, List<Vec3> points, float coreWidth, float glowWidth, float alpha) {
		int n = points.size();
		if (n < 2 || alpha <= 0.003F) {
			return;
		}
		Vec3[] sides = new Vec3[n];
		Vec3 previous = null;
		for (int i = 0; i < n; i++) {
			Vec3 tangent = points.get(Math.min(i + 1, n - 1)).subtract(points.get(Math.max(i - 1, 0)));
			Vec3 view = points.get(i).subtract(cam);
			Vec3 side = tangent.cross(view);
			double len = side.length();
			// nearly end-on: the side is unsteady, keep the last one
			if (len < 0.08 * tangent.length() * view.length() && previous != null) {
				side = previous;
			} else if (len < 1.0E-9) {
				side = new Vec3(0.0, 1.0, 0.0);
			} else {
				side = side.scale(1.0 / len);
			}
			// never flip, or the strip twists into a bow tie
			if (previous != null && side.dot(previous) < 0.0) {
				side = side.scale(-1.0);
			}
			sides[i] = side;
			previous = side;
		}
		int glowAlpha = alpha(0.55F * alpha), coreAlpha = alpha(alpha);
		float g = glowWidth * 0.5F, c = coreWidth * 0.5F;
		for (int i = 0; i < n - 1; i++) {
			Vec3 p0 = points.get(i), p1 = points.get(i + 1);
			for (int s = -1; s <= 1; s += 2) {
				vertex(vc, pose, p0.add(sides[i].scale(s * g)), GLOW_R, GLOW_G, GLOW_B, 0);
				vertex(vc, pose, p0, GLOW_R, GLOW_G, GLOW_B, glowAlpha);
				vertex(vc, pose, p1, GLOW_R, GLOW_G, GLOW_B, glowAlpha);
				vertex(vc, pose, p1.add(sides[i + 1].scale(s * g)), GLOW_R, GLOW_G, GLOW_B, 0);
			}
			vertex(vc, pose, p0.subtract(sides[i].scale(c)), 255, 255, 255, coreAlpha);
			vertex(vc, pose, p0.add(sides[i].scale(c)), 255, 255, 255, coreAlpha);
			vertex(vc, pose, p1.add(sides[i + 1].scale(c)), 255, 255, 255, coreAlpha);
			vertex(vc, pose, p1.subtract(sides[i + 1].scale(c)), 255, 255, 255, coreAlpha);
		}
	}

	/** A short straight bar whose width lies along {@code side} (an eye: flat in the face, thin from the side). */
	static void slit(VertexConsumer vc, PoseStack.Pose pose, Vec3 p0, Vec3 p1, Vec3 side, float coreWidth, float glowWidth, float alpha) {
		if (alpha <= 0.003F) {
			return;
		}
		int glowAlpha = alpha(0.55F * alpha), coreAlpha = alpha(alpha);
		float g = glowWidth * 0.5F, c = coreWidth * 0.5F;
		for (int s = -1; s <= 1; s += 2) {
			vertex(vc, pose, p0.add(side.scale(s * g)), GLOW_R, GLOW_G, GLOW_B, 0);
			vertex(vc, pose, p0, GLOW_R, GLOW_G, GLOW_B, glowAlpha);
			vertex(vc, pose, p1, GLOW_R, GLOW_G, GLOW_B, glowAlpha);
			vertex(vc, pose, p1.add(side.scale(s * g)), GLOW_R, GLOW_G, GLOW_B, 0);
		}
		vertex(vc, pose, p0.subtract(side.scale(c)), 255, 255, 255, coreAlpha);
		vertex(vc, pose, p0.add(side.scale(c)), 255, 255, 255, coreAlpha);
		vertex(vc, pose, p1.add(side.scale(c)), 255, 255, 255, coreAlpha);
		vertex(vc, pose, p1.subtract(side.scale(c)), 255, 255, 255, coreAlpha);
	}

	/** A round flash facing the camera: a yellow halo round a white middle, both fading to the edge. */
	static void flash(VertexConsumer vc, PoseStack.Pose pose, Vec3 center, Quaternionfc facing, float radius, float alpha) {
		if (alpha <= 0.003F || radius <= 0.0F) {
			return;
		}
		PoseStack.Pose p = pose.copy();
		p.translate((float)center.x, (float)center.y, (float)center.z);
		p.rotate(facing);
		disc(vc, p, radius, GLOW_R, GLOW_G, GLOW_B, alpha(0.6F * alpha));
		disc(vc, p, radius * 0.4F, 255, 255, 255, alpha(alpha));
	}

	private static void disc(VertexConsumer vc, PoseStack.Pose pose, float radius, int r, int g, int b, int middle) {
		int segments = 16;
		for (int k = 0; k < segments; k++) {
			double a0 = Math.PI * 2.0 * k / segments, a1 = Math.PI * 2.0 * (k + 1) / segments;
			Vec3 e0 = new Vec3(Math.cos(a0) * radius, Math.sin(a0) * radius, 0.0), e1 = new Vec3(Math.cos(a1) * radius, Math.sin(a1) * radius, 0.0);
			vertex(vc, pose, Vec3.ZERO, r, g, b, middle);
			vertex(vc, pose, e0, r, g, b, 0);
			vertex(vc, pose, e1, r, g, b, 0);
			vertex(vc, pose, Vec3.ZERO, r, g, b, middle);
		}
	}

	private static void vertex(VertexConsumer vc, PoseStack.Pose pose, Vec3 p, int r, int g, int b, int a) {
		vc.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(r, g, b, a);
	}

	private static int alpha(float alpha) {
		return Mth.clamp((int)(alpha * 255.0F), 0, 255);
	}
}
