package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * How low a body getting up ({@link RisePose}) reaches as it's drawn: its model's own boxes, turned as the rise turns them.
 * The rise's keys were made for a body of a player's build; with this the lowest of hands, knees, feet and belly is on the
 * ground whatever the build, and nothing is in it.
 */
final class RiseFloor {
	/** The parts that count, and those of them that fold, with how far down (pixels). */
	static final String[] PARTS = {"head", "right_arm", "left_arm", "right_leg", "left_leg", "body"};
	private static final float[] FOLDS = {0.0F, LimbFolds.ELBOW, LimbFolds.ELBOW, LimbFolds.KNEE, LimbFolds.KNEE, 0.0F};
	/** A robe's box goes on below where its cloth is painted: a trunk counts this far down from the neck (pixels). */
	private static final float TRUNK = 13.0F;
	/** Each model's boxes, by its root: for every one of {@link #PARTS}, min and max x y z (pixels, from the part's pivot). */
	private static final Map<ModelPart, float[][][]> BOXES = new WeakHashMap<>();
	/** And where each of them hangs when the model stands at rest (pixels, from the root): one that hangs from the trunk (a copper golem's head and arms) as if it hung beside it. */
	private static final Map<ModelPart, PartPose[]> RESTS = new WeakHashMap<>();

	private RiseFloor() {
	}

	/**
	 * What a person's parts hang from: the model's root, or the one bare part under it that has them all (a warden's). One whose legs
	 * are broader than they're long (a frog) isn't built like a person, and lies and gets up in one piece.
	 */
	static ModelPart top(ModelPart root) {
		if (root.hasChild("body")) {
			return root;
		}
		ModelPartAccessor access = (ModelPartAccessor) (Object) root;
		if (access.jaymoskitchen$children().size() != 1 || !access.jaymoskitchen$cubes().isEmpty()) {
			return root;
		}
		ModelPart only = access.jaymoskitchen$children().values().iterator().next();
		if (!only.hasChild("body") || !only.hasChild("right_leg") || !only.hasChild("left_leg")) {
			return root;
		}
		List<ModelPart.Cube> leg = ((ModelPartAccessor) (Object) only.getChild("right_leg")).jaymoskitchen$cubes();
		return leg.isEmpty() || leg.get(0).maxY - leg.get(0).minY <= leg.get(0).maxZ - leg.get(0).minZ ? root : only;
	}

	/** The part of each trunk that its arms hang from in its place, by the trunk; the trunk itself for none. */
	private static final Map<ModelPart, ModelPart> UPPERS = new WeakHashMap<>();

	/** The one part of the trunk under {@code root} that both its arms hang from (a sentry golem's "torso" in its "body"), null for none. */
	static @Nullable ModelPart upper(ModelPart root) {
		ModelPart body = root.hasChild("body") ? root.getChild("body") : null;
		if (body == null || body.hasChild("right_arm") || root.hasChild("right_arm")) {
			return null;
		}
		ModelPart upper = UPPERS.get(body);
		if (upper == null) {
			upper = body;
			for (ModelPart child : ((ModelPartAccessor) (Object) body).jaymoskitchen$children().values()) {
				if (child.hasChild("right_arm") && child.hasChild("left_arm")) {
					upper = child;
				}
			}
			UPPERS.put(body, upper);
		}
		return upper == body ? null : upper;
	}

	/** The part {@code name} on {@code root} or on its trunk, null if it has none. */
	static @Nullable ModelPart part(ModelPart root, String name) {
		if (root.hasChild(name)) {
			return root.getChild(name);
		}
		ModelPart body = root.hasChild("body") ? root.getChild("body") : null;
		if (body != null && body.hasChild(name)) {
			return body.getChild(name);
		}
		ModelPart upper = body == null ? null : upper(root);
		return upper != null && upper.hasChild(name) ? upper.getChild(name) : null;
	}

	/** Whether {@code name} hangs from the trunk, and goes wherever that does. */
	static boolean inTrunk(ModelPart root, String name) {
		return !root.hasChild(name) && part(root, name) != null;
	}

	/** Where each of {@link #PARTS} hangs at rest, null for none: see {@link #RESTS}. */
	static PartPose[] restsOf(ModelPart root) {
		return RESTS.computeIfAbsent(root, RiseFloor::rests);
	}

	private static PartPose[] rests(ModelPart root) {
		PartPose[] out = new PartPose[PARTS.length];
		for (int i = 0; i < PARTS.length; i++) {
			ModelPart part = part(root, PARTS[i]);
			if (part == null) {
				continue;
			}
			out[i] = part.getInitialPose();
			if (i < 5 && inTrunk(root, PARTS[i])) {
				PartPose trunk = root.getChild("body").getInitialPose();
				out[i] = PartPose.offset(trunk.x() + out[i].x(), trunk.y() + out[i].y(), trunk.z() + out[i].z());
				if (!root.getChild("body").hasChild(PARTS[i])) {
					PartPose upper = upper(root).getInitialPose();
					out[i] = PartPose.offset(upper.x() + out[i].x(), upper.y() + out[i].y(), upper.z() + out[i].z());
				}
			}
		}
		return out;
	}

	/** What on limb {@code i} ends within so much of its fold (pixels) is on the upper half of it. */
	private static final float ON_UPPER = 1.5F;

	/** Whether all there is to draw of limb {@code i} of a model is on the limb's upper half. */
	static boolean above(ModelPart root, int i) {
		for (float[] box : boxesOf(root)[i]) {
			if (box[4] > FOLDS[i] + ON_UPPER) {
				return false;
			}
		}
		return true;
	}

	/** How much further than the game's other models' the soles of this one are below its root (pixels): a copper golem's root is at its feet. */
	static float lower(ModelPart root) {
		PartPose at = root.getInitialPose();
		return (BalanceDraw.ORIGIN - at.y()) / at.yScale() - BalanceDraw.ORIGIN;
	}

	/** The boxes of the model under {@code root}: for each of {@link #PARTS}, min and max x y z (pixels, from the part's pivot). */
	static float[][][] boxesOf(ModelPart root) {
		return BOXES.computeIfAbsent(root, RiseFloor::boxes);
	}

	private static float[][][] boxes(ModelPart root) {
		float[][][] out = new float[PARTS.length][][];
		for (int i = 0; i < PARTS.length; i++) {
			ModelPart part = part(root, PARTS[i]);
			if (part == null) {
				out[i] = new float[0][];
				continue;
			}
			PartPose kept = part.storePose();
			float sx = part.xScale, sy = part.yScale, sz = part.zScale;
			part.setPos(0.0F, 0.0F, 0.0F);
			part.setRotation(0.0F, 0.0F, 0.0F);
			part.xScale = part.yScale = part.zScale = 1.0F;
			List<float[]> found = new ArrayList<>();
			float deep = i == 5 ? TRUNK : Float.MAX_VALUE;
			Vector3f v = Scratch.vec();
			boolean trunk = i == 5, deeper = trunk && upper(root) != null;
			part.visit(new PoseStack(), (pose, path, index, cube) -> {
				// (nor the halves it's cut in to be folded, if it has been by now)
				if (trunk && (limb(path, 0) || deeper && limb(path, Math.max(0, path.indexOf('/', 1)))) || path.contains("/jaymoskitchen_")) {
					return;
				}
				float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
				float puffs = deep == TRUNK && !found.isEmpty() ? puffs(cube) : 0.0F;
				for (int c = 0; c < 8; c++) {
					pose.pose().transformPosition(((c & 1) == 0 ? cube.minX - puffs : cube.maxX + puffs) / 16.0F,
						((c & 2) == 0 ? cube.minY - puffs : cube.maxY + puffs) / 16.0F,
						((c & 4) == 0 ? cube.minZ - puffs : cube.maxZ + puffs) / 16.0F, v).mul(16.0F);
					box[0] = Math.min(box[0], v.x);
					box[1] = Math.min(box[1], v.y);
					box[2] = Math.min(box[2], v.z);
					box[3] = Math.max(box[3], v.x);
					box[4] = Math.max(box[4], Math.min(v.y, deep));
					box[5] = Math.max(box[5], v.z);
				}
				found.add(box);
			});
			part.loadPose(kept);
			part.xScale = sx;
			part.yScale = sy;
			part.zScale = sz;
			out[i] = found.toArray(new float[0][]);
		}
		return out;
	}

	/** Whether {@code path} (from the trunk) is, from its slash {@code at} on, in one of the limbs that hang from it. */
	private static boolean limb(String path, int at) {
		for (int i = 0; i < 5 && !path.isEmpty(); i++) {
			int end = at + 1 + PARTS[i].length();
			if (path.startsWith(PARTS[i], at + 1) && (path.length() == end || path.charAt(end) == '/')) {
				return true;
			}
		}
		return false;
	}

	/**
	 * How far a coat over the trunk is puffed out past the size its box gives: that leaves it out, only the sides drawn have it.
	 * 0 for a skin's second layer, which hardly is.
	 */
	private static float puffs(ModelPart.Cube cube) {
		float out = 0.0F;
		for (ModelPart.Polygon polygon : cube.polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				out = Math.max(out, vertex.x() - cube.maxX);
			}
		}
		return out >= Apart.COAT ? out : 0.0F;
	}

	/**
	 * The height (blocks, 0 the ground it stands on) of the lowest corner of the model under {@code root}, its body moved by
	 * {@code body} (off the stood pose, at the feet, facing -z, y up) and its limbs turned by {@code turns} and folded by
	 * {@code bends} (head, arms and legs; the folds of the arms and legs). {@code pixel}: a model pixel as drawn (blocks);
	 * {@code origin}: how far over the soles the model's own origin is (pixels). The largest float if it has none of the parts.
	 */
	static float lowest(ModelPart root, Matrix4f body, Quaternionf[] turns, float[] bends, float pixel, float origin) {
		return lowest(root, body, turns, bends, pixel, origin, 0, PARTS.length);
	}

	/**
	 * How far (a turn to put before its own) limb {@code i} (1 and 2 the arms, 3 and 4 the legs, 0 the head) has to be raised
	 * for none of it to be under {@code floor} (blocks, as {@link #lowest} has them), no further than {@code most} (radians),
	 * and {@code share} of that. Of a body that lies {@code still}, only as far as it helps: if it's the joint that's too low, no
	 * turn does (on a moving one that would come and go). {@code turns[i]} is left turned so; null if it isn't under it.
	 */
	static @Nullable Quaternionf raise(ModelPart root, Matrix4f body, Quaternionf[] turns, float[] bends, float pixel, float origin, int i, float floor,
		float most, float share, boolean still) {
		float first = (floor - lowest(root, body, turns, bends, pixel, origin, i, i + 1)) / pixel;
		if (first <= 0.0F) {
			return null;
		}
		Quaternionf own = Scratch.turn(turns[i]), raised = null, best = null;
		float angle = 0.0F, least = Float.MAX_VALUE;
		// the way it points, as it lies; and up, as the model has it (upside down off the stack)
		Vector3f up = body.getNormalizedRotation(Scratch.turn()).transformInverse(Scratch.vec(0.0F, 1.0F, 0.0F)).mul(-1.0F, -1.0F, 1.0F);
		Vector3f axis = own.transform(Scratch.vec(0.0F, i == 0 ? -1.0F : 1.0F, 0.0F)).cross(up);
		float level = axis.length();
		if (level < 0.01F) {
			return null;
		}
		axis.div(level);
		for (int n = 0; n < 8; n++) {
			float deep = n == 0 ? first : (floor - lowest(root, body, turns, bends, pixel, origin, i, i + 1)) / pixel;
			if (still && deep > least - 0.02F) {
				raised = best;
				break;
			}
			least = Math.abs(deep);
			best = raised;
			if (least < 0.02F) {
				break;
			}
			// (one that points near straight down could go up either way, and would flip from the one to the other: less and less)
			angle = Math.clamp(angle + deep / LONG, 0.0F, most * Math.clamp(still ? level * level * 2.0F - 1.0F : level * level * 2.0F, 0.0F, 1.0F));
			raised = Scratch.turn().rotationAxis(angle, axis);
			turns[i].set(raised).mul(own);
		}
		if (raised == null) {
			turns[i].set(own);
			return null;
		}
		raised = Scratch.turn().slerp(raised, share);
		turns[i].set(raised).mul(own);
		return raised;
	}

	/** The corners of a model that lies and gets up in one piece, as it stands (pixels, from its root). */
	private static final Map<ModelPart, float[]> WHOLE = new WeakHashMap<>();

	/** {@link #lowest} for one that isn't built like a person: all of it, as it stands. */
	static float whole(ModelPart root, Matrix4f body, float pixel) {
		float[] corners = WHOLE.computeIfAbsent(root, RiseFloor::corners);
		float upX = -body.m01() * pixel, upY = -body.m11() * pixel, upZ = body.m21() * pixel, low = Float.MAX_VALUE;
		for (int i = 0; i < corners.length; i += 3) {
			low = Math.min(low, upX * corners[i] + upY * corners[i + 1] + upZ * corners[i + 2]);
		}
		return low + body.m31() + body.m11() * (BalanceDraw.ORIGIN + lower(root)) * pixel;
	}

	private static float[] corners(ModelPart root) {
		List<Vector3f> found = new ArrayList<>();
		corners(root, new Matrix4f(), found);
		float[] out = new float[found.size() * 3];
		for (int i = 0; i < found.size(); i++) {
			out[i * 3] = found.get(i).x;
			out[i * 3 + 1] = found.get(i).y;
			out[i * 3 + 2] = found.get(i).z;
		}
		return out;
	}

	private static void corners(ModelPart part, Matrix4f at, List<Vector3f> out) {
		ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		for (ModelPart.Cube cube : access.jaymoskitchen$cubes()) {
			for (int c = 0; c < 8; c++) {
				out.add(at.transformPosition(new Vector3f((c & 1) == 0 ? cube.minX : cube.maxX, (c & 2) == 0 ? cube.minY : cube.maxY, (c & 4) == 0 ? cube.minZ : cube.maxZ)));
			}
		}
		for (ModelPart child : access.jaymoskitchen$children().values()) {
			PartPose rest = child.getInitialPose();
			if (child.visible) {
				corners(child, new Matrix4f(at).translate(rest.x(), rest.y(), rest.z()).rotateZYX(rest.zRot(), rest.yRot(), rest.xRot())
					.scale(rest.xScale(), rest.yScale(), rest.zScale()), out);
			}
		}
	}

	private static final Vector3f UP = new Vector3f();

	/** What the body asked about wears, for as long as that is to count ({@link RagdollPose#settle}); null for its own boxes alone. */
	static WornBulk.@Nullable Body worn;

	private static float least(float up, float from, float to) {
		return Math.min(up * from, up * to);
	}

	/** About how far a limb reaches from its joint (pixels). */
	private static final float LONG = 10.0F;

	/** As above, of parts {@code from} up to {@code to} only (0 the head, 1 and 2 the arms, 3 and 4 the legs, 5 the trunk). */
	static float lowest(ModelPart root, Matrix4f body, Quaternionf[] turns, float[] bends, float pixel, float origin, int from, int to) {
		float[][][] boxes = boxesOf(root);
		PartPose[] rests = restsOf(root);
		float low = Float.MAX_VALUE;
		// (how high a point of the model is: it hangs upside down off the stack)
		float upX = -body.m01() * pixel, upY = -body.m11() * pixel, upZ = body.m21() * pixel, over = body.m31() + body.m11() * (origin + lower(root)) * pixel;
		Vector3f up = UP;
		for (int i = from; i < to; i++) {
			if (boxes[i].length == 0) {
				continue;
			}
			PartPose rest = rests[i];
			float bend = FOLDS[i] > 0.0F ? bends[i - 1] : 0.0F, joint = over + upX * rest.x() + upY * rest.y() + upZ * rest.z();
			up.set(upX, upY, upZ);
			if (i < 5) {
				turns[i].transformInverse(up);
			}
			float cos = bend == 0.0F ? 1.0F : Mth.cos(bend), sin = bend == 0.0F ? 0.0F : Mth.sin(bend);
			float own = Float.MAX_VALUE;
			for (float[] b : boxes[i]) {
				boolean folds = bend != 0.0F && b[1] < FOLDS[i] && b[4] > FOLDS[i];
				own = Math.min(own, joint + least(up.x, b[0], b[3]) + least(up.y, b[1], folds ? FOLDS[i] : b[4]) + least(up.z, b[2], b[5]));
				if (folds) {
					// (the half below the fold, turned about that)
					own = Math.min(own, joint + up.y * FOLDS[i] + least(up.x, b[0], b[3]) + least(up.y * cos + up.z * sin, 0.0F, b[4] - FOLDS[i])
						+ least(up.z * cos - up.y * sin, b[2], b[5]));
				}
			}
			low = Math.min(low, worn == null ? own : worn.low(i, own, joint, up, FOLDS[i], cos, sin, pixel));
		}
		return low;
	}
}
