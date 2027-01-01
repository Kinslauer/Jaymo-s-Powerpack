package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.wings.WingRig;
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
 * Out of flight the membrane drains back along the bones until none is left, and the bones lie wrapped
 * round the body as armour: the arm over the shoulder, the fingers round the ribs to the chest.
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
		Fold[] folds,
		double boneScale,
		double camber,
		double phaseOffset
	) {}

	/** The three ways the folded bones can lie: wrapped round the body, down the back as a ridge, or over the shoulders as a cape's frame. */
	enum Lay { ARMOUR, RIDGE, CAPE }

	/**
	 * Where the bones rest on the body: the arm's two joints, then three points along each finger from the wrist.
	 * Width is a folded plate's. Ridge gives the heights of the short spines down the middle of the back, standing out as far as depth.
	 */
	record Fold(Vec3 elbow, Vec3 wrist, Vec3[] back, Vec3[] front, Vec3[] tip, double width, double[] ridge, double depth) {
		/**
		 * Round the ribs to the chest. Side and depth are the half width and half depth of whatever they wrap, armour included.
		 * Rows give each finger's height at the back, and sink is how far it drops by the chest.
		 * With a collar, the first finger hooks over the shoulder through that point and down onto the collarbone.
		 */
		static Fold wrapped(Vec3 elbow, Vec3 wrist, Vec3 collar, double side, double depth, double[] rows, double sink, double[] tips, double width) {
			int n = rows.length;
			Vec3[] back = new Vec3[n], front = new Vec3[n], tip = new Vec3[n];
			for (int i = 0; i < n; i++) {
				boolean over = i == 0 && collar != null;
				back[i] = over ? collar : new Vec3(side + 0.6, rows[i], depth + 0.1);
				front[i] = over ? new Vec3(collar.x - 0.7, collar.y + 0.7, -depth - 0.3) : new Vec3(side + 0.5, rows[i] + sink * 0.5, -depth - 0.1);
				tip[i] = new Vec3(tips[i], rows[i] + sink, -depth - 0.75);
			}
			return new Fold(elbow, wrist, back, front, tip, width, rows, depth);
		}

		/**
		 * Hanging down the back. The fingers start side by side at top, from the outermost (x) inward by gap, and end at foot,
		 * spread by flare (below 1 draws them in). Step is how much further down and out each next finger's tip reaches.
		 */
		static Fold hung(Vec3 elbow, Vec3 wrist, int count, double top, double foot, double x, double gap, double flare, double z, double out, Vec3 step,
				double width, double[] ridge) {
			Vec3[] back = new Vec3[count], front = new Vec3[count], tip = new Vec3[count];
			for (int i = 0; i < count; i++) {
				double at = x - gap * i, rise = step.z * i;
				back[i] = new Vec3(at, top, z + rise);
				front[i] = new Vec3(at * (1.0 + flare) * 0.5, Mth.lerp(0.55, top, foot) + step.y * i * 0.5, z + rise + out * 0.35);
				tip[i] = new Vec3(at * flare, foot + step.y * i, z + rise + out);
			}
			return new Fold(elbow, wrist, back, front, tip, width, ridge, z);
		}
	}

	private static final double[] BARE = {};

	static final Spec RIFTSTRIDER = new Spec(
		new Vec3(0.0, 2.0, 2.0), new Vec3(2.0, 2.0, 3.0), new Vec3(1.8, 9.8, 2.4),
		8.4, 10.2,
		new double[] {16.0, 18.0, 18.4, 15.6},
		new double[] {-12.0, -38.0, -64.0, -92.0},
		new double[] {9.0, 13.0, 15.0, 11.0},
		32.0, 14.0, 22.0, 8.0,
		new Fold[] {Fold.wrapped(new Vec3(6.2, -1.5, 1.4), new Vec3(3.3, 2.8, 2.9), new Vec3(4.9, -1.0, 0.9), 4.0, 2.0,
			new double[] {1.2, 3.9, 6.6, 9.2}, 1.1, new double[] {2.3, 1.9, 1.9, 2.5}, 0.85),
			Fold.hung(new Vec3(3.7, 0.2, 2.8), new Vec3(3.5, 4.8, 2.9), 4, 6.4, 11.2, 3.0, 0.78, 0.55, 2.7, 0.3, new Vec3(0.0, 0.9, 0.3), 0.6, BARE),
			Fold.hung(new Vec3(5.6, -1.7, -0.5), new Vec3(5.2, 0.9, 3.0), 4, 4.6, 11.6, 4.7, 1.25, 1.12, 3.0, 1.5, new Vec3(0.0, 0.5, 0.1), 0.62, BARE)}, 0.72, 2.1, 0.0
	);

	// 9.00 blocks full neutral flight span at Sovereign scale (TALL = 2.15).
	static final Spec SOVEREIGN_SINGLE = new Spec(
		new Vec3(0.0, 2.2, 2.0), new Vec3(2.0, 2.2, 3.0), new Vec3(1.8, 10.2, 2.4),
		9.0, 11.0,
		new double[] {17.35, 19.6, 20.4, 17.6},
		new double[] {-10.0, -35.0, -62.0, -92.0},
		new double[] {9.0, 13.0, 15.0, 11.0},
		34.0, 14.0, 24.0, 8.0,
		new Fold[] {Fold.wrapped(new Vec3(7.0, -2.9, 1.6), new Vec3(3.5, 2.8, 3.1), new Vec3(5.1, -2.5, 0.9), 4.5, 3.3,
			new double[] {0.6, 3.5, 6.5, 9.2}, 1.2, new double[] {2.9, 2.6, 2.4, 1.9}, 0.95),
			Fold.hung(new Vec3(3.8, 0.0, 3.3), new Vec3(3.7, 5.0, 3.5), 4, 6.6, 11.6, 3.2, 0.82, 0.55, 3.3, 0.3, new Vec3(0.0, 1.0, 0.35), 0.68, BARE),
			Fold.hung(new Vec3(6.0, -3.0, -0.6), new Vec3(5.5, 0.8, 3.6), 4, 4.6, 12.2, 5.0, 1.32, 1.14, 3.6, 1.7, new Vec3(0.0, 0.6, 0.1), 0.72, BARE)}, 0.85, 2.3, 0.0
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
			new Fold[] {Fold.wrapped(new Vec3(6.8, -4.2, 2.2), new Vec3(4.0, 1.6, 4.9), new Vec3(5.2, -3.3, 1.2), 5.0, 4.0,
				new double[] {0.0, 1.5, 3.1, 4.7}, 0.9, new double[] {3.0, 2.9, 2.8, 2.3}, 0.8),
			Fold.hung(new Vec3(4.0, -0.6, 4.9), new Vec3(4.1, 3.8, 4.9), 4, 5.6, 8.6, 3.7, 0.95, 0.5, 4.7, 0.5, new Vec3(0.0, 0.5, 0.35), 0.6, BARE),
			Fold.hung(new Vec3(6.4, -4.4, -0.4), new Vec3(6.0, 0.4, 4.8), 4, 4.0, 11.4, 5.6, 1.45, 1.15, 4.9, 1.9, new Vec3(0.0, 0.6, 0.1), 0.72, BARE)}, 1.15, 3.0, 0.0
		),
		new Spec(
			new Vec3(0.0, 3.2, 4.6), new Vec3(2.1, 3.2, 5.8), new Vec3(1.9, 8.4, 4.2),
			12.0, 14.4,
			new double[] {22.6, 23.8, 20.4},
			new double[] {-18.0, -44.0, -74.0},
			new double[] {12.0, 15.0, 13.0},
			12.0, 18.0, 4.0, 12.0,
			new Fold[] {Fold.wrapped(new Vec3(4.4, 4.2, 5.6), new Vec3(3.9, 6.4, 4.4), null, 4.5, 3.5,
				new double[] {6.0, 7.5, 9.0}, 0.9, new double[] {2.2, 2.1, 2.1}, 0.72),
			Fold.hung(new Vec3(4.4, 3.6, 5.0), new Vec3(4.1, 7.2, 4.5), 3, 8.6, 11.4, 3.5, 1.2, 0.5, 4.2, 0.6, new Vec3(0.0, 0.7, 0.4), 0.58, BARE),
			Fold.hung(new Vec3(5.4, 3.6, 4.6), new Vec3(5.5, 7.4, 4.4), 3, 9.4, 14.8, 5.2, 1.85, 1.2, 4.3, 2.3, new Vec3(0.0, 0.7, 0.1), 0.62, BARE)}, 0.95, 2.3, -0.55
		),
		new Spec(
			new Vec3(0.0, 5.0, 4.8), new Vec3(2.0, 5.0, 6.2), new Vec3(1.8, 10.6, 3.4),
			9.2, 11.0,
			new double[] {17.2, 18.0, 15.2},
			new double[] {-34.0, -60.0, -88.0},
			new double[] {15.0, 17.0, 14.0},
			-14.0, 22.0, -20.0, 16.0,
			new Fold[] {Fold.wrapped(new Vec3(4.0, 8.4, 4.8), new Vec3(3.4, 10.3, 3.8), null, 4.0, 3.0,
				new double[] {10.2, 11.6, 13.0}, 1.4, new double[] {1.7, 2.3, 2.9}, 0.66),
			Fold.hung(new Vec3(4.0, 7.6, 4.3), new Vec3(3.7, 10.6, 3.8), 3, 11.8, 14.4, 3.0, 1.05, 0.45, 3.6, 0.7, new Vec3(0.0, 0.8, 0.4), 0.52, BARE),
			Fold.hung(new Vec3(4.6, 7.8, 4.2), new Vec3(4.6, 11.0, 3.9), 3, 12.8, 17.6, 4.3, 1.55, 1.25, 3.8, 2.7, new Vec3(0.0, 0.7, 0.1), 0.52, BARE)}, 0.80, 1.8, -1.10
		)
	};

	private static final double SCALLOP = 0.20;
	private static final double PORTAL_OFFSET = 0.11;
	private static final int GATE_SIDES = 12;
	/** Where the gate stands: on the ends of the two mounts behind the shoulders, or on Convergence's spine box. */
	static final Vec3 GATE = new Vec3(0.0, 2.4, 4.8), HIGH_GATE = new Vec3(0.0, 2.75, 6.3);
	static final double GATE_RADIUS = 2.9;
	/** Half the thickness of a folded bone plate. */
	private static final double PLATE = 0.6;

	/** Mockup switches. */
	static Lay lay = Lay.ARMOUR;
	static boolean push, rig;

	private ArsenalWings() {}

	private record WingPose(
		Vec3 spine, Vec3 shoulder, Vec3 midBack, Vec3 hip, Vec3 elbow, Vec3 wrist,
		Vec3[] knuckles, Vec3[] bends, Vec3[] tips, Skin skin, double boneScale, double open, Fold fold
	) {}

	/** The membrane's own corners. It hangs on the whole wing at reach 1 and has run back into the shoulder at 0. */
	private record Skin(
		Vec3 shoulder, Vec3 elbow, Vec3 wrist, Vec3 midBack, Vec3 hip, Vec3[] knuckles, Vec3[] tips,
		Vec3[] scallops, Vec3 hipScallop, double reach
	) {}

	static void submitPair(PoseStack pose, SubmitNodeCollector collector, Identifier texture, Atlas atlas,
			Spec spec, float open, float ageInTicks, float cast, boolean endSky, boolean low, int light) {
		// The bones lead the way out and the skin follows. Coming home the skin is gone before they settle.
		if (rig) { submitRig(pose, collector, texture, atlas, spec, open, ageInTicks, cast, endSky, low, light); return; }
		double ease = push ? (open < SWALLOW ? 0.0 : 1.0) : smooth(open / 0.9);
		double reach = push ? (open < SWALLOW ? 0.0 : 1.0) : reach(open);
		double phase = low ? 0.0 : ageInTicks * 0.24 + spec.phaseOffset();
		WingPose right = through(solve(spec, ease, reach, phase, cast, low, 1.0), open);
		WingPose left = through(solve(spec, ease, reach, phase, cast, low, -1.0), open);
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (stack, buf) -> {
			drawBones(buf, stack, atlas, right, light);
			drawBones(buf, stack, atlas, left, light);
			if (reach > 0.01) {
				drawMembrane(buf, stack, atlas, right, light);
				drawMembrane(buf, stack, atlas, left, light);
			}
		});
		if (endSky && !low && reach > 0.01) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), (stack, buf) -> {
				drawEndPortal(buf, stack, right);
				drawEndPortal(buf, stack, left);
			});
		}
	}

	/** The gate between the shoulders that the skin pours out of and back into. It never closes, and swells as the skin passes. */
	static void submitGate(PoseStack pose, SubmitNodeCollector collector, Identifier texture, Atlas atlas,
			double radius, Vec3 at, float open, float ageInTicks, boolean endSky, boolean low, int light) {
		double swell = radius * (1.0 + (push ? 0.8 * Math.sin(Math.PI * smooth(open)) : 0.35 * Math.sin(Math.PI * reach(open))));
		double turn = low ? 0.0 : ageInTicks * 0.04;
		Vec3[] inner = ring(at, swell, turn);
		Vec3[] outer = ring(at.add(0.0, 0.0, -0.15), swell * 1.12, turn);
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (stack, buf) -> {
			for (int i = 0; i < GATE_SIDES; i++) {
				Vec3 a = outer[i], b = outer[(i + 1) % GATE_SIDES];
				strut(buf, stack, atlas, a, b, 0.5, 0.5, 0.45, 0.45, new Vec3(0.0, 0.0, 1.0), 1, light);
				if (i % 2 == 0) spur(buf, stack, atlas, a, a.subtract(at).add(0.0, 0.0, 0.8), 1.5, 0.42, light);
			}
			if (!endSky || low) paintGate(buf, stack, atlas, at, inner, light);
		});
		if (endSky && !low) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), (stack, buf) -> {
				for (int i = 0; i < GATE_SIDES; i += 2) {
					posVert(buf, stack, at);
					posVert(buf, stack, inner[i]);
					posVert(buf, stack, inner[i + 1]);
					posVert(buf, stack, inner[(i + 2) % GATE_SIDES]);
					posVert(buf, stack, inner[(i + 2) % GATE_SIDES]);
					posVert(buf, stack, inner[i + 1]);
					posVert(buf, stack, inner[i]);
					posVert(buf, stack, at);
				}
			});
		}
	}

	private static Vec3[] ring(Vec3 at, double radius, double turn) {
		Vec3[] points = new Vec3[GATE_SIDES];
		for (int i = 0; i < GATE_SIDES; i++) {
			double angle = turn + Math.PI * 2.0 * i / GATE_SIDES;
			points[i] = at.add(Math.cos(angle) * radius, Math.sin(angle) * radius, 0.0);
		}
		return points;
	}

	/** The middle of the membrane sheet, for forms with no End sky and for low-end mode. */
	private static void paintGate(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, Vec3 at, Vec3[] ring, int light) {
		for (int i = 0; i < GATE_SIDES; i++) {
			double a = Math.PI * 2.0 * i / GATE_SIDES, b = Math.PI * 2.0 * (i + 1) / GATE_SIDES;
			memTri(buf, pose, atlas, at, 0.46F, 0.5F,
				ring[i], 0.46F + 0.26F * (float) Math.cos(a), 0.5F + 0.36F * (float) Math.sin(a),
				ring[(i + 1) % GATE_SIDES], 0.46F + 0.26F * (float) Math.cos(b), 0.5F + 0.36F * (float) Math.sin(b), light);
		}
	}

	private static double reach(double open) {
		return smooth((open - 0.22) / 0.78);
	}

	private static double smooth(double t) {
		double c = Mth.clamp(t, 0.0, 1.0);
		return c * c * (3.0 - 2.0 * c);
	}

	private static WingPose solve(Spec spec, double ease, double reach, double phase, float cast, boolean low, double side) {
		Fold fold = spec.folds()[lay.ordinal()];
		double beat = low ? 0.0 : Math.sin(phase) * ease;
		double vel = low ? 0.0 : Math.cos(phase) * ease;
		double upRecover = Math.max(0.0, vel);
		Vec3 shoulder = spec.shoulder();

		// Shoulder drives down and forward on the power stroke, lifts and sweeps back on recovery.
		double humElev = spec.openHumElev() + 16.0 * beat + 7.0 * cast;
		double humYaw = spec.openHumYaw() + 11.0 * beat - 15.0 * cast;
		Vec3 openElbow = shoulder.add(dir(humElev, humYaw).scale(spec.humerus()));

		// Elbow flexes inward on the upstroke and extends wide on the downstroke.
		double foreElev = spec.openForeElev() + 12.0 * beat - 11.0 * upRecover + 6.0 * cast;
		double foreYaw = spec.openForeYaw() + 14.0 * beat + 12.0 * upRecover - 10.0 * cast;
		Vec3 openWrist = openElbow.add(dir(foreElev, foreYaw).scale(spec.forearm()));
		// Wrapped bones bristle a little on a cast.
		double lift = 0.5 * cast * (1.0 - ease);
		Vec3 elbow = rest(fold.elbow(), lift).lerp(openElbow, ease);
		Vec3 wrist = rest(fold.wrist(), lift).lerp(openWrist, ease);

		int count = spec.fingers().length;
		Vec3[] knuckles = new Vec3[count];
		Vec3[] bends = new Vec3[count];
		Vec3[] tips = new Vec3[count];
		for (int i = 0; i < count; i++) {
			double lag1 = 0.24 + 0.08 * i;
			double lag2 = 0.62 + 0.12 * i;
			double beat1 = low ? 0.0 : Math.sin(phase - lag1) * ease;
			double beat2 = low ? 0.0 : Math.sin(phase - lag2) * ease;
			double len = spec.fingers()[i];

			double e1 = spec.fanElev()[i] + (13.0 - i * 1.4) * beat1 + 4.0 * cast;
			double y1 = spec.fanYaw()[i] + (12.0 - i * 1.1) * beat1 - 8.0 * cast;
			double cup = (0.65 - 0.35 * beat1) * (1.0 - 0.12 * i);
			Vec3 mid = openWrist.add(dir(e1, y1).scale(len * 0.48))
				.add(0.0, -spec.camber() * cup, -spec.camber() * 0.78 * cup);

			double e2 = e1 - 6.0 + (9.5 - i * 1.1) * (beat2 - beat1);
			double y2 = y1 + 5.0 + (14.0 - i * 1.1) * (beat2 - beat1);
			Vec3 tip = mid.add(dir(e2, y2).scale(len * 0.52));

			knuckles[i] = mirror(rest(fold.back()[i], lift).lerp(mid, ease), side);
			bends[i] = mirror(rest(fold.front()[i], lift).lerp(mid.lerp(tip, 0.5), ease), side);
			tips[i] = mirror(rest(fold.tip()[i], lift).lerp(tip, ease), side);
		}
		Vec3 mShoulder = mirror(shoulder, side);
		Vec3 mHip = mirror(spec.hip(), side);
		Vec3 mMidBack = mShoulder.lerp(mHip, 0.5);
		Vec3 mElbow = mirror(elbow, side);
		Vec3 mWrist = mirror(wrist, side);
		return new WingPose(spec.spine(), mShoulder, mMidBack, mHip, mElbow, mWrist, knuckles, bends, tips,
			skin(mShoulder, mMidBack, mHip, mElbow, mWrist, knuckles, bends, tips, spec.shoulder().z > 5.0 ? HIGH_GATE : GATE, reach),
			spec.boneScale(), ease, fold);
	}

	/** How much of a push is the armour being drawn into the gate. The wing comes out of it after. */
	private static final double SWALLOW = 0.3;

	/** Pushing through the gate: every point of the wing runs into it, then the open wing comes out whole, narrow and straight back at first. */
	private static WingPose through(WingPose w, double open) {
		if (!push || open <= 0.0 || open >= 1.0) return w;
		Vec3 gate = w.shoulder.z > 5.0 ? HIGH_GATE : GATE;
		double s = open < SWALLOW ? 1.0 - smooth(open / SWALLOW) : 1.0 - Mth.square((1.0 - open) / (1.0 - SWALLOW));
		boolean out = open >= SWALLOW;
		java.util.function.UnaryOperator<Vec3> f = p -> {
			Vec3 d = p.subtract(gate);
			if (!out) return gate.add(d.scale(s));
			double far = Math.hypot(d.x, d.y);
			return gate.add(d.x * Math.pow(s, 1.6), d.y * Math.pow(s, 1.25), d.z * s + far * 0.55 * s * (1.0 - s) * 1.6);
		};
		Skin k = w.skin;
		Skin skin = new Skin(f.apply(k.shoulder), f.apply(k.elbow), f.apply(k.wrist), f.apply(k.midBack), f.apply(k.hip), each(k.knuckles, f), each(k.tips, f),
			each(k.scallops, f), f.apply(k.hipScallop), k.reach);
		return new WingPose(f.apply(w.spine), f.apply(w.shoulder), f.apply(w.midBack), f.apply(w.hip), f.apply(w.elbow), f.apply(w.wrist),
			each(w.knuckles, f), each(w.bends, f), each(w.tips, f), skin, w.boneScale * (0.25 + 0.75 * s), w.open,
			new Fold(w.fold.elbow(), w.fold.wrist(), w.fold.back(), w.fold.front(), w.fold.tip(), w.fold.width() * (0.3 + 0.7 * s), out || s < 0.9 ? BARE : w.fold.ridge(), w.fold.depth()));
	}

	private static Vec3[] each(Vec3[] points, java.util.function.UnaryOperator<Vec3> f) {
		Vec3[] moved = new Vec3[points.length];
		for (int i = 0; i < points.length; i++) moved[i] = f.apply(points[i]);
		return moved;
	}

	/** The wing with fingers that bend all along their length and a skin that bellies. */
	private static void submitRig(PoseStack pose, SubmitNodeCollector collector, Identifier texture, Atlas atlas,
			Spec spec, float open, float ageInTicks, float cast, boolean endSky, boolean low, int light) {
		double[] o = {spec.openHumElev(), spec.openHumYaw(), spec.openForeElev(), spec.openForeYaw()};
		WingRig.Shape shape = new WingRig.Shape(spec.spine(), spec.shoulder(), spec.hip(), spec.humerus(), spec.forearm(), spec.fingers(), spec.fanElev(), spec.fanYaw(),
			o, new double[] {20.0, 70.0, -70.0, 74.0, -82.0, 78.0}, 0.3, RIG_DROOP, 0.1, 0.24, spec.boneScale() * 0.42, spec.phaseOffset());
		double phase = low ? 0.0 : ageInTicks * 0.24;
		WingRig.Pose[] pair = {WingRig.pose(shape, 1.0, open, phase, cast, low), WingRig.pose(shape, -1.0, open, phase, cast, low)};
		int bays = spec.fingers().length - 1;
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (stack, buf) -> {
			for (WingRig.Pose w : pair) {
				WingRig.bones(w, (from, to, a, b, kind) -> strut(buf, stack, atlas, from, to, a, b, kind.ordinal(), light));
				Corner[] quad = new Corner[4];
				int[] n = {0};
				WingRig.skin(w, (at, bay, across, down, normal, shade) -> {
					float u, v;
					if (bay < bays) {
						u = Mth.lerp(down, 0.62F, 0.96F - 0.16F * (bay + across));
						v = 0.10F + 0.9F * down;
					} else {
						u = Mth.lerp(across, 0.04F, Mth.lerp(down, 0.62F, 0.96F - 0.16F * bays));
						v = 0.06F + 0.94F * down;
					}
					quad[n[0]++] = new Corner(at, (0.5F + u * (atlas.memW() - 1.0F)) / atlas.w(), (0.5F + v * (atlas.memH() - 1.0F)) / atlas.h(), normal, (int) (255.0F * shade));
					if (n[0] == 4) {
						n[0] = 0;
						for (int i = 0; i < 4; i++) vert(buf, stack, quad[i].at, quad[i].u, quad[i].v, quad[i].normal, quad[i].shade, light);
						for (int i = 3; i >= 0; i--) vert(buf, stack, quad[i].at, quad[i].u, quad[i].v, quad[i].normal.reverse(), quad[i].shade, light);
					}
				});
			}
		});
		if (endSky && !low) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), (stack, buf) -> {
				for (WingRig.Pose w : pair) WingRig.panes(w, PORTAL_OFFSET, 0.35, at -> posVert(buf, stack, at));
			});
		}
	}

	static double RIG_DROOP = 16.0;

	private record Corner(Vec3 at, float u, float v, Vec3 normal, int shade) {}

	private static Vec3 rest(Vec3 p, double lift) {
		return lift <= 0.0 ? p : p.add(outward(p).scale(lift));
	}

	/** Up the fingers to the wrist first, then what is left of it runs down into the gate. */
	private static Skin skin(Vec3 shoulder, Vec3 midBack, Vec3 hip, Vec3 elbow, Vec3 wrist,
			Vec3[] knuckles, Vec3[] bends, Vec3[] tips, Vec3 gate, double reach) {
		int count = tips.length;
		double arm = smooth(reach / 0.3);
		double hand = Math.max(0.0, (reach - 0.3) / 0.7);
		Vec3 end = gate.lerp(wrist, arm);
		Vec3[] near = new Vec3[count];
		Vec3[] far = new Vec3[count];
		for (int i = 0; i < count; i++) {
			near[i] = hand >= 1.0 ? knuckles[i] : end.lerp(knuckles[i], hand);
			far[i] = hand >= 0.5 ? bends[i].lerp(tips[i], hand * 2.0 - 1.0) : near[i].lerp(bends[i], hand * 2.0);
		}
		Vec3[] scallops = new Vec3[count - 1];
		for (int i = 0; i < count - 1; i++) {
			scallops[i] = scallop(far[i], far[i + 1], end, SCALLOP + 0.35 * (1.0 - hand));
		}
		Vec3 bend = gate.lerp(elbow, arm);
		Vec3 low = gate.lerp(hip, arm);
		return new Skin(gate.lerp(shoulder, arm), bend, end, gate.lerp(midBack, arm), low, near, far, scallops,
			scallop(far[count - 1], low, bend, 0.16 + 0.35 * (1.0 - reach)), reach);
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

	/** 3D tapered bone frame. Folded, the same bones broaden and flatten into plates against the body. */
	private static void drawBones(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, WingPose w, int light) {
		double b = w.boneScale();
		double side = Math.signum(w.shoulder.x);
		double spurScale = 0.35 + 0.65 * w.open;
		double plate = w.fold.width();

		bone(buf, pose, atlas, w, w.spine, w.shoulder, 0.95 * b, 1.05 * b, plate, plate, 0, light);
		bone(buf, pose, atlas, w, w.shoulder, w.midBack, 0.72 * b, 0.62 * b, plate, plate * 0.9, 0, light);
		bone(buf, pose, atlas, w, w.midBack, w.hip, 0.62 * b, 0.55 * b, plate * 0.9, plate * 0.6, 0, light);
		bone(buf, pose, atlas, w, w.shoulder, w.elbow, 1.15 * b, 0.88 * b, plate * 1.3, plate * 2.1, 0, light);
		bone(buf, pose, atlas, w, w.elbow, w.wrist, 0.88 * b, 0.68 * b, plate * 2.1, plate * 1.4, 0, light);

		int n = w.tips.length;
		for (int i = 0; i < n; i++) {
			double r0 = (0.64 - i * 0.06) * b;
			double r1 = (0.42 - i * 0.04) * b;
			double r2 = 0.16 * b;
			double rb = (r1 + r2) * 0.5;
			bone(buf, pose, atlas, w, w.wrist, w.knuckles[i], r0, r1, plate, plate * 1.15, 1, light);
			bone(buf, pose, atlas, w, w.knuckles[i], w.bends[i], r1, rb, plate * 1.15, plate * 1.1, 1, light);
			bone(buf, pose, atlas, w, w.bends[i], w.tips[i], rb, r2, plate * 1.1, plate * 0.45, w.open < 0.4 ? 2 : 1, light);
			Vec3 tipDir = w.tips[i].subtract(w.bends[i]);
			spur(buf, pose, atlas, w.tips[i], tipDir, (2.2 - i * 0.2) * b * spurScale, 0.22 * b, light);
		}

		// Trailing hip tendon closing the inner sail. It goes with the skin.
		double tendon = w.skin.reach;
		if (tendon > 0.05) {
			strut(buf, pose, atlas, w.skin.tips[n - 1], w.skin.hipScallop, 0.34 * b * tendon, 0.28 * b * tendon, 1, light);
			strut(buf, pose, atlas, w.skin.hipScallop, w.skin.hip, 0.28 * b * tendon, 0.26 * b * tendon, 0, light);
		}

		// A short ridge down the middle of the back, shared by the pair and folded away in flight.
		if (side > 0.0) {
			for (double y : w.fold.ridge()) {
				spur(buf, pose, atlas, new Vec3(0.0, y, w.hip.z), new Vec3(0.0, -0.55, 1.0),
					(w.fold.depth() - w.hip.z + 2.2) * (1.0 - w.open), 0.7, light);
			}
		}

		// Angular elbow and wrist joint spurs.
		spur(buf, pose, atlas, w.elbow, new Vec3(0.25 * side, -1.0, 0.4), 3.2 * b * (0.55 + 0.45 * w.open), 0.68 * b, light);
		spur(buf, pose, atlas, w.wrist, new Vec3(0.38 * side, -1.0, Mth.lerp(w.open, 0.9, -0.25)), 4.8 * b * spurScale, 0.78 * b, light);
	}

	/** Away from the body's middle, for laying a bone flat on it. */
	private static Vec3 outward(Vec3 p) {
		Vec3 out = new Vec3(p.x, Math.min(0.0, p.y) * 2.5, p.z);
		return out.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : out.normalize();
	}

	private static Vec3 facing(Vec3 a, Vec3 b, double open) {
		return outward(a.add(b).scale(0.5)).lerp(new Vec3(0.0, 1.0, 0.0), open);
	}

	/** Round and tapered in flight (ra to rb), a flat plate (wa to wb wide) when folded. */
	private static void bone(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, WingPose w,
			Vec3 a, Vec3 b, double ra, double rb, double wa, double wb, int band, int light) {
		double o = w.open;
		strut(buf, pose, atlas, a, b, Mth.lerp(o, wa, ra), Mth.lerp(o, wb, rb),
			Mth.lerp(o, PLATE, ra), Mth.lerp(o, PLATE, rb), facing(a, b, o), band, light);
	}

	/** Continuous double-sided opaque portal membrane covering every bay from the spine to all wingtips. */
	private static void drawMembrane(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, WingPose wing, int light) {
		Skin w = wing.skin;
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
	private static void drawEndPortal(VertexConsumer buf, PoseStack.Pose pose, WingPose wing) {
		Skin w = wing.skin;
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
		strut(buf, pose, atlas, a, b, ra, rb, ra, rb, new Vec3(0.0, 1.0, 0.0), band, light);
	}

	/** The same with its own half width and half thickness at each end, the thin way facing along the hint. */
	private static void strut(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas,
			Vec3 a, Vec3 b, double ra, double rb, double ta, double tb, Vec3 hint, int band, int light) {
		Vec3 dir = b.subtract(a);
		if (dir.lengthSqr() < 1.0E-6) return;
		dir = dir.normalize();
		Vec3 u = dir.cross(hint);
		if (u.lengthSqr() < 0.0975 * hint.lengthSqr()) u = dir.cross(new Vec3(1.0, 0.0, 0.0));
		u = u.normalize();
		Vec3 v = dir.cross(u).normalize();
		Vec3[] ea = {u.scale(ra), v.scale(ta), u.scale(-ra), v.scale(-ta)};
		Vec3[] eb = {u.scale(rb), v.scale(tb), u.scale(-rb), v.scale(-tb)};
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
