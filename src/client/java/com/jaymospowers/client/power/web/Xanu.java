package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.web.model.SymbioteBbModel;
import com.jaymospowers.power.web.ReefKing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/** Black Reef film rig. The throne bearer alone wears it, including during the low-health rally. */
final class Xanu {
	private static final Identifier MODEL = JaymosPowers.id("symbiote_models/xanu.bbmodel");
	private static final Identifier SKIN = JaymosPowers.id("textures/entity/symbiote_models/xanu.png");
	private static final Identifier GLOW = JaymosPowers.id("textures/entity/symbiote_models/xanu_emissive.png");
	private static final RenderStateDataKey<Float> OPEN = RenderStateDataKey.create(() -> "jaymospowers:xanu_wings");
	// Match the film's 1.75 scale inside the already enlarged host.
	private static final float SCALE = 1.75F / 2.2F;

	// Jointed wing bone lengths (in Xanu model pixels) tuned to a sweeping ~26-block dragon/symbiote silhouette.
	private static final double L_HUMERUS = 31.0, L_FOREARM = 38.0;
	private static final double[] L_FINGER = {63.0, 71.0, 76.0, 71.0, 58.0};
	private static final double[] FAN_ELEV = {-12.0, -36.0, -60.0, -84.0, -108.0};
	private static final double[] FAN_YAW = {10.0, 14.0, 16.0, 14.0, 8.0};
	private static final double SCALLOP = 0.22;

	private Xanu() {}

	private record WingPose(Vec3 spine, Vec3 shoulder, Vec3 midBack, Vec3 hip, Vec3 elbow, Vec3 wrist, Vec3[] knuckles, Vec3[] tips) {}

	/** How far his wings are out, per Xanu in sight. */
	private static final class Spread {
		float last;
		float open;
	}

	private static final Map<LivingEntity, Spread> SPREADS = new WeakHashMap<>();

	static boolean extract(LivingEntity entity, AvatarRenderState body) {
		Boolean winged = entity.getAttached(ReefKing.WINGED);
		if (winged == null) {
			body.setData(OPEN, null);
			SPREADS.remove(entity);
			return false;
		}
		Spread spread = SPREADS.computeIfAbsent(entity, ignored -> new Spread());
		float passed = Mth.clamp(body.ageInTicks - spread.last, 0.0F, 10.0F);
		spread.last = body.ageInTicks;
		spread.open = Mth.clamp(spread.open + (winged ? passed / 16.0F : -passed / 12.0F), 0.0F, 1.0F);
		body.setData(OPEN, spread.open);
		return true;
	}

	static boolean submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState body) {
		Float t = body.getData(OPEN);
		if (t == null) return false;
		SymbioteBbModel model = SymbioteBbModel.load(MODEL);
		if (model == null) return false;
		boolean walk = body.walkAnimationSpeed > 0.04F;
		boolean attack = body.swingAnimation > 0;
		var anim = model.findAnimation(attack ? "attack" : walk ? "walk" : "idle");
		double time = attack ? body.swingAnimation : walk ? body.walkAnimationPos * 0.127 : body.ageInTicks / 20.0;
		model.submitAnimated(pose, out.order(1), RenderTypes.entityCutout(SKIN), light, anim, time, body.yRot, body.xRot, SCALE, false);
		boolean low = LowEndMode.on();
		if (!low) model.submitAnimated(pose, out.order(2), RenderTypes.eyes(GLOW), LightCoordsUtil.FULL_BRIGHT,
			anim, time, body.yRot, body.xRot, SCALE * 1.001F, false);
		if (t > 0.01F) {
			float open = t * t * (3.0F - 2.0F * t);
			wings(pose, out, light, open, body.ageInTicks * 0.145F, low);
		}
		return true;
	}

	private static void wings(PoseStack pose, SubmitNodeCollector out, int light, float open, float phase, boolean low) {
		pose.pushPose();
		pose.translate(0.0F, 1.5F, 0.0F);
		pose.scale(SCALE, SCALE, SCALE);
		WingPose right = solveWing(open, phase, low, 1.0);
		WingPose left = solveWing(open, phase, low, -1.0);
		out.submitCustomGeometry(pose, RenderTypes.entityCutout(WebTubes.TEXTURE), (stack, buf) -> {
			bones(buf, stack, right, open, light);
			bones(buf, stack, left, open, light);
		});
		out.submitCustomGeometry(pose, RenderTypes.entityCutout(WebSymbioteWingsLayer.TEXTURE), (stack, buf) -> {
			membrane(buf, stack, right, false, LightCoordsUtil.FULL_BRIGHT);
			membrane(buf, stack, left, true, LightCoordsUtil.FULL_BRIGHT);
		});
		pose.popPose();
	}

	/** Forward kinematics from shoulder -> elbow -> wrist -> 5 two-segment arched fingers, anchored flush into Xanu's back. */
	private static WingPose solveWing(float open, float phase, boolean low, double side) {
		// They are made of his symbiote, so they grow out of his back and sink into it again whole.
		double scaleL = 0.03 + 0.97 * open;
		double sunk = -3.4 * (1.0 - open);
		double beat = low ? 0.0 : Math.sin(phase) * open;
		double vel = low ? 0.0 : Math.cos(phase) * open;
		double upRecover = Math.max(0.0, vel);

		Vec3 spine = new Vec3(0.0, -27.0, 3.6 + sunk);
		Vec3 shoulder = new Vec3(3.0, -27.0, 3.8 + sunk);
		Vec3 midBack = new Vec3(2.7, -21.8, 3.4 + sunk);
		Vec3 hip = new Vec3(2.9, -16.5, 3.1 + sunk);

		// Shoulder drives down and forward on the power stroke, lifts and sweeps back on recovery.
		double humElev = Mth.lerp(open, 42.0, 38.0) + 18.0 * beat;
		double humYaw = Mth.lerp(open, 68.0, 14.0) + 13.0 * beat;
		Vec3 elbow = shoulder.add(dir(humElev, humYaw).scale(L_HUMERUS * scaleL));

		// Elbow flexes inward on the upstroke to spill air and snaps wide on the downstroke.
		double foreElev = Mth.lerp(open, -62.0, 30.0) + 14.0 * beat - 12.0 * upRecover;
		double foreYaw = Mth.lerp(open, 74.0, 7.0) + 16.0 * beat + 10.0 * upRecover;
		Vec3 wrist = elbow.add(dir(foreElev, foreYaw).scale(L_FOREARM * scaleL));

		Vec3[] knuckles = new Vec3[5];
		Vec3[] tips = new Vec3[5];
		for (int i = 0; i < 5; i++) {
			double lag1 = 0.25 + 0.08 * i;
			double lag2 = 0.68 + 0.12 * i;
			double beat1 = low ? 0.0 : Math.sin(phase - lag1) * open;
			double beat2 = low ? 0.0 : Math.sin(phase - lag2) * open;
			double len = L_FINGER[i] * scaleL;

			double e1 = Mth.lerp(open, -80.0 - i * 2.5, FAN_ELEV[i]) + (15.0 - i * 1.4) * beat1;
			double y1 = Mth.lerp(open, 76.0, FAN_YAW[i]) + (14.0 - i * 1.1) * beat1;
			// Upward and forward 3D airfoil camber at the mid-knuckle, cupping air on the downstroke.
			double camber = (1.0 - 0.11 * i) * open;
			double cup = 0.65 - 0.35 * beat1;
			Vec3 mid = wrist.add(dir(e1, y1).scale(len * 0.48))
				.add(0.0, -5.2 * camber * cup, -4.0 * camber * cup);

			// Distal phalanx curves slightly downward and whips behind the proximal beat.
			double e2 = e1 - 8.0 * open + (11.0 - i * 1.2) * (beat2 - beat1);
			double y2 = y1 + 6.0 * open + (16.0 - i * 1.2) * (beat2 - beat1);
			Vec3 tip = mid.add(dir(e2, y2).scale(len * 0.52));

			knuckles[i] = mirror(mid, side);
			tips[i] = mirror(tip, side);
		}
		return new WingPose(spine, mirror(shoulder, side), mirror(midBack, side), mirror(hip, side),
			mirror(elbow, side), mirror(wrist, side), knuckles, tips);
	}

	/** Unit vector in right-wing Y-down coordinates (+X out, +Y down, +Z back); elev > 0 points up, yaw > 0 sweeps back. */
	private static Vec3 dir(double elevDeg, double yawDeg) {
		double e = elevDeg * Mth.DEG_TO_RAD;
		double y = yawDeg * Mth.DEG_TO_RAD;
		double ce = Math.cos(e);
		return new Vec3(ce * Math.cos(y), -Math.sin(e), ce * Math.sin(y));
	}

	private static Vec3 mirror(Vec3 p, double side) {
		return new Vec3(p.x * side, p.y, p.z);
	}

	private static void bones(VertexConsumer buf, PoseStack.Pose pose, WingPose w, float open, int light) {
		double side = Math.signum(w.shoulder.x);
		// Spine root socket, back anchor brace, and muscular leading arm (humerus + forearm).
		tube(buf, pose, w.spine, w.shoulder, 2.6 * open, 3.0 * open, WebTubes.BLACK, light);
		tube(buf, pose, w.shoulder, w.midBack, 2.0 * open, 1.6 * open, WebTubes.BLACK, light);
		tube(buf, pose, w.midBack, w.hip, 1.6 * open, 1.4 * open, WebTubes.BLACK, light);
		tube(buf, pose, w.shoulder, w.elbow, 3.4 * open, 2.6 * open, WebTubes.BLACK, light);
		tube(buf, pose, w.elbow, w.wrist, 2.6 * open, 1.9 * open, WebTubes.BLACK, light);

		// Five articulated 2-segment finger ribs from the wrist through the arched mid-knuckles to tapered tips.
		for (int i = 0; i < 5; i++) {
			double rBase = (1.75 - i * 0.14) * open;
			double rMid = (1.05 - i * 0.08) * open;
			double rTip = 0.36 * open;
			tube(buf, pose, w.wrist, w.knuckles[i], rBase, rMid, WebTubes.BLACK, light);
			tube(buf, pose, w.knuckles[i], w.tips[i], rMid, rTip, WebTubes.RED, light);
		}

		// Trailing edge tendon from the innermost finger down to the hip anchor.
		Vec3 hipSc = scallop(w.tips[4], w.hip, w.elbow, 0.18);
		tube(buf, pose, w.tips[4], hipSc, 0.9 * open, 0.72 * open, WebTubes.BLACK, light);
		tube(buf, pose, hipSc, w.hip, 0.72 * open, 0.65 * open, WebTubes.BLACK, light);

		// Predatory joint spurs at shoulder, elbow, double wrist thumb-claw, and finger tips.
		spike(buf, pose, w.shoulder, new Vec3(0.45 * side, -0.9, 0.35), 7.0 * open, 1.6 * open, light);
		spike(buf, pose, w.elbow, new Vec3(0.25 * side, -1.0, 0.45), 10.5 * open, 2.1 * open, light);
		spike(buf, pose, w.wrist, new Vec3(0.32 * side, -1.0, -0.25), 16.5 * open, 2.4 * open, light);
		spike(buf, pose, w.wrist, new Vec3(0.65 * side, -0.82, 0.3), 10.5 * open, 1.5 * open, light);
		for (int i = 0; i < 5; i++) {
			spike(buf, pose, w.tips[i], w.tips[i].subtract(w.knuckles[i]), (6.0 - i * 0.6) * open, 0.55 * open, light);
		}
	}

	/** Watertight, double-sided cambered membrane covering leading propatagium, all finger bays, and full back-to-hip sail. */
	private static void membrane(VertexConsumer buf, PoseStack.Pose pose, WingPose w, boolean left, int light) {
		// Leading propatagium filling the inner elbow bend.
		tri(buf, pose, w.shoulder, w.elbow, w.wrist, left, light);

		// Four scalloped, cambered finger bays sharing exact knuckle vertices (zero seams or gaps).
		for (int i = 0; i < 4; i++) {
			Vec3 sc = scallop(w.tips[i], w.tips[i + 1], w.wrist, SCALLOP);
			tri(buf, pose, w.wrist, w.knuckles[i], w.knuckles[i + 1], left, light);
			tri(buf, pose, w.knuckles[i], w.tips[i], sc, left, light);
			tri(buf, pose, w.knuckles[i], sc, w.knuckles[i + 1], left, light);
			tri(buf, pose, w.knuckles[i + 1], sc, w.tips[i + 1], left, light);
		}

		// Inner sail sealing shoulder -> elbow -> wrist -> innermost rib -> hip -> midBack -> shoulder flush to the back.
		Vec3 hipSc = scallop(w.tips[4], w.hip, w.elbow, 0.18);
		tri(buf, pose, w.elbow, w.wrist, w.knuckles[4], left, light);
		tri(buf, pose, w.shoulder, w.elbow, w.knuckles[4], left, light);
		tri(buf, pose, w.shoulder, w.knuckles[4], w.midBack, left, light);
		tri(buf, pose, w.midBack, w.knuckles[4], hipSc, left, light);
		tri(buf, pose, w.knuckles[4], w.tips[4], hipSc, left, light);
		tri(buf, pose, w.midBack, hipSc, w.hip, left, light);
	}

	private static Vec3 scallop(Vec3 a, Vec3 b, Vec3 hub, double pull) {
		Vec3 mid = a.add(b).scale(0.5);
		return mid.add(hub.subtract(mid).scale(pull));
	}

	private static void tube(VertexConsumer buf, PoseStack.Pose pose, Vec3 a, Vec3 b, double ra, double rb, int swatch, int light) {
		if (ra < 0.05 && rb < 0.05) return;
		WebTubes.cord(buf, pose, a.scale(1.0 / 16.0), b.scale(1.0 / 16.0), ra / 16.0, rb / 16.0, swatch, light);
	}

	private static void spike(VertexConsumer buf, PoseStack.Pose pose, Vec3 at, Vec3 dir, double length, double radius, int light) {
		if (length < 0.25 || radius < 0.05 || dir.lengthSqr() < 1.0E-6) return;
		Vec3 tip = at.add(dir.normalize().scale(length));
		WebTubes.prism(buf, pose, at.scale(1.0 / 16.0), tip.scale(1.0 / 16.0), null,
			radius / 16.0, radius / 16.0, 0.0, 0.0, WebTubes.SHEEN, light);
	}

	/** Double-sided triangle mapped onto the symbiote wing membrane texture. */
	private static void tri(VertexConsumer buf, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, boolean left, int light) {
		Vec3 normal = b.subtract(a).cross(c.subtract(a));
		normal = normal.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : normal.normalize();
		Vec3 back = normal.reverse();
		vert(buf, pose, a, left, normal, light);
		vert(buf, pose, b, left, normal, light);
		vert(buf, pose, c, left, normal, light);
		vert(buf, pose, c, left, normal, light);
		vert(buf, pose, c, left, back, light);
		vert(buf, pose, b, left, back, light);
		vert(buf, pose, a, left, back, light);
		vert(buf, pose, a, left, back, light);
	}

	private static void vert(VertexConsumer buf, PoseStack.Pose pose, Vec3 p, boolean left, Vec3 n, int light) {
		float x = (float) (left ? -p.x : p.x);
		float u = Mth.clamp(x / 122.0F, 0.02F, 0.98F);
		float v = Mth.clamp(((float) p.y + 76.0F) / 140.0F, 0.02F, 0.98F);
		WebTubes.vertex(buf, pose, p.scale(1.0 / 16.0), u, v, n, light);
	}
}
