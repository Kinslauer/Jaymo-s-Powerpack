package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.RagdollRig;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.CamelRenderState;
import net.minecraft.client.renderer.entity.state.CowRenderState;
import net.minecraft.client.renderer.entity.state.GoatRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.LlamaRenderState;
import net.minecraft.client.renderer.entity.state.MushroomCowRenderState;
import net.minecraft.client.renderer.entity.state.SheepRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A body on four legs getting up off its side ({@link RisePose}), one frame of it: from just how it lay it lifts its head,
 * rocks, draws its legs in under it and rolls up over them, then heaves up one end at a time. Cattle and their like bring
 * their hind end up first, anything else its front. A foot that has come down stays where it is until the body stands on it.
 * <p>
 * Worked out from the model's own legs and trunk, whatever its build. Lengths are model pixels, seen from the way the rise
 * faces: the feet on y = 0, +x its right, y up, -z ahead. A model's own space has x and y the other way.
 */
final class BeastRise {
	private static final float ORIGIN = BalanceDraw.ORIGIN;
	/** Shares of the rise; how far over on its side it is (1 lying, 0 upright): a rock back, sinking again, the roll up, a little past it. */
	private static final float[] ROLL_KEYS = {0.00F, 0.11F, 0.20F, 0.50F, 0.60F, 0.70F}, ROLL = {1.0F, 0.88F, 0.95F, 0.14F, -0.05F, 0.0F};
	/** How far its knees are straightened (0 crouched, 1 stood) at the end that comes up first, and at the other. */
	private static final float[] FIRST_KEYS = {0.50F, 0.61F, 0.76F, 0.86F, 0.95F}, FIRST = {0.0F, 0.18F, 0.74F, 0.95F, 1.0F};
	private static final float[] LAST_KEYS = {0.58F, 0.70F, 0.86F, 0.94F, 1.00F}, LAST = {0.0F, 0.20F, 0.76F, 0.95F, 1.0F};
	/** When the legs have been folded up under it, and when each foot goes to its spot and is down: the two it lay on, and the two above those. */
	private static final float FOLDED = 0.36F;
	private static final float[] GOES = {0.30F, 0.34F}, DOWN = {0.60F, 0.63F};
	/** All its feet are down by here: where and which way it lay no longer matters. */
	static final float STANDS = 0.64F;
	/** How far off the ground it's held while it gathers itself, so that it doesn't drag (pixels). */
	private static final float CLEAR = 1.3F;
	/** How high the hips are crouched, a share of the leg, and how much higher on a leg as thick as it's long: there is less room for a knee. */
	private static final float CROUCH = 0.50F, STUBBY = 0.60F;
	/** A foot is never raised (a share of its leg) further than this to keep the leg out of the ground. */
	private static final float RAISES = 0.55F;
	/** Before the body is up over them the feet are kept this share of the crouched leg from their joints, out to the side. */
	private static final float NEAR = 0.50F;
	/** How far apart (of their own width) the feet of a pair come in under it. */
	private static final float APART = 1.35F;
	/** Nor is its belly ever crouched nearer the ground than this (pixels). */
	private static final float BELLY = 4.0F;
	/** How far a knee opens in a tick while its foot isn't down (radians). */
	private static final float OPENS = 0.1F;
	/** A leg is never folded shorter than this share of it. */
	private static final float SHORTEST = 0.38F;
	/** From here the model's own animation takes the legs back. */
	private static final float HAND_BACK = 0.92F;
	/** How far the head is raised while it lies, turned level ahead of the body, and dips and rises as it heaves (radians). */
	private static final float RAISE = 0.5F, LEVEL = 0.5F;
	private static final float[] NOD_KEYS = {0.00F, 0.15F, 0.48F, 0.62F, 0.82F, 1.00F}, NOD = {0.0F, -0.12F, -0.18F, 0.28F, -0.12F, 0.0F};
	/** How much of that a head makes, and a head with its neck. */
	private static final float[] NODS = {0.6F, 0.35F};
	private static final String[] HEADS = {"head", "head_parts", "neck"};

	/** What a rise needs of a model, by its root: its legs' joints and lengths, and the boxes of its legs, trunk and head. */
	private record Build(Object sprawl, float[][] joints, float[] lengths, float[][][] legs, float[][] trunk, float[][] head, @Nullable String headName, Vector3f headWay,
		float mid, float spine, float leg, float thick, float wide, float belly, float nods) {
	}

	private static final Map<ModelPart, Build> BUILDS = new WeakHashMap<>();
	private static final Build NONE = new Build(null, new float[0][], new float[0], new float[0][][], new float[0][], new float[0][], null, new Vector3f(), 0, 0, 0, 0, 0, 0, 0);

	/** The trunk's move off the stood pose (blocks), each leg's turn and fold, and what is laid over the head's own turn. */
	final Matrix4f body = new Matrix4f();
	private final Matrix4f lay = new Matrix4f();
	private final Build build;
	private final float pixel;
	final Quaternionf[] legs = new Quaternionf[4];
	final float[] folds = new float[4];
	final Quaternionf head = new Quaternionf();
	/** How much of the legs is the rise's. */
	final float mine;

	private BeastRise(Build build, float pixel, float mine) {
		this.build = build;
		this.pixel = pixel;
		this.mine = mine;
	}

	/**
	 * The way it faces this frame (a Minecraft yaw): the way its head pointed as it lay, which isn't always the way the rise was
	 * told (a body tipped up steeply), turning to its own while its feet are still off the ground.
	 */
	static float yaw(RisePose.Frame frame) {
		float from = frame.rise().yaw();
		if (frame.lay() != null) {
			// (its model faces along its own -z, turned half round: see RisePose#seen)
			Vector3f way = frame.lay().body.transformDirection(new Vector3f(0.0F, 0.0F, 1.0F));
			if (way.x * way.x + way.z * way.z > 0.01F) {
				from = (float) Math.atan2(-way.x, way.z) * Mth.RAD_TO_DEG;
			}
		}
		float t = frame.age() / frame.rise().ticks();
		return from + Mth.wrapDegrees(frame.bodyRot() - from) * RisePose.smooth((t - 0.08F) / 0.48F);
	}

	/** This frame of the rise on the model under {@code root}, {@code pixel} a pixel of it (blocks); null if it doesn't stand on four legs of its own. */
	static @Nullable BeastRise of(ModelPart root, RisePose.Frame frame, float pixel, boolean hindFirst) {
		Build build = BUILDS.computeIfAbsent(root, BeastRise::build);
		if (build.lengths.length == 0 || !(pixel > 0.0F)) {
			return null;
		}
		float t = Mth.clamp(frame.age() / frame.rise().ticks(), 0.0F, 1.0F);
		float side = frame.rise().faceUp() ? 1.0F : -1.0F, lies = frame.lies();
		if (frame.steady() != null) {
			// (the side that's up as it's drawn: on its belly its physics can't tell, and told otherwise it would roll right round)
			side = frame.steady().side(frame.rise().start(), frame.lay() == null ? 0.0F
				: frame.lay().body.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).y * -1.0F, side);
		}
		BeastRise out = new BeastRise(build, pixel, 1.0F - RisePose.smooth((t - HAND_BACK) / (1.0F - HAND_BACK)));
		Vector3f pivot = new Vector3f(0.0F, build.leg, build.mid);

		// how it lay, and its own first pose: on its side, its middle over the spot it gets up on
		Quaternionf side0 = new Quaternionf().rotationZ(side * Mth.HALF_PI), lay = new Quaternionf(side0);
		float high = (frame.height() / pixel * 0.5F - build.leg);
		Vector3f layAt = new Vector3f(side * Math.max(0.0F, high), 0.0F, build.mid);
		layAt.y = -lowest(build.trunk, side0, layAt, pivot);
		RagdollPose limp = frame.lay() != null && frame.lay().shape == RagdollRig.Shape.QUADRUPED ? frame.lay() : null;
		if (limp != null) {
			limp.settle(root);
			Matrix4f seen = RisePose.seen(frame);
			seen.getNormalizedRotation(lay);
			out.lay.set(seen);
			seen.transformPosition(new Vector3f(pivot).mul(pixel), layAt).div(pixel);
		}

		// the trunk
		float crouch = Math.min(0.92F, Math.max(CROUCH + STUBBY * build.thick / build.leg, 1.0F - (build.belly - BELLY) / build.leg));
		float bent = (float) Math.acos(crouch);
		float first = Mth.cos(bent * (1.0F - RisePose.curve(FIRST_KEYS, FIRST, t))), last = Mth.cos(bent * (1.0F - RisePose.curve(LAST_KEYS, LAST, t)));
		float front = build.leg * (hindFirst ? last : first), hind = build.leg * (hindFirst ? first : last);
		float pitch = (float) Math.asin(Mth.clamp((front - hind) / build.spine, -0.7F, 0.7F));
		Quaternionf turn = new Quaternionf().rotationZ(side * Mth.HALF_PI * RisePose.curve(ROLL_KEYS, ROLL, t)).rotateX(pitch);
		turn = RisePose.out(turn, side0, lay, lies);
		float over = RisePose.smooth((t - 0.14F) / 0.36F), clear = CLEAR * RisePose.smooth((t - 0.04F) / 0.14F);
		Vector3f at = new Vector3f(layAt.x * (1.0F - over), 0.0F, Mth.lerp(over, layAt.z, build.mid));
		// it lies on the ground until its legs have it
		float ground = -lowest(build.trunk, turn, at, pivot), laid = lowest(build.trunk, lay, layAt, pivot);
		float carried = (front + hind) * 0.5F * RisePose.smooth((t - 0.20F) / 0.24F);
		at.y = Math.max(ground + laid * lies + clear, carried);
		out.body.translation(at.x * pixel, at.y * pixel, at.z * pixel).rotate(turn).translate(-pivot.x * pixel, -pivot.y * pixel, -pivot.z * pixel);

		// the legs: each foot from where it lay to the spot it stands on
		Vector3f joint = new Vector3f(), foot = new Vector3f(), down = new Vector3f(), aim = new Vector3f();
		float other = 0.0F;
		for (int k = 0; k < 4; k++) {
			// (of each pair the one it lay on first)
			int i = side > 0.0F ? k ^ 1 : k, n = k & 1;
			float in = RisePose.smooth((t - GOES[n]) / (DOWN[n] - GOES[n])), length = build.lengths[i], drawn = RisePose.smooth((t - 0.14F) / (FOLDED - 0.14F));
			joint.set(build.joints[i][0], build.joints[i][1], build.joints[i][2]).sub(pivot);
			turn.transform(joint).add(at);
			Quaternionf lain = limp != null ? limp.turn(i + 1) : new Quaternionf().rotationX((i < 2 ? -1.0F : 1.0F) * (i % 2 == 0 ? 0.55F : 0.45F));
			lain.transform(aim.set(0.0F, 1.0F, 0.0F));
			// what of its turn is about its own length, which the reach below doesn't know: it goes out with the way it lay
			Quaternionf twist = reach(aim, length, length, i < 2, new float[1]).conjugate().mul(lain);
			// folded up under the trunk, then from there to its spot
			new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, aim.x, aim.y, aim.z).slerp(new Quaternionf(), drawn).transform(aim.set(0.0F, length * Mth.cos(bent * drawn), 0.0F));
			turn.transform(foot.set(-aim.x, -aim.y, aim.z)).add(joint);
			foot.lerp(down.set(build.joints[i][0], 0.0F, build.joints[i][2]), in);
			float floor = clear * (1.0F - RisePose.smooth((in - 0.9F) / 0.1F));
			if (lies > 0.0F) {
				floor += Math.min(0.0F, lowest(build.legs[i], length * 0.5F, lain, 0.0F, build.joints[i], lay, layAt, pivot)) * lies;
			}
			// one that's down isn't raised off its foot's edge any more: folding it for that leans its shin further, and it would stay so until the body pulled it straight all at once
			float stood = RisePose.smooth((t - DOWN[n] + 0.20F) / 0.24F);
			Quaternionf legs = null;
			float[] fold = new float[1];
			// no nearer its joint than it can be folded: out to the side its belly is on, as it lay, and in under it as it comes up
			float near = crouch * length * NEAR, drop = joint.y - floor - build.thick * 0.4F, off = near * near - drop * drop;
			float wide = 1.0F - RisePose.smooth((t - 0.30F) / (DOWN[n] - 0.30F));
			float aside = side * Math.max(side * (foot.x - joint.x), Math.max(near * wide, off > 0.0F ? Mth.sqrt(off) : 0.0F));
			if (n == 1) {
				// the other one stays outside it
				aside = side * Math.max(side * aside, side * (other - joint.x) + build.wide * APART);
			}
			other = joint.x + aside;
			foot.x = Mth.lerp(lies, other, foot.x);
			float path = foot.y;
			for (int j = 0; j < 8; j++) {
				turn.transformInverse(aim.set(foot).sub(joint));
				float chord = Mth.clamp(aim.length(), SHORTEST * length, length);
				aim.set(-aim.x, -aim.y, aim.z).normalize();
				legs = reach(aim, chord, length, i < 2, fold).mul(new Quaternionf().slerp(twist, lies));
				// a shin that leans stands on the edge of its foot, about so (just so, a straight leg would be taken for a bent one)
				legs.transform(aim.set(0.0F, 1.0F, 0.0F).rotateX(fold[0]));
				float up = turn.transform(aim.set(-aim.x, -aim.y, aim.z)).y, edge = 1.0F - up * up;
				float low = foot.y - lowest(build.legs[i], length * 0.5F, legs, fold[0], build.joints[i], turn, at, pivot);
				float stands = floor + Mth.lerp(RisePose.smooth(edge / 0.3F) * (1.0F - stood), build.thick * 0.5F * edge, low);
				foot.y = Mth.clamp(stands, path, path + RAISES * length);
			}
			if (frame.steady() != null) {
				// a knee doesn't snap: one that should catches up in a few ticks, its foot a little off its spot meanwhile
				// (nor does it open on the way to its spot, to be folded again there)
				float bends = frame.steady().fold(i, fold[0], Mth.lerp(RisePose.smooth((t - DOWN[n]) / 0.06F), OPENS, 1.0F), frame.now());
				legs.rotateX((fold[0] - bends) * 0.5F);
				fold[0] = bends;
				frame.steady().stands[i].to(legs, new Quaternionf(legs), frame.now());
			}
			out.legs[i] = legs;
			out.folds[i] = fold[0];
		}

		// the head, first up and level ahead of the body, and not through the ground
		float lying = Mth.clamp(RisePose.curve(ROLL_KEYS, ROLL, t), 0.0F, 1.0F) * RisePose.smooth(t / 0.16F) * build.nods;
		out.head.rotationY(side * RAISE * lying).rotateZ(-side * LEVEL * lying).rotateX(RisePose.curve(NOD_KEYS, NOD, t) * build.nods);
		return out;
	}

	/**
	 * The turn of a leg (and its fold, into {@code fold}) that puts its foot {@code chord} from its joint along {@code way} (the
	 * model's space): a front knee goes ahead, a hock back.
	 */
	private static Quaternionf reach(Vector3f way, float chord, float length, boolean front, float[] fold) {
		float bend = (front ? 2.0F : -2.0F) * (float) Math.acos(Mth.clamp(chord / length, 0.0F, 1.0F));
		fold[0] = bend;
		return new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, way.x, way.y, way.z).rotateX(-bend * 0.5F);
	}

	/** Lays the rise over a model that has just animated. */
	void apply(ModelPart root, RisePose.Frame frame) {
		for (int i = 0; i < 4; i++) {
			if (!root.hasChild(BeastDraw.LEGS[i])) {
				continue;
			}
			ModelPart leg = root.getChild(BeastDraw.LEGS[i]);
			PartPose rest = leg.getInitialPose();
			leg.x = Mth.lerp(this.mine, leg.x, rest.x());
			leg.y = Mth.lerp(this.mine, leg.y, rest.y());
			leg.z = Mth.lerp(this.mine, leg.z, rest.z());
			BalanceDraw.turn(leg, BalanceDraw.turn(leg).slerp(this.legs[i], this.mine));
		}
		RagdollPose lay = frame.lay();
		Map<ModelPart, Quaternionf> hung = lay == null ? Map.of() : lay.hung(root);
		if (this.build.headName != null) {
			ModelPart part = root.getChild(this.build.headName);
			Quaternionf turn = new Quaternionf(this.head).mul(BalanceDraw.turn(part));
			Quaternionf was = BalanceDraw.turn(part), lain = lay == null ? null : this.build.headName.equals("head") && lay.shape == RagdollRig.Shape.QUADRUPED ? lay.turn(0) : hung.getOrDefault(part, was);
			float floor = 0.0F;
			if (lain != null) {
				turn.slerp(lain, frame.lies());
				floor = Math.min(0.0F, low(part, lain, this.lay)) * frame.lies();
			}
			turn = raise(part, turn, floor);
			if (this.build.sprawl != null && frame.steady() != null) {
				SteadyLimbs.Seen seen = frame.steady().rises;
				if (seen.drawn(frame.now())) {
					turn = seen.last();
				} else {
					// out of the trunk and off the ground
					Matrix4f world = new Matrix4f(this.body).scale(this.pixel).translate(0.0F, ORIGIN, 0.0F).scale(-1.0F, -1.0F, 1.0F);
					Quaternionf right = Sprawl.loose(new LooseParts.Lies(this.build.sprawl, null, this.pixel, new RagdollPose.Floor(floor * this.pixel, 0.0F, 0.0F), 1.0F, false),
						"rise", part, new ModelPart[] {root}, new Vector3f(part.x, part.y, part.z), seen.from(turn, frame.now()), world);
					float mine = 1.0F - RisePose.smooth((frame.age() / frame.rise().ticks() - 0.64F) / 0.24F);
					turn = seen.to(new Quaternionf(turn).slerp(right, mine), turn, frame.now());
				}
			}
			BalanceDraw.turn(part, turn);
		}
		for (Map.Entry<ModelPart, Quaternionf> e : hung.entrySet()) {
			if (this.build.headName == null || e.getKey() != root.getChild(this.build.headName)) {
				BalanceDraw.turn(e.getKey(), BalanceDraw.turn(e.getKey()).slerp(e.getValue(), frame.lies()));
			}
		}
	}

	/** How low the head, {@code part} turned by {@code turn}, reaches on a trunk moved by {@code body} (pixels). */
	private float low(ModelPart part, Quaternionf turn, Matrix4f body) {
		float low = Float.MAX_VALUE;
		Vector3f v = new Vector3f();
		for (float[] b : this.build.head) {
			for (int c = 0; c < 8; c++) {
				turn.transform(v.set((c & 1) == 0 ? b[0] : b[3], (c & 2) == 0 ? b[1] : b[4], (c & 4) == 0 ? b[2] : b[5])).add(part.x, part.y, part.z);
				low = Math.min(low, body.transformPosition(v.set(-v.x, ORIGIN - v.y, v.z).mul(this.pixel)).y / this.pixel);
			}
		}
		return low;
	}

	/** The head's {@code turn}, raised until none of it is under {@code floor}. */
	private Quaternionf raise(ModelPart part, Quaternionf turn, float floor) {
		Vector3f up = this.body.getNormalizedRotation(new Quaternionf()).transformInverse(new Vector3f(0.0F, 1.0F, 0.0F)).mul(-1.0F, -1.0F, 1.0F);
		Vector3f axis = turn.transform(new Vector3f(this.build.headWay)).cross(up);
		float level = axis.length(), angle = 0.0F;
		if (level < 0.05F) {
			return turn;
		}
		axis.div(level);
		Quaternionf out = new Quaternionf(turn);
		for (int k = 0; k < 8; k++) {
			float deep = floor - low(part, out, this.body);
			if (k == 0 && deep <= 0.0F || Math.abs(deep) < 0.02F) {
				break;
			}
			angle = Mth.clamp(angle + deep / HEAD_LONG, 0.0F, HEAD_MOST * level);
			out.rotationAxis(angle, axis).mul(turn);
		}
		return out;
	}

	/** About how far a head reaches from its joint (pixels), and the furthest it's raised (radians). */
	private static final float HEAD_LONG = 10.0F, HEAD_MOST = 1.2F;

	/** Cattle and their like get up hind end first. */
	static boolean hindFirst(LivingEntityRenderState state) {
		return state instanceof CowRenderState || state instanceof MushroomCowRenderState || state instanceof SheepRenderState || state instanceof GoatRenderState
			|| state instanceof LlamaRenderState || state instanceof CamelRenderState;
	}

	/** Right before it's drawn: its knees and hocks. */
	void fold(ModelPart root) {
		for (int i = 0; i < 4; i++) {
			if (root.hasChild(BeastDraw.LEGS[i])) {
				ModelPart leg = root.getChild(BeastDraw.LEGS[i]);
				BeastDraw.bend(leg, this.folds[i] * this.mine, (24.0F - leg.getInitialPose().y()) * 0.5F, i);
			}
		}
	}

	// ===== the model's build ==============================================================================================

	private static Build build(ModelPart root) {
		float[][] joints = new float[4][];
		float[] lengths = new float[4];
		float[][][] legs = new float[4][][];
		float leg = 0.0F, mid = 0.0F, thick = 0.0F, wide = 0.0F;
		for (int i = 0; i < 4; i++) {
			if (!root.hasChild(BeastDraw.LEGS[i])) {
				return NONE;
			}
			ModelPart part = root.getChild(BeastDraw.LEGS[i]);
			PartPose rest = part.getInitialPose();
			legs[i] = boxes(part, false);
			float end = -Float.MAX_VALUE, near = Float.MAX_VALUE, far = -Float.MAX_VALUE;
			for (float[] b : legs[i]) {
				end = Math.max(end, b[4]);
				near = Math.min(near, b[2]);
				far = Math.max(far, b[5]);
			}
			lengths[i] = ORIGIN - rest.y();
			// one that lies flat, or doesn't reach the ground it stands on, isn't a leg to get up on (a turtle's)
			if (legs[i].length == 0 || Math.abs(rest.y() + end - 24.0F) > 1.0F || lengths[i] < 3.0F || rest.xRot() != 0.0F || rest.yRot() != 0.0F || rest.zRot() != 0.0F) {
				return NONE;
			}
			joints[i] = new float[] {-rest.x(), lengths[i], rest.z()};
			leg += lengths[i] * 0.25F;
			mid += rest.z() * 0.25F;
			thick += (far - near) * 0.25F;
			wide += (legs[i][0][3] - legs[i][0][0]) * 0.25F;
		}
		float spine = (joints[2][2] + joints[3][2] - joints[0][2] - joints[1][2]) * 0.5F;
		if (spine < 2.0F || !(joints[0][0] > joints[1][0]) || !(joints[2][0] > joints[3][0])) {
			return NONE;
		}
		List<float[]> trunk = new ArrayList<>();
		float[][] head = new float[0][];
		String headName = null;
		int headAt = 0;
		for (String name : HEADS) {
			if (root.hasChild(name)) {
				headName = name;
				headAt = name.equals("head") ? 0 : 1;
				head = boxes(root.getChild(name), false);
				break;
			}
		}
		Vector3f way = new Vector3f();
		for (float[] b : head) {
			way.add(b[0] + b[3], b[1] + b[4], b[2] + b[5]);
		}
		way.normalize();
		for (String name : TRUNKS) {
			if (root.hasChild(name)) {
				trunk.addAll(List.of(boxes(root.getChild(name), true)));
			}
		}
		Object sprawl = trunk.isEmpty() ? null : Sprawl.shape(root, "head".equals(headName) ? headName : null, TRUNKS);
		float belly = Float.MAX_VALUE;
		for (float[] b : trunk) {
			belly = Math.min(belly, ORIGIN - b[4]);
		}
		for (int i = 0; i < 4 && !trunk.isEmpty(); i++) {
			// (the tops of its legs can be further out than its sides)
			for (float[] b : legs[i]) {
				trunk.add(new float[] {b[0] - joints[i][0], ORIGIN - lengths[i], b[2] + joints[i][2], b[3] - joints[i][0], ORIGIN - lengths[i] + 1.0F, b[5] + joints[i][2]});
			}
		}
		return trunk.isEmpty() ? NONE : new Build(sprawl, joints, lengths, legs, trunk.toArray(new float[0][]), head, headName, way, mid, spine, leg, thick, wide, belly, NODS[headAt]);
	}

	/** The parts that a body lies on. */
	private static final String[] TRUNKS = {"body", "upper_body"};

	/** A part's own boxes, eight corners each (model pixels, x y z): from its joint, or, {@code placed}, from the model's origin. */
	static float[][] boxes(ModelPart part, boolean placed) {
		PartPose kept = part.storePose();
		float sx = part.xScale, sy = part.yScale, sz = part.zScale;
		if (placed) {
			part.resetPose();
		} else {
			part.setPos(0.0F, 0.0F, 0.0F);
			part.setRotation(0.0F, 0.0F, 0.0F);
			part.xScale = part.yScale = part.zScale = 1.0F;
		}
		List<float[]> found = new ArrayList<>();
		Vector3f v = new Vector3f();
		part.visit(new PoseStack(), (pose, path, index, cube) -> {
			if (placed && !path.isEmpty()) {
				// (a saddle, a chest, a tail: not what it lies on)
				return;
			}
			float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			for (int c = 0; c < 8; c++) {
				pose.pose().transformPosition(((c & 1) == 0 ? cube.minX : cube.maxX) / 16.0F, ((c & 2) == 0 ? cube.minY : cube.maxY) / 16.0F,
					((c & 4) == 0 ? cube.minZ : cube.maxZ) / 16.0F, v).mul(16.0F);
				box[0] = Math.min(box[0], v.x);
				box[1] = Math.min(box[1], v.y);
				box[2] = Math.min(box[2], v.z);
				box[3] = Math.max(box[3], v.x);
				box[4] = Math.max(box[4], v.y);
				box[5] = Math.max(box[5], v.z);
			}
			found.add(box);
		});
		part.loadPose(kept);
		part.xScale = sx;
		part.yScale = sy;
		part.zScale = sz;
		return found.toArray(new float[0][]);
	}

	/** What {@link Sprawl} needs of the model under {@code root}; null if it isn't one this knows. */
	static @Nullable Object sprawl(ModelPart root) {
		return BUILDS.computeIfAbsent(root, BeastRise::build).sprawl;
	}

	/** How deep (blocks) the trunk of the model under {@code root}, moved by {@code body}, is in the ground {@code floor}; 0 or less if it isn't. */
	static float under(ModelPart root, Matrix4f body, float pixel, RagdollPose.Floor floor) {
		// (how far the ground, a plane, is over a point of the model, which hangs upside down off the stack)
		float x = -pixel * (floor.x() * body.m00() - body.m01() + floor.z() * body.m02()), y = -pixel * (floor.x() * body.m10() - body.m11() + floor.z() * body.m12()),
			z = pixel * (floor.x() * body.m20() - body.m21() + floor.z() * body.m22()), deep = -Float.MAX_VALUE;
		for (float[] b : BUILDS.computeIfAbsent(root, BeastRise::build).trunk) {
			deep = Math.max(deep, Math.max(x * b[0], x * b[3]) + Math.max(y * b[1], y * b[4]) + Math.max(z * b[2], z * b[5]));
		}
		return deep + floor.at(body.m30(), body.m32()) - body.m31() - y * ORIGIN;
	}

	/** How low the trunk reaches, turned by {@code turn} about {@code pivot} and that put at {@code at}. */
	private static float lowest(float[][] boxes, Quaternionf turn, Vector3f at, Vector3f pivot) {
		float low = Float.MAX_VALUE;
		Vector3f v = new Vector3f();
		for (float[] b : boxes) {
			for (int c = 0; c < 8; c++) {
				v.set(-((c & 1) == 0 ? b[0] : b[3]), ORIGIN - ((c & 2) == 0 ? b[1] : b[4]), (c & 4) == 0 ? b[2] : b[5]).sub(pivot);
				low = Math.min(low, turn.transform(v).y + at.y);
			}
		}
		return low;
	}

	/** How low a leg reaches, turned by {@code leg} at {@code joint} on such a trunk and folded by {@code fold}, {@code knee} down it. */
	private static float lowest(float[][] boxes, float knee, Quaternionf leg, float fold, float[] joint, Quaternionf turn, Vector3f at, Vector3f pivot) {
		float low = Float.MAX_VALUE;
		Vector3f v = new Vector3f();
		Quaternionf shin = new Quaternionf().rotationX(fold);
		for (float[] b : boxes) {
			for (int half = 0; half < 2; half++) {
				float top = half == 0 ? b[1] : Math.max(b[1], knee), end = half == 0 ? Math.min(b[4], knee) : b[4];
				if (top > end) {
					continue;
				}
				for (int c = 0; c < 8; c++) {
					v.set((c & 1) == 0 ? b[0] : b[3], (c & 2) == 0 ? top : end, (c & 4) == 0 ? b[2] : b[5]);
					if (half == 1) {
						v.y -= knee;
						shin.transform(v);
						v.y += knee;
					}
					leg.transform(v);
					v.set(joint[0] - v.x, joint[1] - v.y, joint[2] + v.z).sub(pivot);
					low = Math.min(low, turn.transform(v).y + at.y);
				}
			}
		}
		return low;
	}
}
