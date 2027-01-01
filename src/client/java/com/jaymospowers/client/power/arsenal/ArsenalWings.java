package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.wings.WingRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The portal wings of Riftstrider, Void Sovereign, Infernal Sovereign and Dimensional Convergence, on {@link WingRig}'s bones.
 * At rest the membrane has drained back along the bones into the gate between the shoulders, and the bones lie on the body:
 * wrapped round it as armour, hung over the shoulders as a cape, or (Convergence) making up the whole suit of plate.
 * All coordinates are player model pixels (+X out from spine, +Y down, +Z behind).
 */
final class ArsenalWings {
	/** Atlas layout for membrane and 3 bone swatches (primary arm, veined rib, joint spur). */
	record Atlas(float w, float h, float memW, float memH, float boneU0, float boneU1, float boneBandH) {}

	static final Atlas SOVEREIGN_ATLAS = new Atlas(128.0F, 64.0F, 48.0F, 36.0F, 50.0F, 60.0F, 12.0F);
	static final Atlas RIFT_ATLAS = new Atlas(64.0F, 48.0F, 48.0F, 32.0F, 50.0F, 62.0F, 10.5F);

	/** What a folded bone lies on. */
	private enum On { BODY, ARM, LEG }

	/** One folded finger: half its width, the piece of armour it broadens into if any, and the points it's laid through from the wrist, in the space of what it lies on. */
	private record Lie(On on, double width, @Nullable SpinePlate plate, Vec3... by) {
		private Lie(On on, double width, Vec3... by) {
			this(on, width, null, by);
		}

		private Lie(On on, SpinePlate plate) {
			this(on, RIB, plate, plate.spine());
		}
	}

	/**
	 * Where the bones rest: the arm's two joints, then each finger. Width is half an arm plate's.
	 * Ridge gives the heights of the short spines down the middle of the back, standing out from a back this deep.
	 */
	record Fold(Vec3 elbow, Vec3 wrist, Lie[] fingers, double width, double[] ridge, double depth) {
		/**
		 * Round the ribs to the chest. Side and depth are the half width and half depth of whatever they wrap, armour included.
		 * Rows give each finger's height at the back, and sink is how far it drops by the chest.
		 * The first finger hooks over the shoulder through the collar and down onto the collarbone.
		 */
		static Fold wrapped(Vec3 elbow, Vec3 wrist, Vec3 collar, double side, double depth, double[] rows, double sink, double[] tips, double width) {
			Lie[] fingers = new Lie[rows.length];
			for (int i = 0; i < rows.length; i++) {
				Vec3 tip = new Vec3(tips[i], rows[i] + sink, -depth - 0.75);
				fingers[i] = i == 0
					? new Lie(On.BODY, width, collar, new Vec3(collar.x - 0.7, collar.y + 0.7, -depth - 0.3), tip)
					: new Lie(On.BODY, width, new Vec3(side + 0.6, rows[i], depth + 0.1), new Vec3(side + 0.75, rows[i] + sink * 0.25, 0.0),
						new Vec3(side + 0.5, rows[i] + sink * 0.5, -depth - 0.1), tip);
			}
			return new Fold(elbow, wrist, fingers, width, rows, depth);
		}

		/** Hanging down the back. The fingers start side by side at top, from the outermost (x) inward by gap, and end at foot, spread by flare. */
		static Fold hung(Vec3 elbow, Vec3 wrist, int count, double top, double foot, double x, double gap, double flare, double z, double out, double width) {
			Lie[] fingers = new Lie[count];
			for (int i = 0; i < count; i++) {
				double at = x - gap * i;
				fingers[i] = new Lie(On.BODY, width, new Vec3(at, top, z + 0.1 * i),
					new Vec3(at * (1.0 + flare) * 0.5, Mth.lerp(0.55, top, foot) + 0.3 * i, z + 0.1 * i + out * 0.35),
					new Vec3(at * flare, foot + 0.6 * i, z + 0.1 * i + out));
			}
			return new Fold(elbow, wrist, fingers, width, new double[0], z);
		}
	}

	record Spec(WingRig.Shape shape, Fold fold) {}

	/** The bones' lengths are sized to keep each form's span: Void and Infernal 9 blocks in flight, Convergence 15. */
	private static final double SIZE = 1.03;

	private static WingRig.Shape shape(Vec3 spine, Vec3 shoulder, Vec3 hip, double upper, double fore, double[] fingers,
			double[] rise, double[] sweep, double[] arm, double thick, double late) {
		double[] sized = new double[fingers.length];
		for (int i = 0; i < sized.length; i++) sized[i] = fingers[i] * SIZE;
		return new WingRig.Shape(spine, shoulder, hip, upper * SIZE, fore * SIZE, sized, rise, sweep, arm, 16.0, 0.1, 0.24, thick, late);
	}

	static final Spec RIFTSTRIDER = new Spec(
		shape(new Vec3(0.0, 2.0, 2.0), new Vec3(2.0, 2.0, 3.0), new Vec3(1.8, 9.8, 2.4), 8.4, 10.2,
			new double[] {16.0, 18.0, 18.4, 15.6}, new double[] {-12.0, -38.0, -64.0, -92.0}, new double[] {9.0, 13.0, 15.0, 11.0},
			new double[] {32.0, 14.0, 22.0, 8.0}, 0.3, 0.0),
		Fold.wrapped(new Vec3(6.2, -1.5, 1.4), new Vec3(3.3, 2.8, 2.9), new Vec3(4.9, -1.0, 0.9), 4.0, 2.0,
			new double[] {1.2, 3.9, 6.6, 9.2}, 1.1, new double[] {2.3, 1.9, 1.9, 2.5}, 0.85)
	);

	private static final WingRig.Shape SOVEREIGN = shape(new Vec3(0.0, 2.2, 2.0), new Vec3(2.0, 2.2, 3.0), new Vec3(1.8, 10.2, 2.4), 9.0, 11.0,
		new double[] {17.35, 19.6, 20.4, 17.6}, new double[] {-10.0, -35.0, -62.0, -92.0}, new double[] {9.0, 13.0, 15.0, 11.0},
		new double[] {34.0, 14.0, 24.0, 8.0}, 0.36, 0.0);

	static final Spec VOID = new Spec(SOVEREIGN,
		Fold.wrapped(new Vec3(7.0, -2.9, 1.6), new Vec3(3.5, 2.8, 3.1), new Vec3(5.1, -2.5, 0.9), 4.5, 3.3,
			new double[] {0.6, 3.5, 6.5, 9.2}, 1.2, new double[] {2.9, 2.6, 2.4, 1.9}, 0.95));

	static final Spec INFERNAL = new Spec(SOVEREIGN,
		Fold.hung(new Vec3(6.0, -3.0, -0.6), new Vec3(5.5, 0.8, 3.6), 4, 4.6, 12.2, 5.0, 1.32, 1.14, 3.6, 1.7, 0.72));

	/** Convergence's body as its armour is bent over it. An arm's or a leg's is as slim as {@link RiftstriderLayer} draws it. */
	private static final SpinePlate.Form TORSO = new SpinePlate.Form(0.0, 4.0, 2.0, 0.0, 0.0),
		SHOULDER = new SpinePlate.Form(0.95, 1.44, 1.56, -1.6, 2.8), ARM = new SpinePlate.Form(0.72, 1.44, 1.56, 0.0, 0.0), LEG = new SpinePlate.Form(0.0, 1.44, 1.56, 0.0, 0.0);

	/**
	 * Convergence's three layered pairs; the top one is the largest. Folded they are its armour, over a body of open void, each spine
	 * broadened into a plate. The top pair makes the pauldrons (three lames each) and the vambraces, the middle one the cuirass,
	 * the lowest the belt, the cuisses and the greaves.
	 */
	static final Spec[] CONVERGENCE = {
		new Spec(shape(new Vec3(0.0, 1.4, 2.0), new Vec3(2.1, 1.4, 3.2), new Vec3(1.9, 6.2, 2.4), 15.2, 18.6,
				new double[] {30.4, 32.8, 31.8, 25.4}, new double[] {-8.0, -30.0, -54.0, -82.0}, new double[] {8.0, 12.0, 14.0, 11.0},
				new double[] {38.0, 14.0, 26.0, 8.0}, 0.48, 0.0),
			new Fold(new Vec3(3.4, -1.2, 2.9), new Vec3(4.6, 0.4, 3.0), new Lie[] {
				new Lie(On.ARM, SpinePlate.of(SHOULDER, 4, new SpinePlate.End(2.6, -4.3, 1.1, 2.6, -1.6, 1.9), new SpinePlate.End(-0.6, -4.3, 1.1, -0.6, -1.2, 1.9), 0.5, 0.0, 0.1)),
				new Lie(On.ARM, SpinePlate.of(SHOULDER, 3, new SpinePlate.End(2.4, -2.1, 0.9, 2.4, 0.4, 1.6), new SpinePlate.End(-0.4, -1.8, 0.9, -0.4, 0.8, 1.6), 0.5, 0.0, 0.1)),
				new Lie(On.ARM, SpinePlate.of(SHOULDER, 3, new SpinePlate.End(2.2, -0.2, 0.6, 2.2, 2.2, 1.2), new SpinePlate.End(-0.2, 0.1, 0.6, -0.2, 2.7, 1.2), 0.5, 0.0, 0.1)),
				new Lie(On.ARM, SpinePlate.of(ARM, 10, new SpinePlate.End(-1.0, 6.0, 1.0, 3.0, 4.6, 1.15), new SpinePlate.End(-1.0, 9.8, 0.75, 3.0, 9.8, 0.75), 0.0, 0.3, 0.5,
					ARM.at(1.9, 1.5, 0.5), ARM.at(1.35, 3.8, 1.0)))
			}, 0.9, new double[] {0.6, 3.2, 5.8, 8.4}, 2.0)),
		new Spec(shape(new Vec3(0.0, 3.2, 2.0), new Vec3(2.1, 3.2, 3.5), new Vec3(1.9, 8.4, 2.5), 12.0, 14.4,
				new double[] {22.6, 23.8, 20.4}, new double[] {-18.0, -44.0, -74.0}, new double[] {12.0, 15.0, 13.0},
				new double[] {12.0, 18.0, 4.0, 12.0}, 0.4, -0.55),
			new Fold(new Vec3(2.9, 4.2, 3.2), new Vec3(3.9, 3.6, 2.6), new Lie[] {
				new Lie(On.BODY, SpinePlate.of(TORSO, 3, new SpinePlate.End(2.0, 0.2, 0.3, 2.0, 3.6, 0.6), new SpinePlate.End(0.0, 2.2, 0.6, 0.0, 5.4, 1.25), 0.0, 0.0, 0.0)),
				new Lie(On.BODY, SpinePlate.of(TORSO, 3, new SpinePlate.End(2.0, 3.3, 0.25, 2.0, 5.4, 0.55), new SpinePlate.End(0.0, 4.9, 0.5, 0.0, 7.5, 1.05), 0.0, 0.0, 0.0)),
				new Lie(On.BODY, SpinePlate.of(TORSO, 3, new SpinePlate.End(2.0, 6.5, 0.2, 2.0, 7.9, 0.5), new SpinePlate.End(0.0, 8.4, 0.4, 0.0, 9.9, 0.85), 0.0, 0.0, 0.0))
			}, 0.9, new double[0], 2.0)),
		new Spec(shape(new Vec3(0.0, 5.0, 2.0), new Vec3(2.0, 5.0, 3.8), new Vec3(1.8, 10.6, 2.6), 9.2, 11.0,
				new double[] {17.2, 18.0, 15.2}, new double[] {-34.0, -60.0, -88.0}, new double[] {15.0, 17.0, 14.0},
				new double[] {-14.0, 22.0, -20.0, 16.0}, 0.34, -1.10),
			new Fold(new Vec3(2.6, 7.6, 3.1), new Vec3(3.6, 9.8, 2.6), new Lie[] {
				new Lie(On.BODY, SpinePlate.of(TORSO, 3, new SpinePlate.End(2.0, 9.6, 0.45, 2.0, 11.3, 0.7), new SpinePlate.End(0.0, 11.2, 0.6, 0.0, 13.4, 1.0), 0.0, 0.0, 0.0)),
				new Lie(On.LEG, SpinePlate.of(LEG, 6, new SpinePlate.End(-0.2, 1.4, 0.6, 1.8, 0.2, 0.7), new SpinePlate.End(-0.35, 5.2, 0.85, 1.6, 4.6, 0.85), 0.6, 0.0, 0.25,
					LEG.at(1.8, 0.2, 0.7))),
				new Lie(On.LEG, SpinePlate.of(LEG, 6, new SpinePlate.End(-0.5, 5.9, 1.05, 1.5, 6.6, 1.05), new SpinePlate.End(-0.5, 11.0, 0.65, 1.5, 11.0, 0.65), 0.0, 0.25, 0.5,
					LEG.at(1.9, 1.6, 0.9), LEG.at(1.6, 4.0, 1.0), LEG.at(1.0, 5.6, 1.3)))
			}, 0.8, new double[0], 2.0))
	};

	private static final double PORTAL_OFFSET = 0.11;
	private static final int GATE_SIDES = 12;
	/** Where the gate stands, clear of the wings' roots, and how wide it is. */
	private static final Vec3 GATE = new Vec3(0.0, 2.4, 4.8);
	private static final double GATE_RADIUS = 2.9;
	/** Half the thickness of a folded bone, and half the width of one that stands as the rib of a plate. */
	private static final double PLATE = 0.55, RIB = 0.6;
	/** Where the plates are painted in Convergence's atlas (texels). */
	private static final float PLATE_U = 64.0F, PLATE_V = 0.0F, PLATE_W = 24.0F, PLATE_H = 8.0F;
	/** How much of a push is the spines being drawn into the gate. The wing comes out of it after. */
	private static final double SWALLOW = 0.3;

	private ArsenalWings() {}

	/** How a pair of wings stands this frame: {@code push} whether it comes out through the gate rather than swinging off the body. */
	record Moment(float open, boolean push, float age, float cast, boolean low) {
		Moment late(float by) {
			return new Moment(Mth.clamp(open * 1.2F - by, 0.0F, 1.0F), push, age, cast, low);
		}
	}

	/** The arms and legs as they're held this frame, seen from the body. */
	record Limbs(Matrix4f leftArm, Matrix4f rightArm, Matrix4f leftLeg, Matrix4f rightLeg) {
		static Limbs of(PlayerModel model) {
			PoseStack body = new PoseStack();
			model.body.translateAndRotate(body);
			Matrix4f back = body.last().pose().invert(new Matrix4f());
			return new Limbs(seen(back, model.leftArm, 1), seen(back, model.rightArm, -1), seen(back, model.leftLeg, 0), seen(back, model.rightLeg, 0));
		}

		private static Matrix4f seen(Matrix4f back, net.minecraft.client.model.geom.ModelPart limb, int side) {
			PoseStack pose = new PoseStack();
			// Layer submission precedes the deferred model's RiftstriderLayer.shape pass.
			pose.translate(-side * RiftstriderLayer.ARM_INSET / 16.0F, 0.0F, 0.0F);
			limb.translateAndRotate(pose);
			return back.mul(pose.last().pose(), new Matrix4f());
		}

		private @Nullable Matrix4f under(On on, boolean left) {
			return switch (on) {
				case BODY -> null;
				case ARM -> left ? leftArm : rightArm;
				case LEG -> left ? leftLeg : rightLeg;
			};
		}
	}

	private record Wing(WingRig.Joints bones, WingRig.@Nullable Sheet skin, List<SpinePlate> plates, double thick, double flat, double claw) {}

	static void submitPair(PoseStack pose, SubmitNodeCollector collector, Identifier texture, Atlas atlas,
			Spec spec, Moment now, @Nullable Limbs limbs, boolean endSky, int light) {
		Wing[] pair = {wing(spec, now, limbs, 1.0), wing(spec, now, limbs, -1.0)};
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (stack, buf) -> {
			for (Wing wing : pair) {
				drawBones(buf, stack, atlas, spec.fold(), wing, light);
				for (SpinePlate plate : wing.plates) drawPlate(buf, stack, atlas, plate, wing.bones.shoulder().x > 0.0, light);
				if (wing.skin != null) drawSkin(buf, stack, atlas, wing.skin, light);
			}
			drawRidge(buf, stack, atlas, spec, pair[0].flat, light);
		});
		if (endSky && !now.low && pair[0].skin != null) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), (stack, buf) -> {
				for (Wing wing : pair) WingRig.panes(wing.skin, PORTAL_OFFSET, 0.35, at -> posVert(buf, stack, at));
			});
		}
	}

	private static Wing wing(Spec spec, Moment now, @Nullable Limbs limbs, double side) {
		WingRig.Shape shape = spec.shape();
		double phase = now.low ? 0.0 : now.age * 0.24, open = now.open;
		if (now.push && open < 1.0F) {
			if (open < SWALLOW) {
				double left = 1.0 - smooth(open / SWALLOW);
				WingRig.Joints home = rest(spec, limbs, side, now.cast), bones = home.map(p -> GATE.lerp(p, left));
				return new Wing(bones, null, plates(spec, limbs, side, home, bones, left), shape.thick() * left, left, 0.4 * left);
			}
			double out = 1.0 - Mth.square((1.0 - open) / (1.0 - SWALLOW));
			double power = now.low ? 0.0 : out;
			WingRig.Joints bones = WingRig.fly(shape, side, power, phase, now.cast).map(p -> WingRig.through(p, GATE, out));
			return new Wing(bones, WingRig.stretch(shape, bones, power, phase, out, !now.low), List.of(), shape.thick() * (0.25 + 0.75 * out), 0.0, out);
		}
		// The bones lead the way out and the skin follows. Coming home the skin is gone before they settle.
		double ease = smooth(open / 0.9), reach = reach(open);
		double power = now.low ? 0.0 : ease;
		WingRig.Joints home = ease < 1.0 ? rest(spec, limbs, side, now.cast) : null;
		WingRig.Joints bones = open <= 0.0 && home != null ? home : WingRig.fly(shape, side, power, phase, now.cast);
		if (open > 0.0 && home != null) bones = home.towards(bones, ease);
		// The plates run back into their spines as those lift away.
		double broad = 1.0 - smooth(ease / 0.35);
		WingRig.Sheet skin = null;
		if (reach > 0.01) {
			double hand = Math.max(0.0, (reach - 0.3) / 0.7);
			skin = WingRig.stretch(shape, bones.drained(GATE, hand, smooth(reach / 0.3)), power, phase, hand, !now.low);
		}
		return new Wing(bones, skin, home == null ? List.of() : plates(spec, limbs, side, home, bones, broad), shape.thick(), 1.0 - ease, 0.4 + 0.6 * ease);
	}

	/** The bones folded on the body. A swing makes them bristle a little. */
	private static WingRig.Joints rest(Spec spec, @Nullable Limbs limbs, double side, float cast) {
		WingRig.Shape shape = spec.shape();
		Fold fold = spec.fold();
		double lift = 0.5 * cast;
		Vec3 wrist = lifted(mirror(fold.wrist(), side), lift);
		Vec3[][] fingers = new Vec3[fold.fingers().length][];
		for (int i = 0; i < fingers.length; i++) {
			Lie lie = fold.fingers()[i];
			Matrix4f under = limbs == null ? null : limbs.under(lie.on, side > 0.0);
			Vec3[] by = new Vec3[lie.by.length];
			for (int k = 0; k < by.length; k++) by[k] = lifted(seen(mirror(lie.by[k], side), under), lift);
			fingers[i] = WingRig.laid(wrist, by);
		}
		return new WingRig.Joints(shape.spine(), mirror(shape.shoulder(), side), mirror(shape.hip(), side), lifted(mirror(fold.elbow(), side), lift), wrist, fingers);
	}

	/** The armour the spines have broadened into ({@code broad}, 0-1), carried along with them from where they rest to where they are. */
	private static List<SpinePlate> plates(Spec spec, @Nullable Limbs limbs, double side, WingRig.Joints home, WingRig.Joints bones, double broad) {
		List<SpinePlate> plates = new ArrayList<>();
		if (broad <= 0.0) return plates;
		Lie[] fingers = spec.fold().fingers();
		for (int i = 0; i < fingers.length; i++) {
			SpinePlate plate = fingers[i].plate;
			if (plate == null) continue;
			Matrix4f on = limbs == null ? null : limbs.under(fingers[i].on, side > 0.0);
			int rows = plate.over().length;
			Vec3[][] over = new Vec3[rows][], under = new Vec3[rows][];
			for (int row = 0; row < rows; row++) {
				double along = Mth.lerp(row / (rows - 1.0), plate.from(), 1.0);
				Vec3 was = WingRig.along(home.fingers()[i], along), is = WingRig.along(bones.fingers()[i], along);
				over[row] = carried(plate.over()[row], side, on, was, is, broad);
				under[row] = carried(plate.under()[row], side, on, was, is, broad);
			}
			plates.add(new SpinePlate(plate.from(), bones.fingers()[i], over, under));
		}
		return plates;
	}

	private static Vec3[] carried(Vec3[] row, double side, @Nullable Matrix4f on, Vec3 was, Vec3 is, double broad) {
		Vec3[] moved = new Vec3[row.length];
		for (int k = 0; k < row.length; k++) moved[k] = is.add(seen(mirror(row[k], side), on).subtract(was).scale(broad));
		return moved;
	}

	private static Vec3 seen(Vec3 p, @Nullable Matrix4f under) {
		if (under == null) return p;
		Vector3f v = under.transformPosition(new Vector3f((float) p.x / 16.0F, (float) p.y / 16.0F, (float) p.z / 16.0F));
		return new Vec3(v.x * 16.0, v.y * 16.0, v.z * 16.0);
	}

	private static Vec3 lifted(Vec3 p, double lift) {
		return lift <= 0.0 ? p : p.add(outward(p).scale(lift));
	}

	/** The gate between the shoulders that the skin pours out of and back into. It never closes, and swells as the wings pass. */
	static void submitGate(PoseStack pose, SubmitNodeCollector collector, Identifier texture, Atlas atlas, Moment now, boolean endSky, int light) {
		double swell = GATE_RADIUS * (1.0 + (now.push ? 0.8 * Math.sin(Math.PI * smooth(now.open)) : 0.35 * Math.sin(Math.PI * reach(now.open))));
		// (one spike on for each beat of the wings)
		double turn = now.low ? 0.0 : now.age * 0.04;
		Vec3[] inner = ring(GATE, swell, turn);
		Vec3[] outer = ring(GATE.add(0.0, 0.0, -0.15), swell * 1.12, turn);
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (stack, buf) -> {
			for (int i = 0; i < GATE_SIDES; i++) {
				Vec3 a = outer[i], b = outer[(i + 1) % GATE_SIDES];
				strut(buf, stack, atlas, a, b, 0.5, 0.5, 0.45, 0.45, new Vec3(0.0, 0.0, 1.0), 1, light);
				if (i % 2 == 0) spur(buf, stack, atlas, a, a.subtract(GATE).add(0.0, 0.0, 0.8), 1.5, 0.42, light);
			}
			if (!endSky || now.low) paintGate(buf, stack, atlas, inner, light);
		});
		if (endSky && !now.low) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), (stack, buf) -> {
				for (int i = 0; i < GATE_SIDES; i += 2) {
					posVert(buf, stack, GATE);
					posVert(buf, stack, inner[i]);
					posVert(buf, stack, inner[i + 1]);
					posVert(buf, stack, inner[(i + 2) % GATE_SIDES]);
					posVert(buf, stack, inner[(i + 2) % GATE_SIDES]);
					posVert(buf, stack, inner[i + 1]);
					posVert(buf, stack, inner[i]);
					posVert(buf, stack, GATE);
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
	private static void paintGate(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, Vec3[] ring, int light) {
		for (int i = 0; i < GATE_SIDES; i++) {
			double a = Math.PI * 2.0 * i / GATE_SIDES, b = Math.PI * 2.0 * (i + 1) / GATE_SIDES;
			memTri(buf, pose, atlas, GATE, 0.46F, 0.5F,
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

	private static Vec3 mirror(Vec3 p, double side) {
		return new Vec3(p.x * side, p.y, p.z);
	}

	/** Round and tapered in flight. Folded, the same bones broaden and flatten into plates against the body, bright at their claws. */
	private static void drawBones(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, Fold fold, Wing wing, int light) {
		double flat = wing.flat;
		WingRig.bones(wing.bones, wing.thick, wing.claw, (from, to, a, b, kind, finger, joint) -> {
			if (kind == WingRig.Bone.CLAW) {
				strut(buf, pose, atlas, from, to, a, b, 2, light);
				return;
			}
			double wa = fold.width(), wb = wa;
			if (finger >= 0) {
				double width = fold.fingers()[finger].width;
				wa = width * plate(joint);
				wb = width * plate(joint + 1);
			}
			int band = kind == WingRig.Bone.ARM ? 0 : flat > 0.6 && joint >= (finger >= 0 && fold.fingers()[finger].plate != null ? 6 : 5) ? 2 : 1;
			strut(buf, pose, atlas, from, to, Mth.lerp(flat, a, wa), Mth.lerp(flat, b, wb), Mth.lerp(flat, a, PLATE), Mth.lerp(flat, b, PLATE),
				new Vec3(0.0, 1.0, 0.0).lerp(outward(from.add(to).scale(0.5)), flat), band, light);
		});
	}

	/** A plate's face, and the rim all round it. Its back lies against the body. */
	private static void drawPlate(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, SpinePlate plate, boolean left, int light) {
		Vec3[][] over = plate.over(), under = plate.under();
		int rows = over.length - 1, across = over[0].length - 1;
		for (int i = 0; i < rows; i++) {
			float u0 = i / (float) rows, u1 = (i + 1) / (float) rows;
			for (int k = 0; k < across; k++) {
				float v0 = plate.painted(k), v1 = plate.painted(k + 1);
				plateQuad(buf, pose, atlas, left, over[i][k], over[i + 1][k], over[i + 1][k + 1], over[i][k + 1], u0, v0, u1, v1, light);
			}
			plateQuad(buf, pose, atlas, left, under[i][0], under[i + 1][0], over[i + 1][0], over[i][0], u0, 0.0F, u1, 0.0F, light);
			plateQuad(buf, pose, atlas, left, over[i][across], over[i + 1][across], under[i + 1][across], under[i][across], u0, 1.0F, u1, 1.0F, light);
		}
		for (int k = 0; k < across; k++) {
			float v0 = plate.painted(k), v1 = plate.painted(k + 1);
			plateQuad(buf, pose, atlas, left, under[0][k], over[0][k], over[0][k + 1], under[0][k + 1], 0.0F, v0, 0.0F, v1, light);
			plateQuad(buf, pose, atlas, left, over[rows][k], under[rows][k], under[rows][k + 1], over[rows][k + 1], 1.0F, v0, 1.0F, v1, light);
		}
	}

	/** From a to b along the plate and on to c and d across it, turned over on the right side so it still faces out. */
	private static void plateQuad(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, boolean left, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
			float u0, float v0, float u1, float v1, int light) {
		Vec3 n = c.subtract(a).cross(d.subtract(b));
		if (n.lengthSqr() < 1.0E-9) return;
		n = left ? n.normalize() : n.normalize().reverse();
		float ua = (PLATE_U + 0.5F + u0 * (PLATE_W - 1.0F)) / atlas.w(), ub = (PLATE_U + 0.5F + u1 * (PLATE_W - 1.0F)) / atlas.w();
		float va = (PLATE_V + 0.5F + v0 * (PLATE_H - 1.0F)) / atlas.h(), vb = (PLATE_V + 0.5F + v1 * (PLATE_H - 1.0F)) / atlas.h();
		vert(buf, pose, a, ua, va, n, 255, light);
		vert(buf, pose, left ? b : d, left ? ub : ua, left ? va : vb, n, 255, light);
		vert(buf, pose, c, ub, vb, n, 255, light);
		vert(buf, pose, left ? d : b, left ? ua : ub, left ? vb : va, n, 255, light);
	}

	/** How wide a folded finger is at its joints, of its widest. */
	private static double plate(int joint) {
		return joint == 0 ? 0.7 : joint <= 4 ? 1.0 : joint == 5 ? 0.9 : joint == 6 ? 0.65 : 0.25;
	}

	/** A short ridge down the middle of the back, shared by the pair and gone in flight. */
	private static void drawRidge(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, Spec spec, double flat, int light) {
		Fold fold = spec.fold();
		double z = spec.shape().hip().z;
		for (double y : fold.ridge()) {
			spur(buf, pose, atlas, new Vec3(0.0, y, z), new Vec3(0.0, -0.55, 1.0), (fold.depth() - z + 2.2) * flat, 0.7, light);
		}
	}

	/** Away from the body's middle, for laying a bone flat on it. */
	private static Vec3 outward(Vec3 p) {
		Vec3 out = new Vec3(p.x, Math.min(0.0, p.y) * 2.5, p.z);
		return out.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : out.normalize();
	}

	private record Corner(Vec3 at, float u, float v, Vec3 normal, int shade) {}

	/** Both faces of the painted membrane: bright where it meets the bones, its free edge on the sheet's shimmering rim. */
	private static void drawSkin(VertexConsumer buf, PoseStack.Pose pose, Atlas atlas, WingRig.Sheet sheet, int light) {
		int bays = sheet.points().length - 1;
		Corner[] quad = new Corner[4];
		int[] n = {0};
		WingRig.skin(sheet, (at, bay, across, down, normal, shade) -> {
			float u, v;
			if (bay < bays) {
				u = Mth.lerp(down, 0.62F, 0.96F - 0.16F * (bay + across));
				v = 0.10F + 0.9F * down;
			} else {
				u = Mth.lerp(across, 0.04F, Mth.lerp(down, 0.62F, 0.96F - 0.16F * bays));
				v = 0.06F + 0.94F * down;
			}
			quad[n[0]++] = new Corner(at, (0.5F + u * (atlas.memW() - 1.0F)) / atlas.w(), (0.5F + v * (atlas.memH() - 1.0F)) / atlas.h(), normal, (int) (255.0F * shade));
			if (n[0] < 4) return;
			n[0] = 0;
			for (Corner c : quad) vert(buf, pose, c.at, c.u, c.v, c.normal, c.shade, light);
			for (int i = 3; i >= 0; i--) vert(buf, pose, quad[i].at, quad[i].u, quad[i].v, quad[i].normal.reverse(), quad[i].shade, light);
		});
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
