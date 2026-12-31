package com.jaymospowers.client.power.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Jointed wing kinematics, 3D bone struts and continuous double-sided portal membranes shared by
 * Riftstrider, Void Sovereign, Infernal Sovereign and Dimensional Convergence.
 * All coordinates are player model pixels (+X out from spine, +Y down, +Z behind).
 */
final class ArsenalWings {
	/** Atlas layout for membrane and 3 bone swatches (primary arm, veined rib, joint spur). */
	record Atlas(float w, float h, float memW, float memH, float boneU0, float boneU1, float boneBandH) {}

	static final Atlas SOVEREIGN_ATLAS = new Atlas(128.0F, 64.0F, 48.0F, 36.0F, 50.0F, 60.0F, 12.0F);
	static final Atlas RIFT_ATLAS = new Atlas(64.0F, 48.0F, 48.0F, 32.0F, 50.0F, 62.0F, 10.5F);

	record Spec(
		Vec3 spine,
		Vec3 shoulder,
		Vec3 hip,
		double humerus,
		double forearm,
		double[] fingers,
		double[] fanElev,
		double[] fanYaw,
		double openHumElev,
		double openHumYaw,
		double openForeElev,
		double openForeYaw,
		double foldScale,
		double foldHumElev,
		double boneScale,
		double camber,
		double phaseOffset
	) {}

	static final Spec RIFTSTRIDER = new Spec(
		new Vec3(0.0, 2.0, 2.0), new Vec3(2.0, 2.0, 3.0), new Vec3(1.8, 9.8, 2.4),
		8.4, 10.2,
		new double[] {16.0, 18.0, 18.4, 15.6},
		new double[] {-12.0, -38.0, -64.0, -92.0},
		new double[] {9.0, 13.0, 15.0, 11.0},
		32.0, 14.0, 22.0, 8.0,
		0.38, 56.0, 0.72, 2.1, 0.0
	);

	// 9.00 blocks full neutral flight span at Sovereign scale (TALL = 2.15).
	static final Spec SOVEREIGN_SINGLE = new Spec(
		new Vec3(0.0, 2.2, 2.0), new Vec3(2.0, 2.2, 3.0), new Vec3(1.8, 10.2, 2.4),
		9.0, 11.0,
		new double[] {17.35, 19.6, 20.4, 17.6},
		new double[] {-10.0, -35.0, -62.0, -92.0},
		new double[] {9.0, 13.0, 15.0, 11.0},
		34.0, 14.0, 24.0, 8.0,
		0.38, 56.0, 0.85, 2.3, 0.0
	);

	// Convergence triad: 3 layered pairs anchored into the armored spine; primary pair reaches 15.00 blocks.
	static final Spec[] CONVERGENCE = {
		new Spec(
			new Vec3(0.0, 1.4, 4.2), new Vec3(2.1, 1.4, 5.2), new Vec3(1.9, 6.2, 4.4),
			15.2, 18.6,
			new double[] {30.4, 32.8, 31.8, 25.4},
			new double[] {-8.0, -30.0, -54.0, -82.0},
			new double[] {8.0, 12.0, 14.0, 11.0},
			38.0, 14.0, 26.0, 8.0,
			0.28, 56.0, 1.15, 3.0, 0.0
		),
		new Spec(
			new Vec3(0.0, 3.2, 4.6), new Vec3(2.1, 3.2, 5.8), new Vec3(1.9, 8.4, 4.2),
			12.0, 14.4,
			new double[] {22.6, 23.8, 20.4},
			new double[] {-18.0, -44.0, -74.0},
			new double[] {12.0, 15.0, 13.0},
			12.0, 18.0, 4.0, 12.0,
			0.28, 50.0, 0.95, 2.3, -0.55
		),
		new Spec(
			new Vec3(0.0, 5.0, 4.8), new Vec3(2.0, 5.0, 6.2), new Vec3(1.8, 10.6, 3.4),
			9.2, 11.0,
			new double[] {17.2, 18.0, 15.2},
			new double[] {-34.0, -60.0, -88.0},
			new double[] {15.0, 17.0, 14.0},
			-14.0, 22.0, -20.0, 16.0,
			0.28, 38.0, 0.80, 1.8, -1.10
		)
	};

	private static final double SCALLOP = 0.20;
	private static final double PORTAL_OFFSET = 0.11;

	private ArsenalWings() {}

	private record WingPose(
		Vec3 spine, Vec3 shoulder, Vec3 midBack, Vec3 hip, Vec3 elbow, Vec3 wrist,
		Vec3[] knuckles, Vec3[] tips, Vec3[] scallops, Vec3 hipScallop, double boneScale, double open
	) {}

	static void submitPair(PoseStack pose, SubmitNodeCollector collector, Identifier texture, Atlas atlas,
			Spec spec, float open, float ageInTicks, float cast, boolean endSky, boolean low, int light) {
		float ease = open * open * (3.0F - 2.0F * open);
		double phase = low ? 0.0 : ageInTicks * 0.24 + spec.phaseOffset();
		WingPose right = solve(spec, ease, phase, cast, low, 1.0);
		WingPose left = solve(spec, ease, phase, cast, low, -1.0);
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (stack, buf) -> {
			drawBones(buf, stack, atlas, right, light);
			drawBones(buf, stack, atlas, left, light);
			drawMembrane(buf, stack, atlas, right, light);
			drawMembrane(buf, stack, atlas, left, light);
		});
		if (endSky && !low) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), (stack, buf) -> {
				drawEndPortal(buf, stack, right);
				drawEndPortal(buf, stack, left);
			});
		}
	}

	private static WingPose solve(Spec spec, float ease, double phase, float cast, boolean low, double side) {
		double scaleL = spec.foldScale() + (1.0 - spec.foldScale()) * ease;
		double idleBreath = low ? 0.0 : Math.sin(phase * 0.45) * 1.8 * (1.0 - ease);
		double beat = low ? 0.0 : Math.sin(phase) * ease;
		double vel = low ? 0.0 : Math.cos(phase) * ease;
		double upRecover = Math.max(0.0, vel);

		Vec3 spine = spec.spine();
		Vec3 shoulder = spec.shoulder();
		Vec3 hip = spec.hip();
		Vec3 midBack = shoulder.lerp(hip, 0.5);

		// Shoulder drives down and forward on the power stroke, lifts and sweeps back on recovery.
		double humElev = Mth.lerp(ease, spec.foldHumElev(), spec.openHumElev())
			+ 16.0 * beat + 7.0 * cast + idleBreath;
		double humYaw = Mth.lerp(ease, 70.0, spec.openHumYaw())
			+ 11.0 * beat - 15.0 * cast;
		Vec3 elbow = shoulder.add(dir(humElev, humYaw).scale(spec.humerus() * scaleL));

		// Elbow flexes inward on the upstroke and extends wide on the downstroke.
		double foreElev = Mth.lerp(ease, -68.0, spec.openForeElev())
			+ 12.0 * beat - 11.0 * upRecover + 6.0 * cast - idleBreath * 0.6;
		double foreYaw = Mth.lerp(ease, 74.0, spec.openForeYaw())
			+ 14.0 * beat + 12.0 * upRecover - 10.0 * cast;
		Vec3 wrist = elbow.add(dir(foreElev, foreYaw).scale(spec.forearm() * scaleL));

		int count = spec.fingers().length;
		Vec3[] knuckles = new Vec3[count];
		Vec3[] tips = new Vec3[count];
		for (int i = 0; i < count; i++) {
			double lag1 = 0.24 + 0.08 * i;
			double lag2 = 0.62 + 0.12 * i;
			double beat1 = low ? 0.0 : Math.sin(phase - lag1) * ease;
			double beat2 = low ? 0.0 : Math.sin(phase - lag2) * ease;
			double len = spec.fingers()[i] * scaleL;

			double e1 = Mth.lerp(ease, -82.0 - i * 2.5, spec.fanElev()[i]) + (13.0 - i * 1.4) * beat1 + 4.0 * cast;
			double y1 = Mth.lerp(ease, 78.0, spec.fanYaw()[i]) + (12.0 - i * 1.1) * beat1 - 8.0 * cast;
			double cup = (0.65 - 0.35 * beat1) * (1.0 - 0.12 * i) * ease;
			Vec3 mid = wrist.add(dir(e1, y1).scale(len * 0.48))
				.add(0.0, -spec.camber() * cup, -spec.camber() * 0.78 * cup);

			double e2 = e1 - 6.0 * ease + (9.5 - i * 1.1) * (beat2 - beat1);
			double y2 = y1 + 5.0 * ease + (14.0 - i * 1.1) * (beat2 - beat1);
			Vec3 tip = mid.add(dir(e2, y2).scale(len * 0.52));

			knuckles[i] = mirror(mid, side);
			tips[i] = mirror(tip, side);
		}
		Vec3 mShoulder = mirror(shoulder, side);
		Vec3 mMidBack = mirror(midBack, side);
		Vec3 mHip = mirror(hip, side);
		Vec3 mElbow = mirror(elbow, side);
		Vec3 mWrist = mirror(wrist, side);

		Vec3[] scallops = new Vec3[count - 1];
		for (int i = 0; i < count - 1; i++) {
			scallops[i] = scallop(tips[i], tips[i + 1], mWrist, SCALLOP);
		}
		Vec3 hipSc = scallop(tips[count - 1], mHip, mElbow, 0.16);
		return new WingPose(spine, mShoulder, mMidBack, mHip, mElbow, mWrist,
			knuckles, tips, scallops, hipSc, spec.boneScale(), ease);
	}

	private static Vec3 dir(double elevDeg, double yawDeg) {
		double e = elevDeg * Mth.DEG_TO_RAD;
		double y = yawDeg * Mth.DEG_TO_RAD;
		double ce = Math.cos(e);
		return new Vec3(ce * Math.cos(y), -Math.sin(e), ce * Math.sin(y));
	}

	private static Vec3 mirror(Vec3 p, double side) {
		return new Vec3(p.x * side, p.y, p.z);
	}

	private static Vec3 scallop(Vec3 a, Vec3 b, Vec3 hub, double pull) {
		Vec3 mid = a.add(b).scale(0.5);
		return mid.add(hub.subtract(mid).scale(pull));
	}

	/** 3D tapered armored bone frame: spine mount, humerus, forearm, 2-segment finger ribs, hip tendon and joint spurs. */
	private static void drawBones(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, WingPose w, int light) {
		double b = w.boneScale();
		double side = Math.signum(w.shoulder.x);
		double spurScale = 0.35 + 0.65 * w.open;

		strut(buf, pose, atlas, w.spine, w.shoulder, 0.95 * b, 1.05 * b, 0, light);
		strut(buf, pose, atlas, w.shoulder, w.midBack, 0.72 * b, 0.62 * b, 0, light);
		strut(buf, pose, atlas, w.midBack, w.hip, 0.62 * b, 0.55 * b, 0, light);
		strut(buf, pose, atlas, w.shoulder, w.elbow, 1.15 * b, 0.88 * b, 0, light);
		strut(buf, pose, atlas, w.elbow, w.wrist, 0.88 * b, 0.68 * b, 0, light);

		int n = w.tips.length;
		for (int i = 0; i < n; i++) {
			double r0 = (0.64 - i * 0.06) * b;
			double r1 = (0.42 - i * 0.04) * b;
			double r2 = 0.16 * b;
			strut(buf, pose, atlas, w.wrist, w.knuckles[i], r0, r1, 1, light);
			strut(buf, pose, atlas, w.knuckles[i], w.tips[i], r1, r2, 1, light);
			Vec3 tipDir = w.tips[i].subtract(w.knuckles[i]);
			spur(buf, pose, atlas, w.tips[i], tipDir, (2.2 - i * 0.2) * b * spurScale, 0.22 * b, light);
		}

		// Trailing hip tendon closing the inner sail.
		strut(buf, pose, atlas, w.tips[n - 1], w.hipScallop, 0.34 * b, 0.28 * b, 1, light);
		strut(buf, pose, atlas, w.hipScallop, w.hip, 0.28 * b, 0.26 * b, 0, light);

		// Angular elbow and wrist joint spurs.
		spur(buf, pose, atlas, w.elbow, new Vec3(0.25 * side, -1.0, 0.4), 3.2 * b * spurScale, 0.68 * b, light);
		spur(buf, pose, atlas, w.wrist, new Vec3(0.38 * side, -1.0, -0.25), 4.8 * b * spurScale, 0.78 * b, light);
	}

	/** Continuous double-sided opaque portal membrane covering every bay from the spine to all wingtips. */
	private static void drawMembrane(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, WingPose w, int light) {
		// Leading propatagium between shoulder, elbow and wrist.
		memTri(buf, pose, atlas, w.shoulder, 0.05F, 0.05F, w.elbow, 0.30F, 0.02F, w.wrist, 0.62F, 0.05F, light);

		int n = w.tips.length;
		for (int i = 0; i < n - 1; i++) {
			float uA = 0.96F - 0.16F * i;
			float uB = 0.96F - 0.16F * (i + 1);
			float uM = 0.5F * (uA + uB);
			// Upper cambered bay from wrist to mid-knuckles.
			memTri(buf, pose, atlas, w.wrist, 0.62F, 0.10F, w.knuckles[i], uA * 0.85F, 0.52F,
				w.knuckles[i + 1], uB * 0.85F, 0.52F, light);
			// Lower scalloped bay to the shimmering trailing rim (v = 1.0).
			memTri(buf, pose, atlas, w.knuckles[i], uA * 0.85F, 0.52F, w.tips[i], uA, 1.0F,
				w.scallops[i], uM, 1.0F, light);
			memTri(buf, pose, atlas, w.knuckles[i], uA * 0.85F, 0.52F, w.scallops[i], uM, 1.0F,
				w.knuckles[i + 1], uB * 0.85F, 0.52F, light);
			memTri(buf, pose, atlas, w.knuckles[i + 1], uB * 0.85F, 0.52F, w.scallops[i], uM, 1.0F,
				w.tips[i + 1], uB, 1.0F, light);
		}

		// Inner sail anchored flush to shoulder -> midBack -> hip (zero gap behind the torso).
		int last = n - 1;
		memTri(buf, pose, atlas, w.elbow, 0.30F, 0.05F, w.wrist, 0.62F, 0.10F, w.knuckles[last], 0.44F, 0.56F, light);
		memTri(buf, pose, atlas, w.shoulder, 0.05F, 0.08F, w.elbow, 0.30F, 0.05F, w.knuckles[last], 0.44F, 0.56F, light);
		memTri(buf, pose, atlas, w.shoulder, 0.05F, 0.08F, w.knuckles[last], 0.44F, 0.56F, w.midBack, 0.04F, 0.55F, light);
		memTri(buf, pose, atlas, w.midBack, 0.04F, 0.55F, w.knuckles[last], 0.44F, 0.56F, w.hipScallop, 0.24F, 1.0F, light);
		memTri(buf, pose, atlas, w.knuckles[last], 0.44F, 0.56F, w.tips[last], 0.38F, 1.0F, w.hipScallop, 0.24F, 1.0F, light);
		memTri(buf, pose, atlas, w.midBack, 0.04F, 0.55F, w.hipScallop, 0.24F, 1.0F, w.hip, 0.04F, 0.96F, light);
	}

	/**
	 * Continuous double-sided live End portal shader covering the exact articulated wing mesh.
	 * Outer trailing boundary vertices pull 6% inward so the animated shimmering cutout rim stays crisp around every edge,
	 * while all internal bay edges remain shared and watertight with zero gaps.
	 */
	private static void drawEndPortal(VertexConsumer buf, PoseStack.Pose pose, WingPose w) {
		int n = w.tips.length;
		Vec3[] inTips = new Vec3[n];
		Vec3[] inScallops = new Vec3[n - 1];
		for (int i = 0; i < n; i++) {
			inTips[i] = w.tips[i].lerp(w.knuckles[i], 0.06);
		}
		for (int i = 0; i < n - 1; i++) {
			inScallops[i] = w.scallops[i].lerp(w.wrist, 0.05);
		}
		Vec3 inHipSc = w.hipScallop.lerp(w.midBack, 0.05);

		portalTri(buf, pose, w.shoulder, w.elbow, w.wrist);
		for (int i = 0; i < n - 1; i++) {
			portalTri(buf, pose, w.wrist, w.knuckles[i], w.knuckles[i + 1]);
			portalTri(buf, pose, w.knuckles[i], inTips[i], inScallops[i]);
			portalTri(buf, pose, w.knuckles[i], inScallops[i], w.knuckles[i + 1]);
			portalTri(buf, pose, w.knuckles[i + 1], inScallops[i], inTips[i + 1]);
		}
		int last = n - 1;
		portalTri(buf, pose, w.elbow, w.wrist, w.knuckles[last]);
		portalTri(buf, pose, w.shoulder, w.elbow, w.knuckles[last]);
		portalTri(buf, pose, w.shoulder, w.knuckles[last], w.midBack);
		portalTri(buf, pose, w.midBack, w.knuckles[last], inHipSc);
		portalTri(buf, pose, w.knuckles[last], inTips[last], inHipSc);
		portalTri(buf, pose, w.midBack, inHipSc, w.hip);
	}

	private static void portalTri(VertexConsumer buf, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c) {
		Vec3 n = b.subtract(a).cross(c.subtract(a));
		if (n.lengthSqr() < 1.0E-9) return;
		Vec3 off = n.normalize().scale(PORTAL_OFFSET);
		posVert(buf, pose, a.add(off));
		posVert(buf, pose, b.add(off));
		posVert(buf, pose, c.add(off));
		posVert(buf, pose, c.add(off));
		posVert(buf, pose, c.subtract(off));
		posVert(buf, pose, b.subtract(off));
		posVert(buf, pose, a.subtract(off));
		posVert(buf, pose, a.subtract(off));
	}

	private static void posVert(VertexConsumer buf, PoseStack.Pose pose, Vec3 p) {
		buf.addVertex(pose, (float) (p.x / 16.0), (float) (p.y / 16.0), (float) (p.z / 16.0));
	}

	private static void memTri(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas,
			Vec3 a, float ua, float va, Vec3 b, float ub, float vb, Vec3 c, float uc, float vc, int light) {
		Vec3 n = b.subtract(a).cross(c.subtract(a));
		n = n.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : n.normalize();
		Vec3 back = n.reverse();
		float au = (0.5F + ua * (atlas.memW() - 1.0F)) / atlas.w();
		float av = (0.5F + va * (atlas.memH() - 1.0F)) / atlas.h();
		float bu = (0.5F + ub * (atlas.memW() - 1.0F)) / atlas.w();
		float bv = (0.5F + vb * (atlas.memH() - 1.0F)) / atlas.h();
		float cu = (0.5F + uc * (atlas.memW() - 1.0F)) / atlas.w();
		float cv = (0.5F + vc * (atlas.memH() - 1.0F)) / atlas.h();
		vert(buf, pose, a, au, av, n, 255, light);
		vert(buf, pose, b, bu, bv, n, 255, light);
		vert(buf, pose, c, cu, cv, n, 255, light);
		vert(buf, pose, c, cu, cv, n, 255, light);
		vert(buf, pose, c, cu, cv, back, 255, light);
		vert(buf, pose, b, bu, bv, back, 255, light);
		vert(buf, pose, a, au, av, back, 255, light);
		vert(buf, pose, a, au, av, back, 255, light);
	}

	private static void spur(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas,
			Vec3 at, Vec3 dir, double len, double radius, int light) {
		if (len < 0.2 || radius < 0.05 || dir.lengthSqr() < 1.0E-6) return;
		strut(buf, pose, atlas, at, at.add(dir.normalize().scale(len)), radius, 0.0, 2, light);
	}

	/** Four-sided tapered 3D bone strut between model-pixel endpoints a and b. */
	private static void strut(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas,
			Vec3 a, Vec3 b, double ra, double rb, int band, int light) {
		Vec3 dir = b.subtract(a);
		if (dir.lengthSqr() < 1.0E-6) return;
		dir = dir.normalize();
		Vec3 u = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0));
		u = u.normalize();
		Vec3 v = dir.cross(u).normalize();
		Vec3[] ea = {u.scale(ra), v.scale(ra), u.scale(-ra), v.scale(-ra)};
		Vec3[] eb = {u.scale(rb), v.scale(rb), u.scale(-rb), v.scale(-rb)};
		Vec3[] normals = {u.add(v).normalize(), v.subtract(u).normalize(), u.add(v).reverse().normalize(), u.subtract(v).normalize()};
		float u0 = (atlas.boneU0() + 0.5F) / atlas.w();
		float u1 = (atlas.boneU1() - 0.5F) / atlas.w();
		float v0 = (band * atlas.boneBandH() + 0.5F) / atlas.h();
		float v1 = ((band + 1) * atlas.boneBandH() - 0.5F) / atlas.h();
		int[] shades = {255, 224, 196, 232};
		for (int k = 0; k < 4; k++) {
			int next = (k + 1) % 4;
			Vec3 p0 = a.add(ea[k]), p1 = a.add(ea[next]), p2 = b.add(eb[next]), p3 = b.add(eb[k]);
			vert(buf, pose, p0, u0, v0, normals[k], shades[k], light);
			vert(buf, pose, p1, u1, v0, normals[k], shades[k], light);
			vert(buf, pose, p2, u1, v1, normals[k], shades[k], light);
			vert(buf, pose, p3, u0, v1, normals[k], shades[k], light);
		}
		if (ra > 0.15) cap(buf, pose, a, ea, dir.reverse(), u0, v0, u1, v1, light);
		if (rb > 0.15) cap(buf, pose, b, eb, dir, u0, v0, u1, v1, light);
	}

	private static void cap(VertexConsumer buf, PoseStack.Pose pose, Vec3 at, Vec3[] edges, Vec3 normal,
			float u0, float v0, float u1, float v1, int light) {
		boolean out = normal.dot(edges[0].cross(edges[1])) > 0.0;
		for (int k = 0; k < 4; k++) {
			Vec3 p = at.add(edges[out ? k : 3 - k]);
			vert(buf, pose, p, k == 1 || k == 2 ? u1 : u0, k >= 2 ? v1 : v0, normal, 220, light);
		}
	}

	private static void vert(VertexConsumer buf, PoseStack.Pose pose, Vec3 p, float u, float v, Vec3 n, int shade, int light) {
		buf.addVertex(pose, (float) (p.x / 16.0), (float) (p.y / 16.0), (float) (p.z / 16.0))
			.setColor(shade, shade, shade, 255)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
