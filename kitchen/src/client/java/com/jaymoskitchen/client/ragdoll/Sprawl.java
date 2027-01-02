package com.jaymoskitchen.client.ragdoll;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Keeps the legs and the head of a beast lying limp out of its own trunk, of each other and of the ground, as {@link Apart} does a
 * person's: the physics knows them as a few balls on sticks. Each is turned about its joint, as little as it takes. Where the
 * model stands with one part in another, it may lie so too.
 * <p>
 * Everything is in the model's own space (pixels, y down), its trunk where it stands. Each model has one of these, which does every
 * body drawn with it, one after the other, on the thread that draws: nothing is made anew for a frame.
 */
final class Sprawl {
	private static final float STEP = 0.35F, SHORT = 3.0F, NEAR = 0.1F;
	private static final int STEPS = 14;
	/** After so many rounds, one that leaves more than this share of what was the deepest is the last. */
	static final int TRIES = 5;
	static final float GAINS = 0.97F;
	/** Being pushed down counts as this many pixels more, so that a leg rather goes out to the side. */
	private static final float DOWN = 6.0F;

	/** One of the parts turned: its joint, its boxes from there, and how deep each is in the trunk's boxes and in the others as the model stands. */
	private static final class Part {
		Vector3f joint;
		Apart.Box[] boxes;
		/** How far it may turn from how it stands (radians): one whose joint is deep in the trunk would be drawn inside it. */
		float most = (float) Math.PI;
		float[][] inTrunk;
		float[][][] inOther;
		/** Its boxes as it's turned now, if they're known, and how often anything had been turned when it was last found clear. */
		Apart.Box[] known;
		boolean fresh;
		int clear;

		void boxes(List<Apart.Box> own) {
			boxes = own.toArray(new Apart.Box[0]);
			known = new Apart.Box[boxes.length];
			for (int i = 0; i < known.length; i++) {
				known[i] = new Apart.Box();
				known[i].half[0] = boxes[i].half[0];
				known[i].half[1] = boxes[i].half[1];
				known[i].half[2] = boxes[i].half[2];
				known[i].round();
			}
		}
	}

	private final Part[] parts;
	private final Apart.Box[] trunk;
	/** What hangs loose on it ({@link LooseParts}), by path. */
	private final Map<String, Part> loose = new HashMap<>();
	private final Quaternionf[] turns;
	private final Vector3f up = new Vector3f();
	/** The height of a point is {@code up} times it, and this (pixels); and how low each part may go. */
	private float over;
	private final float[] floors = new float[5];
	/** How often anything has been turned. */
	private int turned;
	/** How deep the worst was in this round. */
	private float deepest;
	private final Vector3f way = new Vector3f(), at = new Vector3f(), push = new Vector3f(), where = new Vector3f(), seen = new Vector3f();
	private final Quaternionf turn = new Quaternionf();

	private Sprawl(Part[] parts, Apart.Box[] trunk, Quaternionf[] turns) {
		this.parts = parts;
		this.trunk = trunk;
		this.turns = turns;
	}

	/** What doesn't change of a model: {@code head} null for one whose head hangs loose ({@link LooseParts}); {@code trunk}: the parts that are its trunk. */
	static Object shape(ModelPart root, String head, String[] trunk) {
		Part[] parts = new Part[6];
		Quaternionf[] still = new Quaternionf[6];
		List<Apart.Box> in = new ArrayList<>();
		for (String name : trunk) {
			if (root.hasChild(name)) {
				boxes(root.getChild(name), true, -Float.MAX_VALUE, in);
			}
		}
		for (int l = 0; l < 5; l++) {
			still[l] = new Quaternionf();
			if (l == 0 && head == null) {
				continue;
			}
			ModelPart drawn = root.getChild(l == 0 ? head : BeastDraw.LEGS[l - 1]);
			PartPose rest = drawn.getInitialPose();
			Part part = new Part();
			part.joint = new Vector3f(rest.x(), rest.y(), rest.z());
			List<Apart.Box> own = new ArrayList<>();
			boxes(drawn, false, -Float.MAX_VALUE, own);
			if (l > 0 && !own.isEmpty()) {
				// (a leg turns inside its joint)
				Apart.Box leg = own.getFirst();
				float top = Apart.JOINT * Math.min(leg.half[0], leg.half[2]), long_ = leg.middle.y + leg.half[1];
				own.clear();
				boxes(drawn, false, top, own);
				float deep = 0.0F;
				for (Apart.Box box : in) {
					Vector3f off = new Vector3f(leg.middle.x, 0.0F, leg.middle.z).add(part.joint).sub(box.middle);
					if (Math.abs(off.x) < Apart.reach(box, new Vector3f(1.0F, 0.0F, 0.0F)) && Math.abs(off.z) < Apart.reach(box, new Vector3f(0.0F, 0.0F, 1.0F))) {
						deep = Math.max(deep, Apart.reach(box, new Vector3f(0.0F, 1.0F, 0.0F)) - off.y);
					}
				}
				if (deep > top) {
					part.most = (float) Math.acos(Math.min(0.95F, (deep + SHOWS) / long_));
				}
			}
			part.boxes(own);
			parts[l] = part;
		}
		Sprawl stands = new Sprawl(parts, in.toArray(new Apart.Box[0]), still);
		for (int l = 0; l < 5; l++) {
			if (parts[l] != null) {
				stands.allows(l);
			}
		}
		return stands;
	}

	/** Measures how deep part {@code l} is in the trunk and the legs as the model stands. */
	private void allows(int l) {
		Part part = parts[l];
		Vector3f way = new Vector3f(), at = new Vector3f();
		part.inTrunk = new float[part.boxes.length][trunk.length];
		part.inOther = new float[part.boxes.length][5][];
		for (int i = 0; i < part.boxes.length; i++) {
			Apart.Box own = box(l, i);
			for (int t = 0; t < trunk.length; t++) {
				// (a leg that comes out of the trunk is kept from turning too far instead)
				part.inTrunk[i][t] = part.most < 3.0F ? Float.MAX_VALUE : Apart.into(own, trunk[t], null, way, at);
			}
			for (int o = 1; o < 5; o++) {
				part.inOther[i][o] = new float[parts[o].boxes.length];
				for (int j = 0; j < parts[o].boxes.length && o != l; j++) {
					part.inOther[i][o][j] = Apart.into(own, box(o, j), null, way, at);
				}
			}
		}
	}

	/**
	 * {@code turn}, how the loose {@code part} (called {@code path}, on {@code chain}, turned about {@code pivot}) is turned in the model's space,
	 * changed so that it's out of the trunk, the legs (if they're known) and the ground. {@code toWorld}: from there to where the ground is.
	 */
	static Quaternionf loose(LooseParts.Lies lies, String path, ModelPart part, ModelPart[] chain, Vector3f pivot, Quaternionf turn, Matrix4f toWorld) {
		Sprawl s = (Sprawl) lies.shape();
		Part hangs = s.loose.get(path);
		if (hangs == null) {
			Part made = hangs = new Part();
			List<Apart.Box> own = new ArrayList<>();
			boxes(part, false, -Float.MAX_VALUE, own);
			made.boxes(own);
			Matrix4f at = new Matrix4f();
			Quaternionf rests = new Quaternionf();
			// (the first is the model's own root)
			for (int c = 1; c <= chain.length; c++) {
				PartPose rest = (c < chain.length ? chain[c] : part).getInitialPose();
				Quaternionf own1 = new Quaternionf().rotationZYX(rest.zRot(), rest.yRot(), rest.xRot());
				at.translate(rest.x(), rest.y(), rest.z()).rotate(own1);
				rests.mul(own1);
			}
			made.joint = at.getTranslation(new Vector3f());
			s.afresh(null);
			for (int l = 0; l < 5; l++) {
				s.turns[l] = new Quaternionf();
			}
			s.parts[LOOSE] = made;
			s.turns[LOOSE] = rests;
			s.allows(LOOSE);
			s.loose.put(path, made);
		}
		if (s.lies != lies) {
			// (its legs' boxes are the same for everything that hangs on it)
			s.afresh(lies);
			for (int l = 1; l < 5 && lies.legs() != null; l++) {
				s.turns[l] = lies.legs()[l];
			}
			s.up.set(toWorld.m01(), toWorld.m11(), toWorld.m21()).normalize();
			s.ground = lies.floor();
			s.pixel = lies.pixel();
		}
		s.toWorld = toWorld;
		s.parts[LOOSE] = hangs;
		hangs.joint = pivot;
		hangs.fresh = false;
		hangs.clear = -1;
		s.turns[LOOSE] = turn;
		for (int n = 0; n < STEPS && s.step(LOOSE); n++) {
		}
		s.parts[LOOSE] = null;
		return turn;
	}

	/** Nothing of how it was turned is known any more. {@code lies}: whose loose parts come next, null for none's. */
	private void afresh(LooseParts.Lies lies) {
		this.lies = lies;
		turned = 0;
		for (Part part : parts) {
			if (part != null) {
				part.fresh = false;
				part.clear = -1;
			}
		}
	}

	private LooseParts.Lies lies;

	/** Which of the parts a loose one is, and for that the ground itself. */
	private static final int LOOSE = 5;
	private Matrix4f toWorld;
	private RagdollPose.Floor ground;
	private float pixel;

	/** So much of a leg is always outside the trunk (pixels). */
	private static final float SHOWS = 2.0F;

	/** The boxes drawn in {@code part} below {@code top} (only its own if {@code placed}, which are where the model stands; else from its joint). */
	private static void boxes(ModelPart part, boolean placed, float top, List<Apart.Box> out) {
		PartPose kept = part.storePose();
		if (placed) {
			part.resetPose();
		} else {
			part.setPos(0.0F, 0.0F, 0.0F);
			part.setRotation(0.0F, 0.0F, 0.0F);
		}
		part.visit(new PoseStack(), (pose, path, index, cube) -> {
			float from = path.isEmpty() ? Math.max(cube.minY, top) : cube.minY;
			if (placed && !path.isEmpty() || cube.maxY - from < 0.01F) {
				return;
			}
			Apart.Box box = new Apart.Box();
			pose.pose().transformPosition(box.middle.set(cube.minX + cube.maxX, from + cube.maxY, cube.minZ + cube.maxZ).mul(0.5F / 16.0F)).mul(16.0F);
			box.half[0] = (cube.maxX - cube.minX) * 0.5F;
			box.half[1] = (cube.maxY - from) * 0.5F;
			box.half[2] = (cube.maxZ - cube.minZ) * 0.5F;
			for (int k = 0; k < 3; k++) {
				pose.pose().transformDirection(box.ways[k].set(k == 0 ? 1.0F : 0.0F, k == 1 ? 1.0F : 0.0F, k == 2 ? 1.0F : 0.0F));
				float size = box.ways[k].length();
				box.ways[k].div(size);
				box.half[k] *= size;
			}
			box.round();
			out.add(box);
		});
		part.loadPose(kept);
	}

	/**
	 * Turns {@code turns} (the head and the four legs) until they're out. {@code seen}: the placement of the model, turned half round,
	 * {@code pixel} a pixel of it; {@code lows}: how low each may go (blocks, there).
	 */
	static void push(Object shape, Quaternionf[] turns, Matrix4f seen, float pixel, float[] lows) {
		Sprawl s = (Sprawl) shape;
		s.afresh(null);
		System.arraycopy(turns, 0, s.turns, 0, 5);
		s.up.set(-seen.m01(), -seen.m11(), seen.m21());
		s.over = seen.m31() / pixel + seen.m11() * BalanceDraw.ORIGIN;
		for (int l = 0; l < 5; l++) {
			s.floors[l] = lows[l] / pixel;
		}
		float was = Float.MAX_VALUE;
		for (int n = 0; n < STEPS; n++) {
			boolean moved = false;
			s.deepest = 0.0F;
			for (int l = 4; l >= 0; l--) {
				if (s.parts[l] != null && s.parts[l].clear != s.turned) {
					moved |= s.step(l);
					s.hold(l);
				}
			}
			// (one between two others goes to and fro: it gets no further out of both)
			if (!moved || n >= TRIES && s.deepest > was * GAINS) {
				break;
			}
			was = s.deepest;
		}
	}

	/** How deep the lowest leg is in the ground (pixels). */
	static float under(Object shape, Quaternionf[] turns, Matrix4f seen, float pixel, RagdollPose.Floor floor) {
		Sprawl s = (Sprawl) shape;
		s.afresh(null);
		System.arraycopy(turns, 0, s.turns, 0, 5);
		// (how far the ground, a plane, is over a point of the model, which hangs upside down off the stack)
		float x = -(floor.x() * seen.m00() - seen.m01() + floor.z() * seen.m02()), y = -(floor.x() * seen.m10() - seen.m11() + floor.z() * seen.m12()),
			z = floor.x() * seen.m20() - seen.m21() + floor.z() * seen.m22();
		float over = (floor.at(seen.m30(), seen.m32()) - seen.m31()) / pixel - y * BalanceDraw.ORIGIN, deep = -Float.MAX_VALUE;
		for (int l = 1; l < 5; l++) {
			for (int i = 0; i < s.parts[l].boxes.length; i++) {
				Apart.Box own = s.box(l, i);
				float far = over + x * own.middle.x + y * own.middle.y + z * own.middle.z;
				for (int k = 0; k < 3; k++) {
					Vector3f way = own.ways[k];
					far += own.half[k] * Math.abs(x * way.x + y * way.y + z * way.z);
				}
				deep = Math.max(deep, far);
			}
		}
		return deep;
	}

	private boolean step(int l) {
		Part part = parts[l];
		float deepest = NEAR;
		for (int i = 0; i < part.boxes.length; i++) {
			Apart.Box own = box(l, i);
			for (int t = 0; t < trunk.length; t++) {
				float deep = into(own, trunk[t], part.inTrunk[i][t], way, at);
				if (deep > deepest) {
					deepest = deep;
					push.set(way);
					where.set(at);
				}
			}
			for (int o = 1; o < 5; o++) {
				for (int j = 0; o != l && (l != LOOSE || lies.legs() != null) && parts[o] != null && j < parts[o].boxes.length; j++) {
					// (two legs in each other each go half the way)
					float deep = (l == 0 || l == LOOSE ? 1.0F : 0.5F) * into(own, box(o, j), part.inOther[i][o][j], way, at);
					if (deep > deepest) {
						deepest = deep;
						push.set(way);
						where.set(at);
					}
				}
			}
			// its lowest corner
			at.set(own.middle);
			for (int k = 0; k < 3; k++) {
				at.fma(own.ways[k].dot(up) > 0.0F ? -own.half[k] : own.half[k], own.ways[k]);
			}
			float deep;
			if (l == LOOSE) {
				toWorld.transformPosition(seen.set(at));
				deep = (ground.at(seen.x, seen.z) - seen.y) / pixel;
			} else {
				deep = floors[l] - up.dot(at) - over;
			}
			if (deep > deepest && (l == LOOSE || level(at, part.joint) > SWINGS)) {
				deepest = deep;
				push.set(up);
				where.set(at);
			}
		}
		if (deepest <= NEAR) {
			part.clear = turned;
			return false;
		}
		Vector3f axis = where.sub(part.joint).cross(push);
		float lever = axis.length();
		if (lever < 0.1F) {
			part.clear = turned;
			return false;
		}
		this.deepest = Math.max(this.deepest, deepest);
		turns[l].premul(turn.rotationAxis(Math.min(STEP, (deepest + NEAR * 0.5F) / Math.max(SHORT, lever)), axis.div(lever)));
		part.fresh = false;
		turned++;
		return true;
	}

	/** As {@link Apart#into}, less {@code may}, how deep it may be by the way it's the least deep. */
	private float into(Apart.Box a, Apart.Box b, float may, Vector3f way, Vector3f at) {
		float deep = Apart.into(a, b, null, way, at) - may;
		return deep <= NEAR || may > NEAR ? deep : Apart.into(a, b, up, way, at);
	}

	/** Part {@code l} turned no further than it may ({@link Part#most}). */
	private void hold(int l) {
		float most = parts[l].most;
		if (most >= (float) Math.PI) {
			return;
		}
		Vector3f down = turns[l].transform(new Vector3f(0.0F, 1.0F, 0.0F));
		float far = (float) Math.acos(Math.max(-1.0F, Math.min(1.0F, down.y)));
		if (far > most) {
			Vector3f axis = new Vector3f(down).cross(0.0F, 1.0F, 0.0F);
			if (axis.length() < 1.0E-3F) {
				axis.set(1.0F, 0.0F, 0.0F);
			}
			turns[l].premul(turn.rotationAxis(far - most, axis.normalize()));
			parts[l].fresh = false;
			turned++;
		}
	}

	/** One pointing straight at the ground isn't swung out to the side to be a little shorter: it has to lean so much (a sine) for that. */
	private static final float SWINGS = 0.35F;

	/** How level the way from {@code joint} to {@code at} is (0 to 1). */
	private float level(Vector3f at, Vector3f joint) {
		float x = at.x - joint.x, y = at.y - joint.y, z = at.z - joint.z;
		float length = (float) Math.sqrt(x * x + y * y + z * z), rises = x * up.x + y * up.y + z * up.z;
		return length < 1.0E-3F ? 0.0F : (float) Math.sqrt(Math.max(0.0F, 1.0F - rises * rises / (length * length)));
	}

	/** Box {@code i} of part {@code l} as it's turned now. */
	private Apart.Box box(int l, int i) {
		Part part = parts[l];
		if (!part.fresh) {
			part.fresh = true;
			for (int n = 0; n < part.boxes.length; n++) {
				Apart.Box b = part.boxes[n], out = part.known[n];
				turns[l].transform(out.middle.set(b.middle)).add(part.joint);
				for (int k = 0; k < 3; k++) {
					turns[l].transform(out.ways[k].set(b.ways[k]));
				}
			}
		}
		return part.known[i];
	}
}
