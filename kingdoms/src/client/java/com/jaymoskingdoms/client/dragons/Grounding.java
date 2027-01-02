package com.jaymoskingdoms.client.dragons;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.animation.BoneAnimation;
import com.geckolib.cache.animation.Keyframe;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.renderer.base.BoneSnapshots;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Sets one GeckoLib body on the ground, over its animation: its feet where its {@link Gait} has put them, bending the legs
 * at hip and knee, and its tail, neck and wings lifted clear of the ground where a clip would put them through it. Measured
 * from the model itself as it stands in its own idle animation, so the files it's made from are left as they are.
 */
final class Grounding {
	/** A leg by its bones: the two that bend, and the foot (with its toes). */
	record Leg(String hip, String knee, String foot) {
	}

	/** A body's legs (left, right; the front pair first), and the bones its tail, neck and wings grow from, root to tip; {@code keeps}: it steps as its walking animation does (one whose hops don't suit it takes its own steps); {@code lift}: how high it carries its feet, of the leg's height; {@code heels}: it walks on its toes, and its heels are kept off the ground. */
	record Plan(boolean keeps, float lift, boolean heels, List<Leg> legs, List<String> tail, List<String> neck, List<String> wings) {
		Plan(List<Leg> legs, List<String> tail, List<String> neck, List<String> wings) {
			this(true, Gait.LIFT, false, legs, tail, neck, wings);
		}

		/** Whether a model has all these bones (a resource pack's may not). */
		boolean fits(BakedGeoModel model) {
			Map<String, GeoBone> bones = model.boneLookup().get();
			return this.legs.stream().allMatch(leg -> bones.containsKey(leg.hip) && bones.containsKey(leg.knee) && bones.containsKey(leg.foot))
				&& bones.keySet().containsAll(this.tail) && bones.keySet().containsAll(this.neck) && bones.keySet().containsAll(this.wings);
		}
	}

	/** Whether the skin is drawn at a spot of the texture (0 to 1). */
	@FunctionalInterface
	interface Skin {
		boolean drawn(float u, float v);
	}

	/** The spots round it whose ground is looked up: half way down the tail, its tip, the head, each wing. */
	static final int TAIL = 0, TIP = 1, HEAD = 2, LEFT = 3, RIGHT = 4, SPOTS = 5;
	/** How far off the ground a tail, a head or a wing is kept (model blocks), and the furthest a joint turns for it (radians). */
	static final float CLEAR = 0.5F / 16.0F, TURN_MOST = 1.0F;

	/** Ticks it takes to come most of the way to what the ground asks. */
	static final float SOON = 1.5F;
	/** An animation that turns the body round less than this (radians) only sways it. */
	static final float SWAY = 0.12F;
	/** One that turns it round more than this (radians) is a swing right round. */
	static final float ROUND = 2.0F;
	/** How far apart in a stride (0 to 1) two feet across from each other swing, at the least. */
	static final float APART = 0.08F;
	/** Its feet are off the ground this long (ticks) before it whirls. */
	static final float LEAP = 5.0F, LANDS = 2.0F;
	/** How often a tail or neck is bowed up in a frame, each time for what's lowest then; a point nearer than this (model blocks) to the joints before it is hardly brought up. */
	static final int BOWS = 5;
	static final float GIVES = 0.25F;
	/** The most a tail or neck joint is turned for the ground in a tick (radians): where the way up changes sides it goes over by degrees. */
	static final float SWIFT = 0.25F;
	/** The same two for a wing, which may be swept down fast. */
	static final float WING_SOON = 0.7F, WING_SWIFT = 0.6F;
	/** How often in a frame a wing is brought out of what it's furthest into, the most a joint turns each time (radians), and what's too little to mind (model blocks). */
	static final int HOLDS = 3;
	static final float HOLD_MOST = 0.25F, SLIGHT = 0.1F / 16.0F;
	/** A foot this far under where it stands, of the leg's height, is out of its reach as the body climbs; and how fast that climbs away at the least (model blocks a tick). */
	private static final float LEAVES = 0.6F, RISING = 0.02F;
	/** How often in a frame a heel is lifted that would be under the ground its foot stands on, and the most it's turned each time (radians). */
	static final int HEELS = 3;
	static final float HEEL_MOST = 0.35F;
	/** The most further it's lifted in a tick (radians). */
	static final float HEEL_SWIFT = 0.1F;
	/** How far over where it stands a foot's joint may be for the foot to lie on the ground, of the leg's height. */
	private static final float TIPTOE = 0.1F;
	/** How many points each way a web is felt at. */
	private static final int SPREAD = 5;
	/** Boxes thinner than this are no more than skin (model blocks). */
	private static final float THIN = 1.0F / 16.0F;

	final BakedGeoModel model;
	private final Map<String, Node> bones = new HashMap<>();
	private final Node[] all, tops;
	private final Plan plan;
	final Gait.Home[] homes;
	/** How far down it must look for the ground as it flies (model blocks). */
	final float below;
	/** Each of the {@link #SPOTS}, as it stands (model blocks). */
	final Vector3f[] spots = new Vector3f[SPOTS];
	private final float[] ankle;
	/** The bone all its legs hang from (or null), and how that stands. */
	private final @Nullable Node trunk;
	private final Vector3f trunkAt;
	private final Quaternionf trunkTurn;
	private final Vector3f[] rest;
	private final Quaternionf[] flat;
	/** Each leg's bones: what it turns at, bends at and stands on. */
	private final Node[] hips, knees, feet;
	private final Node[][] toes;
	/** The bone between each leg's knee and its foot, for a leg that has one: its heel may come down to the ground. */
	private final @Nullable Node[] heels;
	/** Each leg's bones but its foot's own, and how they stand: its steps bend it from there. */
	private final Node[][] limb;
	private final float[][] limbTurns;
	/** Which of them bend with its steps (the rest are its toes). */
	private final boolean[][] bending;
	/** Each joint of its tail, neck and wings: its bone first, then all that hangs off it as far as the next joint. */
	private final Node[][] tail, neck, wings;
	/** Which side each wing is on (1 or -1 along x). */
	private final float[] sides;
	/** What a wing is held off: the upper bones of its legs, its tail, and the body its wings hang from. */
	private final Node[] blocks;

	/** Every joint that's turned for the ground: tail and neck first, its wings from {@link #winged} on, and its legs from {@link #lifted} on. */
	private final Node[] joints;
	private final int winged, lifted;
	/** Which leg each of the rest is of, and how much each leg's foot is its steps' as it's posed (0 to 1). */
	private final int[] legOf;
	private final float[] held;

	/** How each animation it has been seen in steps (empty for one it doesn't walk in). */
	final Map<Animation, Optional<Gait.Way>> ways = new IdentityHashMap<>();
	private final Map<Animation, Boolean> stepping = new IdentityHashMap<>();
	private final Map<Animation, float[]> whirling = new IdentityHashMap<>();
	private BoneSnapshots snapshots;

	/** What posing it works with, used over again each time so that it asks for no memory. */
	private Vector3f[] vectors = {};
	private Quaternionf[] turns = {};
	private int vectorsUsed, turnsUsed;
	private final Quaternionf[] were;
	private final Vector3f[] lies;
	private final float[] says;
	private final Vector3f centre = new Vector3f();
	private final Box[] near;
	private final Matrix4f back = new Matrix4f(), into = new Matrix4f();

	/** {@code standing}: the model as it stands in its idle animation. */
	Grounding(BakedGeoModel model, Plan plan, BoneSnapshots standing, Skin skin) {
		this.model = model;
		this.plan = plan;
		List<Node> nodes = new ArrayList<>();
		for (GeoBone top : model.topLevelBones()) {
			node(top, null, nodes);
		}
		this.all = nodes.toArray(Node[]::new);
		this.tops = nodes.stream().filter(node -> node.parent == null).toArray(Node[]::new);
		begin(standing);
		int n = plan.legs.size();
		this.homes = new Gait.Home[n];
		this.ankle = new float[n];
		this.rest = new Vector3f[n];
		this.flat = new Quaternionf[n];
		this.hips = new Node[n];
		this.knees = new Node[n];
		this.feet = new Node[n];
		this.toes = new Node[n][];
		this.heels = new Node[n];
		this.limb = new Node[n][];
		this.bending = new boolean[n][];
		this.limbTurns = new float[n][];
		for (int i = 0; i < n; i++) {
			Leg leg = plan.legs.get(i);
			Node foot = this.feet[i] = bone(leg.foot);
			this.hips[i] = bone(leg.hip);
			this.knees[i] = bone(leg.knee);
			List<Node> all = new ArrayList<>();
			gather(foot, all);
			measure(all, skin);
			this.toes[i] = all.subList(1, all.size()).toArray(Node[]::new);
			if (plan.heels && foot != this.knees[i] && foot.parent != this.knees[i] && above(this.knees[i], foot)) {
				this.heels[i] = foot.parent;
				measure(List.of(foot.parent), skin);
			}
			List<Node> whole = new ArrayList<>(all.subList(1, all.size()));
			for (Node up = foot; up != null && up != this.hips[i]; ) {
				up = up.parent;
				if (up != null) {
					whole.add(up);
				}
			}
			this.limb[i] = whole.toArray(Node[]::new);
			this.limbTurns[i] = new float[this.limb[i].length * 3];
			this.bending[i] = new boolean[this.limb[i].length];
			for (int t = 0; t < this.limb[i].length; t++) {
				BoneSnapshot snap = this.limb[i][t].snap();
				this.bending[i][t] = this.limb[i][t] == this.hips[i] || this.limb[i][t] == this.knees[i] || above(this.limb[i][t], foot);
				this.limbTurns[i][t * 3] = snap.getRotX();
				this.limbTurns[i][t * 3 + 1] = snap.getRotY();
				this.limbTurns[i][t * 3 + 2] = snap.getRotZ();
			}
			Vector3f hip = joint(this.hips[i]), knee = joint(this.knees[i]), at = joint(foot);
			this.rest[i] = at;
			this.flat[i] = turned(foot);
			this.ankle[i] = at.y - lowest(all);
			boolean bends = !leg.hip.equals(leg.foot);
			float tall = bends ? hip.y - at.y : Math.max(hip.y, 0.1F), length = hip.distance(knee) + knee.distance(at);
			// as far as it can go from under the hip, the same either way of where it's set down
			float far = Mth.sqrt(Math.max(0.0F, length * length * 0.98F - tall * tall)), reach = bends ? Mth.clamp(far, tall * 0.25F, tall * 0.55F) : tall * 0.7F;
			float behind = far - (at.z - hip.z), front = far + (at.z - hip.z);
			float ahead = bends ? Mth.clamp(Math.max(0.0F, reach - behind) - Math.max(0.0F, reach - front), -reach, reach) : 0.0F;
			float[] sole = sole(at, all, tall);
			this.homes[i] = new Gait.Home(at.x, at.z, tall, reach, ahead, wide(at, all), sole[0], sole[1]);
		}
		this.trunk = trunk();
		this.trunkAt = this.trunk == null ? new Vector3f() : joint(this.trunk);
		this.trunkTurn = this.trunk == null ? new Quaternionf() : turned(this.trunk).conjugate();
		this.tail = chain(plan.tail, skin);
		this.neck = chain(plan.neck, skin);
		this.wings = new Node[plan.wings.size()][];
		this.sides = new float[this.wings.length];
		for (int i = 0; i < this.wings.length; i++) {
			List<Node> all = new ArrayList<>();
			gather(bone(plan.wings.get(i)), all);
			measure(all, skin);
			all.forEach(bone -> spread(bone, skin));
			this.wings[i] = all.toArray(Node[]::new);
			this.sides[i] = joint(this.wings[i][0]).x < 0.0F ? -1.0F : 1.0F;
		}
		List<Node> blocks = new ArrayList<>();
		if (this.wings.length > 0) {
			for (int i = 0; i < n; i++) {
				for (Node limb : this.limb[i]) {
					if (!List.of(this.toes[i]).contains(limb)) {
						blocks.add(limb);
					}
				}
			}
			for (Node[] joint : this.tail) {
				blocks.addAll(List.of(joint));
			}
			for (Node up = this.wings[0][0].parent; up != null; up = up.parent) {
				blocks.add(up);
			}
			blocks.forEach(Grounding::box);
			blocks.removeIf(block -> block.boxes.length == 0);
		}
		this.blocks = blocks.toArray(Node[]::new);
		this.near = new Box[blocks.stream().mapToInt(block -> block.boxes.length).sum()];
		List<Node> joints = new ArrayList<>();
		for (Node[][] chain : new Node[][][] {this.tail, this.neck}) {
			for (Node[] joint : chain) {
				joints.add(joint[0]);
			}
		}
		this.winged = joints.size();
		for (Node[] wing : this.wings) {
			joints.add(wing[0]);
			joints.addAll(List.of(wing[0].below));
		}
		this.lifted = joints.size();
		this.held = new float[n];
		for (int i = 0; i < n; i++) {
			joints.addAll(List.of(this.limb[i]));
			joints.add(this.feet[i]);
		}
		this.joints = joints.toArray(Node[]::new);
		this.were = new Quaternionf[this.joints.length];
		Arrays.setAll(this.were, i -> new Quaternionf());
		this.lies = new Vector3f[Math.max(this.tail.length, this.neck.length)];
		Arrays.setAll(this.lies, i -> new Vector3f());
		this.says = new float[this.lies.length];
		this.legOf = new int[this.joints.length];
		for (int i = 0, t = this.lifted; i < n; i++) {
			for (int k = 0; k <= this.limb[i].length; k++) {
				this.legOf[t++] = i;
			}
		}
		this.spots[TAIL] = plan.tail.isEmpty() ? new Vector3f() : joint(bone(plan.tail.get(plan.tail.size() / 2)));
		this.spots[TIP] = plan.tail.isEmpty() ? new Vector3f() : joint(bone(plan.tail.getLast()));
		this.spots[HEAD] = plan.neck.isEmpty() ? new Vector3f() : joint(bone(plan.neck.getLast()));
		for (int side = 0; side < 2; side++) {
			this.spots[LEFT + side] = plan.wings.size() < 2 ? new Vector3f() : lowPoint(this.wings[side]);
		}
		this.below = deepest();
		// what it's been measured by is kept, not used over again
		this.vectors = new Vector3f[0];
		this.turns = new Quaternionf[0];
	}

	private Node node(GeoBone bone, @Nullable Node parent, List<Node> nodes) {
		Node node = new Node(bone, parent, new Node[bone.children().length]);
		nodes.add(node);
		this.bones.putIfAbsent(bone.name(), node);
		for (int i = 0; i < node.below.length; i++) {
			node.below[i] = node(bone.children()[i], node, nodes);
		}
		return node;
	}

	/** From here on it's posed as in {@code snapshots}. */
	private void begin(BoneSnapshots snapshots) {
		this.snapshots = snapshots;
		for (Node node : this.all) {
			node.laid = node.turned = false;
			node.snap = null;
		}
		this.vectorsUsed = this.turnsUsed = 0;
	}

	/**
	 * How an animation walks, from its poses in turn through one round of it; null for one whose feet hardly step. Its feet
	 * then step as it means them to: as far, in the same order, in time with the body over them. {@code round} poses the
	 * model as it is so many of {@code count} parts through.
	 */
	Gait.@Nullable Way way(int count, IntFunction<BoneSnapshots> round) {
		int n = this.homes.length;
		float[][] feet = new float[count][n];
		for (int t = 0; t < count; t++) {
			begin(round.apply(t));
			for (int i = 0; i < n; i++) {
				feet[t][i] = joint(this.feet[i]).z;
			}
		}
		// some go through two strides in one round
		int half = count / 2, rounds = 2;
		for (int i = 0; i < n; i++) {
			for (int t = 0; t < half; t++) {
				if (Math.abs(feet[t][i] - feet[t + half][i]) > this.homes[i].tall() * 0.1F) {
					rounds = 1;
				}
			}
		}
		int one = count / rounds;
		float[] swing = new float[n], middle = new float[n];
		float reach = Float.MAX_VALUE, down = 0.0F;
		for (int i = 0; i < n; i++) {
			// it's on the ground from its furthest forward to its furthest back, and swings from there to its furthest forward again
			int fore = 0, back = 0;
			for (int t = 1; t < one; t++) {
				fore = feet[t][i] < feet[fore][i] ? t : fore;
				back = feet[t][i] > feet[back][i] ? t : back;
			}
			float far = (feet[back][i] - feet[fore][i]) * 0.5F, on = Math.floorMod(back - fore, one) / (float) one;
			if (far < this.homes[i].tall() * 0.1F || this.hips[i] == this.feet[i]) {
				return null;
			}
			swing[i] = (back / (float) one + (1.0F - on) * 0.5F) % 1.0F;
			middle[i] = (feet[back][i] + feet[fore][i]) * 0.5F;
			down += on / n;
			reach = Math.min(reach, far);
		}
		// two legs take turns; of four, the two across from each other don't go quite as one
		boolean trots = n > 2;
		for (int i = 0; i < n / 2; i++) {
			int mate = n - 1 - i;
			float apart = (float) Math.IEEEremainder(swing[mate] - swing[i], 1.0), least = n == 2 ? 0.5F : APART, more = least - Math.abs(apart);
			trots &= more > 0.0F;
			if (more > 0.0F) {
				more *= apart < 0.0F ? -0.5F : 0.5F;
				swing[i] = (swing[i] - more + 1.0F) % 1.0F;
				swing[mate] = (swing[mate] + more + 1.0F) % 1.0F;
			}
		}
		return new Gait.Way(feet, rounds, swing, middle, reach, Mth.clamp(down, 0.58F, 0.75F), trots);
	}

	/** Whether an animation moves its legs, or the body over them; not if it swings the body right round on them: it's its feet that step round after it ({@link #round}). */
	boolean steps(Animation animation) {
		Boolean known = this.stepping.get(animation);
		if (known == null) {
			known = moves(animation) && turning(animation) == null;
			this.stepping.put(animation, known);
		}
		return known;
	}

	/** Whether an animation has the body swinging round too fast to step, {@code time} seconds in, or is about to. */
	boolean whirls(Animation animation, double time) {
		float[] when = turning(animation);
		return when != null && time > when[0] - LEAP / 20.0F && time < when[1] + LANDS / 20.0F;
	}

	/** Whether an animation swings the body right round. */
	boolean swings(Animation animation) {
		return turning(animation) != null;
	}

	/** From when to when an animation whirls the body round (seconds; never, if it's slow enough to step), or null if it doesn't turn it right round. */
	private float @Nullable [] turning(Animation animation) {
		if (!this.whirling.containsKey(animation)) {
			this.whirling.put(animation, most(swing(animation)) > ROUND ? whirl(animation) : null);
		}
		return this.whirling.get(animation);
	}

	private float[] whirl(Animation animation) {
		float from = Float.MAX_VALUE, to = 0.0F;
		for (Keyframe key : swing(animation)) {
			if (key.length() > 0.0 && Math.abs(key.endValue().get(PoseCarry.NOTHING) - key.startValue().get(PoseCarry.NOTHING)) > Gait.WHIRL * 20.0F * key.length()) {
				// (a key's time is when it's come to)
				from = Math.min(from, (float) (key.startTime() - key.length()));
				to = Math.max(to, (float) key.startTime());
			}
		}
		return new float[] {from, to};
	}

	private static double most(Keyframe[] keys) {
		double most = 0.0;
		for (Keyframe key : keys) {
			most = Math.max(most, Math.abs(key.endValue().get(PoseCarry.NOTHING)));
		}
		return most;
	}

	/** How an animation turns what its legs hang from about the upright: the bone of them that goes furthest. */
	private Keyframe[] swing(Animation animation) {
		Keyframe[] furthest = {};
		for (Node up = this.trunk; up != null; up = up.parent) {
			for (BoneAnimation moved : animation.boneAnimations()) {
				if (moved.boneName().equals(up.bone.name()) && most(moved.rotationKeyFrames().yKeyframes()) > most(furthest)) {
					furthest = moved.rotationKeyFrames().yKeyframes();
				}
			}
		}
		return furthest;
	}

	private boolean moves(Animation a) {
		for (BoneAnimation moved : a.boneAnimations()) {
			Node bone = this.bones.get(moved.boneName());
			for (Node foot : this.feet) {
				for (Node up = foot; bone != null && up != null; up = up.parent) {
					if (up == bone) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** How far a foot's drawn parts go out from its joint. */
	private float wide(Vector3f at, List<Node> foot) {
		float out = 0.0F;
		for (Node bone : foot) {
			for (Vector3f point : bone.points) {
				Vector3f p = at(bone).transformPosition(new Vector3f(point)).sub(at);
				out = Math.max(out, Math.max(Math.abs(p.x), Math.abs(p.z)));
			}
		}
		return out;
	}

	/** How far out the underside of a foot goes either way, and how far back of its joint the middle of it is. */
	private float[] sole(Vector3f at, List<Node> foot, float tall) {
		float low = lowest(foot) + tall * 0.06F, fore = Float.MAX_VALUE, back = -Float.MAX_VALUE;
		for (Node bone : foot) {
			for (Vector3f point : bone.points) {
				Vector3f p = at(bone).transformPosition(new Vector3f(point));
				if (p.y <= low) {
					fore = Math.min(fore, p.z - at.z);
					back = Math.max(back, p.z - at.z);
				}
			}
		}
		return fore > back ? new float[] {wide(at, foot), 0.0F} : new float[] {Math.max((back - fore) * 0.5F, 0.05F), (back + fore) * 0.5F};
	}

	/** How far under its own feet a wing or its tail may come as it flies (model blocks). */
	private float deepest() {
		float below = 0.0F;
		for (Node[] wing : this.wings) {
			below = Math.max(below, span(wing[0]));
		}
		return Math.max(below, this.tail.length == 0 ? 0.0F : span(this.tail[0][0]));
	}

	/** How far out of a bone's joint it and all that hangs off it go, held out straight. */
	private static float span(Node bone) {
		float far = 0.0F;
		for (Vector3f point : bone.points) {
			far = Math.max(far, point.distance(bone.x, bone.y, bone.z));
		}
		for (Node child : bone.below) {
			far = Math.max(far, span(child) + Vector3f.distance(bone.x, bone.y, bone.z, child.x, child.y, child.z));
		}
		return far;
	}

	/** How high it carries its feet, of the leg's height. */
	float lift() {
		return this.plan.lift;
	}

	/** Whether it steps as its walking animation does. */
	boolean keeps() {
		return this.plan.keeps;
	}

	boolean of(BakedGeoModel model) {
		return this.model == model;
	}

	private Node bone(String name) {
		Node bone = this.bones.get(name);
		if (bone == null) {
			throw new IllegalStateException("no bone " + name);
		}
		return bone;
	}

	/** A tail's or a neck's joints, each with all that hangs off it as far as the next. */
	private Node[][] chain(List<String> names, Skin skin) {
		Node[][] chain = new Node[names.size()][];
		for (int i = 0; i < chain.length; i++) {
			List<Node> all = new ArrayList<>();
			gather(bone(names.get(i)), all);
			if (i + 1 < chain.length) {
				List<Node> rest = new ArrayList<>();
				gather(bone(names.get(i + 1)), rest);
				all.removeAll(rest);
			}
			measure(all, skin);
			chain[i] = all.toArray(Node[]::new);
		}
		return chain;
	}

	private static void gather(Node bone, List<Node> to) {
		to.add(bone);
		for (Node child : bone.below) {
			gather(child, to);
		}
	}

	private Vector3f lowPoint(Node[] wing) {
		Vector3f low = new Vector3f(0.0F, Float.MAX_VALUE, 0.0F);
		for (Node bone : wing) {
			for (Vector3f point : bone.points) {
				Vector3f p = at(bone).transformPosition(new Vector3f(point));
				if (p.y < low.y) {
					low = p;
				}
			}
		}
		return low.y == Float.MAX_VALUE ? joint(wing[0]) : low;
	}

	private static final Vector3f[] NONE = {};
	/** How finely a face is looked over for where its skin is drawn. */
	private static final int FINE = 8, FINEST = 64;
	/** How many ways its furthest drawn points are kept. */
	private static final int WAYS = 14;

	private static float side(GeoVertex a, GeoVertex b) {
		return Mth.sqrt(Mth.square(a.posX() - b.posX()) + Mth.square(a.posY() - b.posY()) + Mth.square(a.posZ() - b.posZ()));
	}

	/** Keeps, for each of these bones, the drawn points that reach furthest each way. */
	private void measure(List<Node> bones, Skin skin) {
		for (Node bone : bones) {
			if (!(bone.bone instanceof CuboidGeoBone boxes) || bone.points != NONE) {
				continue;
			}
			List<Vector3f> kept = new ArrayList<>();
			for (GeoCube cube : boxes.cubes) {
				Matrix4f turn = turned(cube);
				Vector3f[] far = new Vector3f[WAYS];
				float[] most = new float[WAYS];
				for (GeoQuad quad : cube.quads()) {
					if (quad == null) {
						continue;
					}
					GeoVertex[] v = quad.vertices();
					int fine = Mth.clamp(Mth.ceil(Math.max(side(v[0], v[1]), side(v[1], v[2])) * 8.0F), FINE, FINEST);
					float edge = 0.48F / fine;
					for (int i = 0; i <= fine; i++) {
						for (int j = 0; j <= fine; j++) {
							float a = i / (float) fine, b = j / (float) fine, ia = Mth.clamp(a, edge, 1.0F - edge), ib = Mth.clamp(b, edge, 1.0F - edge);
							if (!skin.drawn(mix(v[0].texU(), v[1].texU(), v[2].texU(), v[3].texU(), ia, ib), mix(v[0].texV(), v[1].texV(), v[2].texV(), v[3].texV(), ia, ib))) {
								continue;
							}
							Vector3f p = new Vector3f(mix(v[0].posX(), v[1].posX(), v[2].posX(), v[3].posX(), a, b),
								mix(v[0].posY(), v[1].posY(), v[2].posY(), v[3].posY(), a, b), mix(v[0].posZ(), v[1].posZ(), v[2].posZ(), v[3].posZ(), a, b));
							turn.transformPosition(p);
							for (int c = 0; c < WAYS; c++) {
								// towards each corner, and straight out each way (a pointed fin's tip is at no corner)
								float out = c < 8 ? ((c & 1) == 0 ? p.x : -p.x) + ((c & 2) == 0 ? p.y : -p.y) + ((c & 4) == 0 ? p.z : -p.z) : p.get((c - 8) / 2) * ((c & 1) == 0 ? 1.0F : -1.0F);
								if (far[c] == null || out > most[c]) {
									far[c] = p;
									most[c] = out;
								}
							}
						}
					}
				}
				for (int c = 0; c < WAYS; c++) {
					if (far[c] != null && !kept.contains(far[c])) {
						kept.add(far[c]);
					}
				}
			}
			bone.points = kept.toArray(Vector3f[]::new);
		}
	}

	/** Keeps points all over the drawn skin of a wing's bone: a leg may come through the middle of a web. */
	private static void spread(Node bone, Skin skin) {
		if (!(bone.bone instanceof CuboidGeoBone boxes)) {
			return;
		}
		List<Vector3f> all = new ArrayList<>();
		for (GeoCube cube : boxes.cubes) {
			GeoVertex[] v = null;
			float most = 0.0F;
			for (GeoQuad quad : cube.quads()) {
				float size = quad == null ? 0.0F : side(quad.vertices()[0], quad.vertices()[1]) * side(quad.vertices()[1], quad.vertices()[2]);
				if (size > most) {
					most = size;
					v = quad.vertices();
				}
			}
			Matrix4f turn = turned(cube);
			for (int i = 0; v != null && i < SPREAD * SPREAD; i++) {
				float a = (i / SPREAD + 0.5F) / SPREAD, b = (i % SPREAD + 0.5F) / SPREAD;
				if (skin.drawn(mix(v[0].texU(), v[1].texU(), v[2].texU(), v[3].texU(), a, b), mix(v[0].texV(), v[1].texV(), v[2].texV(), v[3].texV(), a, b))) {
					all.add(turn.transformPosition(new Vector3f(mix(v[0].posX(), v[1].posX(), v[2].posX(), v[3].posX(), a, b),
						mix(v[0].posY(), v[1].posY(), v[2].posY(), v[3].posY(), a, b), mix(v[0].posZ(), v[1].posZ(), v[2].posZ(), v[3].posZ(), a, b))));
				}
			}
		}
		bone.spread = all.toArray(Vector3f[]::new);
		for (Vector3f point : all) {
			bone.lo.min(point);
			bone.hi.max(point);
		}
	}

	private static void box(Node bone) {
		if (!(bone.bone instanceof CuboidGeoBone cuboid)) {
			return;
		}
		List<Box> boxes = new ArrayList<>();
		for (GeoCube cube : cuboid.cubes) {
			Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
			for (GeoQuad quad : cube.quads()) {
				if (quad != null) {
					for (GeoVertex v : quad.vertices()) {
						lo.min(new Vector3f(v.posX(), v.posY(), v.posZ()));
						hi.max(new Vector3f(v.posX(), v.posY(), v.posZ()));
					}
				}
			}
			// (a wing can be in nothing that's as thin as skin)
			if (Math.min(hi.x - lo.x, Math.min(hi.y - lo.y, hi.z - lo.z)) > THIN) {
				boxes.add(new Box(turned(cube), lo, hi));
			}
		}
		bone.boxes = boxes.toArray(Box[]::new);
	}

	/** How a cube is turned within its bone. */
	private static Matrix4f turned(GeoCube cube) {
		PoseStack stack = new PoseStack();
		cube.translateToPivotPoint(stack);
		cube.rotate(stack);
		cube.translateAwayFromPivotPoint(stack);
		return stack.last().pose();
	}

	private static float mix(float a, float b, float c, float d, float s, float t) {
		return (1.0F - s) * (1.0F - t) * a + s * (1.0F - t) * b + s * t * c + (1.0F - s) * t * d;
	}

	/**
	 * Sets the posed body down. {@code gait}: its feet; {@code acting}: how far it's in a move, which keeps any foot it
	 * lifts; {@code low}: the ground at each of the {@link #SPOTS}, over the model's own (model blocks); {@code amount}: how much
	 * it's on the ground at all; {@code over}: how much it's anywhere over it, standing or flying, and may not go through it.
	 */
	void pose(BoneSnapshots snapshots, Gait gait, float acting, float[] low, float amount, float over) {
		begin(snapshots);
		if (gait.sink > 0.001F) {
			for (Node top : this.tops) {
				BoneSnapshot snap = top.snap();
				snap.setTranslateY(snap.getTranslateY() - gait.sink * 16.0F);
			}
		}
		for (int i = 0; i < this.joints.length; i++) {
			WingBoards.turn(this.joints[i].bone, this.joints[i].posed(), this.were[i]);
		}
		round(gait);
		gait.follow();
		if (amount < 1.0F && over > 0.0F) {
			float ground = (low[TAIL] + low[HEAD] + low[LEFT] + low[RIGHT]) * 0.25F;
			gait.climbs = gait.since > 0.0F ? -ground > gait.over + RISING * gait.since : gait.climbs && gait.since == 0.0F;
			if (gait.since != 0.0F) {
				gait.over = -ground;
			}
			for (int i = 0; i < this.homes.length; i++) {
				ready(i, ground, 1.0F - amount * reaches(i, gait) / over, over);
			}
		} else {
			gait.over = 0.0F;
			gait.climbs = false;
		}
		float need = -Float.MAX_VALUE;
		for (int i = 0; i < this.homes.length; i++) {
			need = Math.max(need, leg(i, gait, acting, amount < over ? amount * reaches(i, gait) : amount));
		}
		if (need > -Float.MAX_VALUE) {
			gait.need = Math.max(gait.sink + need, 0.0F);
		}
		if (over > 0.0F) {
			chain(this.tail, low[TAIL], low[TIP], over);
			chain(this.neck, low[HEAD], low[HEAD], over);
			for (int side = 0; side < this.wings.length; side++) {
				wing(this.wings[side], this.sides[side], low[LEFT + (side & 1)], amount, over);
			}
		}
		ease(gait, over > 0.0F ? acting * amount / over : acting);
		if (gait.holds && amount > 0.0F) {
			for (int i = 0; i < this.feet.length; i++) {
				Vector3f at = joint(this.feet[i]);
				gait.seenX[i] = at.x;
				gait.seenZ[i] = at.z;
				// (one up on its toes isn't down: it would be swung over to lie flat)
				gait.seenOver[i] = Math.max(lowest(this.feet[i], this.toes[i]), at.y - this.ankle[i] - TIPTOE * this.homes[i].tall()) - gait.floor[i];
				Quaternionf turn = turned(this.feet[i]).mul(q().set(this.flat[i]).conjugate());
				gait.seenTurn[i] = (float) Math.IEEEremainder(2.0F * (float) Math.atan2(turn.y, turn.w), Mth.TWO_PI);
			}
			gait.seen = true;
		}
	}

	/** Comes to what the ground asks of each joint by degrees, so nothing springs as a move starts, ends or touches down; a walking leg keeps up with its foot. */
	private void ease(Gait gait, float acting) {
		Quaternionf[] were = this.were;
		boolean fresh = gait.moved == null || gait.moved.length != were.length || gait.since < 0.0F;
		if (fresh) {
			gait.moved = new Quaternionf[were.length];
		}
		float soon = 1.0F - (float) Math.exp(-gait.since / SOON), wing = 1.0F - (float) Math.exp(-gait.since / WING_SOON), acts = acting * (2.0F - acting);
		for (int i = 0; i < were.length; i++) {
			Node bone = this.joints[i];
			if (i < this.lifted && !fresh && !bone.turned && Math.abs(gait.moved[i].w) > 0.999999F) {
				// (as it was animated, and as it was last)
				gait.moved[i].identity();
				continue;
			}
			Quaternionf to = WingBoards.turn(bone.bone, bone.snap(), q()).mul(q().set(were[i]).conjugate());
			if (fresh) {
				gait.moved[i] = new Quaternionf(to);
			} else {
				float part;
				if (i >= this.lifted) {
					// (one that's still on its own steps keeps up with its foot, whatever the body does)
					part = gait.climbs ? soon : Mth.lerp(acts * (1.0F - this.held[this.legOf[i]]), 1.0F, soon);
				} else {
					float off = 2.0F * (float) Math.acos(Math.min(Math.abs(gait.moved[i].dot(to)), 1.0F));
					part = Math.min(i >= this.winged ? wing : soon, (i >= this.winged ? WING_SWIFT : SWIFT) * gait.since / Math.max(off, 1.0E-4F));
				}
				Quaternionf now = gait.moved[i].slerp(to, part).normalize();
				WingBoards.set(bone.bone, bone.snap(), q().set(now).mul(were[i]), v());
			}
		}
	}

	/** The nearest bone over all of its hips. */
	private @Nullable Node trunk() {
		for (Node up = this.hips[0].parent; up != null; up = up.parent) {
			boolean all = true;
			for (Node hip : this.hips) {
				all &= above(up, hip);
			}
			if (all) {
				return up;
			}
		}
		return null;
	}

	/** How far its animation has swung the body round over its feet (a tail sweep): they step round after it, from the next frame on. Only for an animation that swings it right round: a sway isn't one. */
	private void round(Gait gait) {
		gait.round = gait.aside = gait.along = 0.0F;
		if (this.trunk == null || !gait.swings) {
			return;
		}
		Quaternionf turn = turned(this.trunk).mul(this.trunkTurn);
		float round = 2.0F * (float) Math.atan2(turn.y, turn.w);
		round = (float) Math.IEEEremainder(round, Mth.TWO_PI);
		float much = Mth.clamp((Math.abs(round) - SWAY) / SWAY, 0.0F, 1.0F);
		if (much > 0.0F) {
			Vector3f at = joint(this.trunk);
			float c = Mth.cos(round), s = Mth.sin(round);
			gait.round = round * much;
			gait.aside = (at.x - this.trunkAt.x * c - this.trunkAt.z * s) * much;
			gait.along = (at.z + this.trunkAt.x * s - this.trunkAt.z * c) * much;
		}
	}

	/** How much of a foot is still the ground's as the body climbs off it or comes down to it (0 to 1): none once it's further down than the leg goes, or it would be stretched after it and then flung back. */
	private float reaches(int i, Gait gait) {
		float near = Mth.clamp(1.0F + gait.y[i] / (this.homes[i].tall() * LEAVES), 0.0F, 1.0F);
		return near * near * (3.0F - 2.0F * near);
	}

	/** Sets one leg, and says how far it falls short of the ground (less than nothing where it has some to spare). */
	private float leg(int i, Gait gait, float acting, float amount) {
		Node hip = this.hips[i], knee = this.knees[i], foot = this.feet[i];
		Vector3f clip = joint(foot);
		float weight = gait.weight * amount;
		this.held[i] = 1.0F;
		if (acting > 0.0F) {
			// a move that leaves this foot where it stands leaves it to its steps
			float c = Mth.cos(gait.round), s = Mth.sin(gait.round), x0 = clip.x - gait.aside, z0 = clip.z - gait.along;
			float off = Mth.sqrt(Mth.square(x0 * c - z0 * s - this.rest[i].x) + Mth.square(clip.y - this.rest[i].y) + Mth.square(x0 * s + z0 * c - this.rest[i].z)) / this.homes[i].tall();
			float x = 1.0F - Mth.clamp((off - 0.06F) / 0.14F, 0.0F, 1.0F);
			this.held[i] = x * x * (3.0F - 2.0F * x);
			weight *= Mth.lerp(acting, 1.0F, this.held[i]);
		}
		if (amount <= 0.0F) {
			return -Float.MAX_VALUE;
		}
		gait.seenLift[i] = clip.y - this.rest[i].y;
		float spot = gait.spot[i];
		weight = Math.max(weight, Math.min(gait.place[i], spot));
		this.held[i] = Math.max(this.held[i], spot);
		spot = Math.max(spot, weight);
		if (weight > 0.0F) {
			// (a walking leg bends from its animation's own step, which keeps time with its feet; its toes lie as it stands)
			stand(i, weight, weight * (1.0F - gait.going));
		}
		Quaternionf set = q().rotationY(gait.turn[i]).rotateX(-gait.droop[i]).mul(this.flat[i]);
		Quaternionf turn = turned(foot).slerp(set, weight);
		Vector3f to = v().set(Mth.lerp(spot, clip.x, gait.x[i]), Mth.lerp(weight, clip.y + gait.y[i] * amount, gait.y[i] + this.ankle[i]), Mth.lerp(spot, clip.z, gait.z[i]));
		if (hip == foot) {
			swing(i, hip, to, gait.y[i], weight);
			return -Float.MAX_VALUE;
		}
		if (gait.lands) {
			to.y -= Math.max(lowest(foot, this.toes[i]) - gait.y[i], 0.0F) * amount * (1.0F - weight);
		}
		float spare = gait.up[i] || weight < 0.5F ? -Float.MAX_VALUE : shortOf(hip, knee, foot, to);
		reach(hip, knee, foot, to, this.homes[i].tall());
		turn(foot, turn);
		if (weight < 0.999F || gait.droop[i] > 0.0F) {
			// the toes of a foot that isn't flat stay over the ground
			float under = gait.y[i] * amount - lowest(foot, this.toes[i]);
			if (under > 0.001F) {
				to.y += under * (weight > 0.5F ? 1.0F : amount);
				reach(hip, knee, foot, to, this.homes[i].tall());
				turn(foot, turn);
			}
		}
		// (one in the air only needs to clear what's under it, not its own sole)
		heel(i, gait, (gait.up[i] ? Math.min(gait.y[i], 0.0F) : gait.y[i]) * amount, to, turn);
		return spare;
	}

	/** A flying dragon's leg comes down to how it stands as the ground nears, so it's there when it lands, and its foot stays over the ground. */
	private void ready(int i, float ground, float flies, float over) {
		Node hip = this.hips[i], foot = this.feet[i];
		float near = Mth.clamp(1.0F + ground / this.homes[i].tall(), 0.0F, 1.0F), part = near * near * (3.0F - 2.0F * near) * flies * over;
		if (hip == foot) {
			return;
		}
		if (part > 0.0F) {
			Vector3f to = joint(foot).lerp(this.rest[i], part);
			stand(i, part, part);
			Quaternionf turn = turned(foot).slerp(this.flat[i], part);
			reach(hip, this.knees[i], foot, to, this.homes[i].tall());
			turn(foot, turn);
		}
		float under = ground - lowest(foot, this.toes[i]);
		if (under > 0.001F) {
			Quaternionf lies = turned(foot);
			Vector3f to = joint(foot);
			to.y += under * over;
			reach(hip, this.knees[i], foot, to, this.homes[i].tall());
			turn(foot, lies);
		}
	}

	/** Stands a leg's heel up where it would be under the ground, its foot staying where it is; by degrees, as the foot is picked up. */
	private void heel(int i, Gait gait, float ground, Vector3f to, Quaternionf lies) {
		Node heel = this.heels[i];
		if (heel == null) {
			return;
		}
		float most = gait.since < 0.0F ? HEELS * HEEL_MOST : gait.heel[i] + HEEL_SWIFT * gait.since, by = 0.0F;
		for (int n = 0; n < HEELS && by < most; n++) {
			Vector3f low = v();
			float under = ground - lowest(heel, low), x = low.x - joint(heel).x, z = low.z - joint(heel).z, far = Mth.sqrt(x * x + z * z);
			if (under < SLIGHT || far < SLIGHT) {
				break;
			}
			float turn = Math.min(Math.min(under / far, HEEL_MOST), most - by);
			by += turn;
			turn(heel, q().rotationAxis(turn, -z / far, 0.0F, x / far).mul(turned(heel)));
			reach(this.hips[i], this.knees[i], this.feet[i], to, this.homes[i].tall());
			turn(this.feet[i], lies);
		}
		gait.heel[i] = by;
	}

	/** Turns a leg's joints part of the way to how they stand, those it bends at by {@code bends}. */
	private void stand(int i, float part, float bends) {
		for (int t = 0; t < this.limb[i].length; t++) {
			float stands = this.bending[i][t] ? bends : part;
			if (stands <= 0.0F) {
				continue;
			}
			BoneSnapshot snap = this.limb[i][t].snap();
			float[] to = this.limbTurns[i];
			snap.setRotation(toward(stands, snap.getRotX(), to[t * 3]), toward(stands, snap.getRotY(), to[t * 3 + 1]), toward(stands, snap.getRotZ(), to[t * 3 + 2]));
			this.limb[i][t].moved();
		}
	}

	private static boolean above(Node bone, Node foot) {
		for (Node up = foot.parent; up != null; up = up.parent) {
			if (up == bone) {
				return true;
			}
		}
		return false;
	}

	/** Part of the way from one angle to another, the short way round. */
	private static float toward(float part, float from, float to) {
		float by = to - from;
		return from + part * (Math.abs(by) <= Mth.PI ? by : by - Mth.TWO_PI * Math.round(by / Mth.TWO_PI));
	}

	private float shortOf(Node hip, Node knee, Node foot, Vector3f to) {
		Vector3f h = joint(hip), k = joint(knee);
		float whole = (h.distance(k) + k.distance(joint(foot))) * 0.99F, across = Mth.square(to.x - h.x) + Mth.square(to.z - h.z);
		return h.y - to.y - Mth.sqrt(Math.max(whole * whole - across, 0.0F));
	}

	/** A leg of one piece swings from the hip so its foot is as far forward and across as it should be, drawn up or let down to the ground. */
	private void swing(int i, Node hip, Vector3f to, float ground, float weight) {
		Vector3f at = joint(hip), down = v().set(to.x - at.x, 0.0F, to.z - at.z).mul(weight);
		float tall = Math.max(at.y, 0.1F);
		turn(hip, q().rotationTo(v().set(0.0F, -1.0F, 0.0F), v().set(down.x, -tall, down.z).normalize()).mul(turned(hip).slerp(this.flat[i], weight)));
		float off = Mth.clamp(ground - lowest(hip, this.toes[i]), -tall * 0.35F, tall * 0.5F) * weight;
		BoneSnapshot snap = hip.snap();
		snap.setTranslateY(snap.getTranslateY() + off * 16.0F);
		hip.moved();
	}

	/** Bends a leg at the knee and turns it at the hip so its foot's joint comes to {@code to}, or as near as it reaches. */
	private void reach(Node hip, Node knee, Node foot, Vector3f to, float tall) {
		Vector3f h = joint(hip), k = joint(knee), a = joint(foot);
		Vector3f up = v().set(h).sub(k), down = v().set(a).sub(k), axis = v().set(up).cross(down);
		float thigh = up.length(), shin = down.length();
		if (thigh < 1.0E-4F || shin < 1.0E-4F || axis.lengthSquared() < 1.0E-10F) {
			return;
		}
		// never folded up past the hip: it would turn over
		to.y = Math.min(to.y, h.y - tall * 0.2F);
		float far = Mth.clamp(h.distance(to), Math.abs(thigh - shin) * 1.02F + 1.0E-3F, (thigh + shin) * 0.995F);
		float bent = up.angle(down), want = (float) Math.acos(Mth.clamp((thigh * thigh + shin * shin - far * far) / (2.0F * thigh * shin), -1.0F, 1.0F));
		turn(knee, q().rotationAxis(want - bent, axis.normalize()).mul(turned(knee)));
		Vector3f now = joint(foot).sub(h), aim = v().set(to).sub(h);
		if (now.lengthSquared() > 1.0E-8F && aim.lengthSquared() > 1.0E-8F) {
			turn(hip, q().rotationTo(now, aim).mul(turned(hip)));
		}
	}

	/** Lifts a tail or a neck joint by joint, root to tip, as far as it and the next joint along need to clear the ground. */
	private void chain(Node[][] chain, float near, float far, float amount) {
		// the way each joint lies, so it's only ever turned up and never over
		Vector3f[] ways = this.lies;
		for (int i = 0; i < chain.length; i++) {
			Vector3f way = i + 1 < chain.length ? joint(chain[i + 1][0]).sub(joint(chain[i][0])) : v();
			float up = Math.abs(way.y);
			way.y = 0.0F;
			if (way.length() < Math.max(up * 0.3F, 0.02F)) {
				way.set(i > 0 ? ways[i - 1] : v().set(0.0F, 0.0F, chain == this.tail ? 1.0F : -1.0F));
			}
			ways[i].set(way.normalize());
		}
		// its lowest point is brought up by every joint before it, each as far as it has a say in it: the whole chain bows, no one joint of it breaks
		for (int n = 0; n < BOWS; n++) {
			float most = 0.0F;
			int at = 0;
			Vector3f low = v();
			for (int i = 0; i < chain.length; i++) {
				float ground = Mth.lerp(Mth.clamp(2.0F * i / chain.length - 1.0F, 0.0F, 1.0F), near, far) + CLEAR;
				for (Node bone : chain[i]) {
					if (bone.points.length == 0) {
						continue;
					}
					Matrix4f m = at(bone);
					for (Vector3f point : bone.points) {
						float under = ground - (m.m01() * point.x + m.m11() * point.y + m.m21() * point.z + m.m31());
						if (under > most) {
							most = under;
							at = i;
							m.transformPosition(point, low);
						}
					}
				}
			}
			if (most <= 0.0F) {
				return;
			}
			float[] says = this.says;
			float all = GIVES * GIVES;
			for (int i = 0; i <= at; i++) {
				Vector3f from = joint(chain[i][0]);
				says[i] = Math.max((low.x - from.x) * ways[i].x + (low.z - from.z) * ways[i].z, 0.0F);
				all += says[i] * says[i];
			}
			for (int i = at; i >= 0; i--) {
				Node root = chain[i][0];
				if (says[i] > 0.0F) {
					turn(root, q().rotationAxis(Math.min(most * says[i] / all, TURN_MOST) * amount, v().set(ways[i]).cross(0.0F, 1.0F, 0.0F).normalize()).mul(turned(root)));
				}
			}
		}
	}

	/**
	 * Holds a wing off what it would pass through: the ground, the body's middle plane (the other wing is over it), and its
	 * body, legs and tail. What's furthest into each of them is brought out by the wing's root and the joint after it, each
	 * as far as it has a say in it, so the wing keeps its shape.
	 */
	private void wing(Node[] wing, float side, float ground, float amount, float over) {
		Node root = wing[0];
		Matrix4f body = at(root.parent);
		Vector3f out = v().set(body.m00(), body.m01(), body.m02()).normalize(side), up = v().set(0.0F, 1.0F, 0.0F), p = v(), lowest = v(), furthest = v(), deepest = v();
		float middle = body.m30() * out.x + body.m31() * out.y + body.m32() * out.z + CLEAR;
		int near = 0;
		for (int i = 0; amount > 0.0F && i < this.blocks.length; i++) {
			Node block = this.blocks[i];
			Matrix4f at = at(block);
			boolean turned = false;
			for (Box box : block.boxes) {
				at.transformPosition(box.middle, box.at);
				if (box.at.dot(out) + box.reach < middle) {
					continue;
				}
				if (!turned) {
					this.back.set(at).invert();
					turned = true;
				}
				box.in.set(box.back).mul(this.back).transformDirection(out, box.way);
				this.near[near++] = box;
			}
		}
		for (int n = 0; n < HOLDS; n++) {
			// under the ground, past the middle, in the body: what's furthest in each of them
			float under = SLIGHT, across = SLIGHT, in = SLIGHT;
			Node low = null, past = null, inside = null;
			for (Node bone : wing) {
				if (bone.points.length == 0) {
					continue;
				}
				Matrix4f at = at(bone);
				// (how far up and how far out a point of it is, straight from its own space)
				float y = ground + CLEAR - at.m31(), x = middle - out.x * at.m30() - out.y * at.m31() - out.z * at.m32();
				float ox = out.x * at.m00() + out.y * at.m01() + out.z * at.m02(), oy = out.x * at.m10() + out.y * at.m11() + out.z * at.m12(), oz = out.x * at.m20() + out.y * at.m21() + out.z * at.m22();
				for (Vector3f point : bone.points) {
					float down = y - at.m01() * point.x - at.m11() * point.y - at.m21() * point.z, off = x - ox * point.x - oy * point.y - oz * point.z;
					if (down > under) {
						under = down;
						low = bone;
						at.transformPosition(point, lowest);
					}
					if (off > across && amount > 0.0F) {
						across = off;
						past = bone;
						at.transformPosition(point, furthest);
					}
				}
				// (its root grows out of the body)
				if (bone == root || bone.spread.length == 0) {
					continue;
				}
				Matrix4f back = at.invertAffine(this.back);
				float size = Mth.sqrt(at.m00() * at.m00() + at.m01() * at.m01() + at.m02() * at.m02());
				for (int b = 0; b < near; b++) {
					// where the box is from the web: most are nowhere near it
					Box box = this.near[b];
					Vector3f centre = back.transformPosition(box.at, this.centre);
					float reach = box.reach / size;
					if (centre.x < bone.lo.x - reach || centre.y < bone.lo.y - reach || centre.z < bone.lo.z - reach
						|| centre.x > bone.hi.x + reach || centre.y > bone.hi.y + reach || centre.z > bone.hi.z + reach) {
						continue;
					}
					boolean known = false;
					for (Vector3f point : bone.spread) {
						if (point.distanceSquared(centre) >= reach * reach) {
							continue;
						}
						if (!known) {
							box.in.mul(at, this.into);
							known = true;
						}
						float far = box.leave(this.into.transformPosition(point, p));
						if (far > 0.0F && far + CLEAR > in) {
							in = far + CLEAR;
							inside = bone;
							at.transformPosition(point, deepest);
						}
					}
				}
			}
			if (low == null && past == null && inside == null) {
				return;
			}
			hold(root, low, lowest, up, under, over);
			if (across >= in) {
				hold(root, past, furthest, out, across, amount);
			} else {
				hold(root, inside, deepest, out, in, amount);
			}
		}
	}

	/** Brings a point of a wing {@code far} along {@code way}. */
	private void hold(Node root, @Nullable Node of, Vector3f point, Vector3f way, float far, float amount) {
		if (of == null) {
			return;
		}
		float all = GIVES * GIVES;
		for (Node joint = of; joint != root.parent; joint = joint.parent) {
			if (joint == root || joint.parent == root) {
				all += lever(joint, point, way).lengthSquared();
			}
		}
		for (Node joint = of; joint != root.parent; joint = joint.parent) {
			if (joint == root || joint.parent == root) {
				Vector3f axis = lever(joint, point, way);
				float say = axis.length();
				if (say > 1.0E-4F) {
					turn(joint, q().rotationAxis(Math.min(far * say / all, HOLD_MOST) * amount, axis.div(say)).mul(turned(joint)));
				}
			}
		}
	}

	/** What turning {@code joint} does to a point, along {@code way}: the line it turns about, as long as it has a say in it. */
	private Vector3f lever(Node joint, Vector3f point, Vector3f way) {
		return v().set(point).sub(joint(joint)).cross(way);
	}

	/** One box of its body, its tail or a leg, with the way back into its own space. */
	private static final class Box {
		final Matrix4f back;
		final Vector3f lo, hi, middle;
		/** How far its corners are from its middle. */
		final float reach;
		/** As it's posed: the way into it, which way is out in there, and where its middle is. */
		final Matrix4f in = new Matrix4f();
		final Vector3f way = new Vector3f(), at = new Vector3f();

		Box(Matrix4f turn, Vector3f lo, Vector3f hi) {
			this.back = new Matrix4f(turn).invert();
			this.lo = lo;
			this.hi = hi;
			this.middle = turn.transformPosition(new Vector3f(lo).add(hi).mul(0.5F));
			this.reach = lo.distance(hi) * 0.5F;
		}

		/** How far a point inside goes along {@link #way} before it's out, or 0 outside. */
		float leave(Vector3f p) {
			if (p.x <= this.lo.x || p.y <= this.lo.y || p.z <= this.lo.z || p.x >= this.hi.x || p.y >= this.hi.y || p.z >= this.hi.z) {
				return 0.0F;
			}
			float far = Float.MAX_VALUE;
			for (int i = 0; i < 3; i++) {
				float w = this.way.get(i);
				if (Math.abs(w) > 1.0E-4F) {
					far = Math.min(far, ((w > 0.0F ? this.hi : this.lo).get(i) - p.get(i)) / w);
				}
			}
			return far;
		}
	}

	private float lowest(List<Node> bones) {
		float low = Float.MAX_VALUE;
		for (Node bone : bones) {
			low = Math.min(low, lowest(bone));
		}
		return low;
	}

	private float lowest(Node foot, Node[] toes) {
		float low = lowest(foot);
		for (Node toe : toes) {
			low = Math.min(low, lowest(toe));
		}
		return low;
	}

	/** How low a bone is, and ({@code where}) at which of its points. */
	private float lowest(Node bone, Vector3f where) {
		float low = Float.MAX_VALUE;
		Matrix4f at = at(bone);
		for (Vector3f p : bone.points) {
			float y = at.m01() * p.x + at.m11() * p.y + at.m21() * p.z + at.m31();
			if (y < low) {
				low = y;
				at.transformPosition(p, where);
			}
		}
		return low;
	}

	private float lowest(Node bone) {
		float low = Float.MAX_VALUE;
		if (bone.points.length > 0) {
			Matrix4f at = at(bone);
			for (Vector3f p : bone.points) {
				low = Math.min(low, at.m01() * p.x + at.m11() * p.y + at.m21() * p.z + at.m31());
			}
		}
		return low;
	}

	/** A vector to work with till the next pose, at nothing. */
	private Vector3f v() {
		if (this.vectorsUsed == this.vectors.length) {
			this.vectors = Arrays.copyOf(this.vectors, this.vectors.length * 2 + 64);
			for (int i = this.vectorsUsed; i < this.vectors.length; i++) {
				this.vectors[i] = new Vector3f();
			}
		}
		return this.vectors[this.vectorsUsed++].zero();
	}

	/** A turn to work with till the next pose, of nothing. */
	private Quaternionf q() {
		if (this.turnsUsed == this.turns.length) {
			this.turns = Arrays.copyOf(this.turns, this.turns.length * 2 + 64);
			for (int i = this.turnsUsed; i < this.turns.length; i++) {
				this.turns[i] = new Quaternionf();
			}
		}
		return this.turns[this.turnsUsed++].identity();
	}

	/** Where a bone's joint is now (model blocks). */
	private Vector3f joint(Node bone) {
		return at(bone).transformPosition(v().set(bone.x, bone.y, bone.z));
	}

	/** Which way a bone lies now, in the model's own space. */
	private Quaternionf turned(Node bone) {
		return at(bone).getUnnormalizedRotation(q());
	}

	private void turn(Node bone, Quaternionf to) {
		Quaternionf parent = bone.parent == null ? q() : turned(bone.parent).conjugate();
		WingBoards.set(bone.bone, bone.snap(), parent.mul(to), v());
		bone.turned = true;
		bone.moved();
	}

	/** A bone's whole place as GeckoLib lays it, for the snapshots as they are. */
	private Matrix4f at(Node bone) {
		if (bone.laid) {
			return bone.at;
		}
		BoneSnapshot snap = bone.posed();
		if (bone.parent == null) {
			bone.at.identity();
		} else {
			bone.at.set(at(bone.parent));
		}
		bone.at.translate(bone.x - snap.getTranslateX() / 16.0F, bone.y + snap.getTranslateY() / 16.0F, bone.z + snap.getTranslateZ() / 16.0F)
			.rotateZYX(bone.bone.baseRotZ() + snap.getRotZ(), bone.bone.baseRotY() + snap.getRotY(), bone.bone.baseRotX() + snap.getRotX())
			.scale(snap.getScaleX(), snap.getScaleY(), snap.getScaleZ()).translate(-bone.x, -bone.y, -bone.z);
		bone.laid = true;
		return bone.at;
	}

	/** One bone of it: where it lies now, and what's drawn of it. */
	private final class Node {
		final GeoBone bone;
		final @Nullable Node parent;
		final Node[] below;
		/** Its pivot (model blocks). */
		final float x, y, z;
		/** Where it lies, if {@link #laid}; then so are all it hangs from. */
		final Matrix4f at = new Matrix4f();
		boolean laid;
		/** It's been turned for the ground or for what it would pass through. */
		boolean turned;
		@Nullable BoneSnapshot snap;
		private final BoneSnapshot still;
		/** Its furthest-out drawn points, in its own space, if it may touch the ground. */
		Vector3f[] points = NONE;
		/** Points all over its drawn skin, if it's of a wing. */
		Vector3f[] spread = NONE;
		/** From where to where those go. */
		final Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
		/** The boxes it's built of, if a wing is held off it. */
		Box[] boxes = {};

		Node(GeoBone bone, @Nullable Node parent, Node[] below) {
			this.bone = bone;
			this.parent = parent;
			this.below = below;
			this.still = BoneSnapshot.create(bone);
			this.x = bone.pivotX() / 16.0F;
			this.y = bone.pivotY() / 16.0F;
			this.z = bone.pivotZ() / 16.0F;
		}

		BoneSnapshot snap() {
			if (this.snap == null) {
				this.snap = Grounding.this.snapshots.get(this.bone);
			}
			return this.snap;
		}

		/** How it's posed, to look at only: a bone nothing has moved stands as it's built, and needs none of its own. */
		BoneSnapshot posed() {
			return this.snap != null || this.bone.frameSnapshot != null ? snap() : this.still;
		}

		/** It and all that hangs off it lie elsewhere now. */
		void moved() {
			if (this.laid) {
				this.laid = false;
				for (Node child : this.below) {
					child.moved();
				}
			}
		}
	}

	/** What to set down of each GeckoLib dragon, by its model's name; null for one we don't know. */
	static @Nullable Plan plan(String model) {
		return switch (model) {
			case "fire_dragon" -> new Plan(List.of(new Leg("mano_r", "mano1", "mano2"), new Leg("mano_r2", "mano3", "mano4"),
				new Leg("leftPata", "pata2", "pata3"), new Leg("rightPata", "pata5", "pata6")),
				List.of("cola0", "cola1", "cola2", "cola3", "cola4", "cososcola"), List.of("cuello1", "cuello2", "HEAD"), List.of("leftAla", "righAla"));
			case "aether_dragon" -> new Plan(List.of(new Leg("leg_front_left", "leg_front_left2", "leg_front_left_hand"),
				new Leg("leg_front_right3", "leg_front_right4", "leg_front_right_hand"), new Leg("leg_back_left", "leg_back_left2", "leg_back_foot"),
				new Leg("leg_back_right4", "leg_back_right5", "leg_back_foot2")),
				List.of("tail2", "tail3", "tail4", "tail5"), List.of("neck", "neck2", "neck3", "head"), List.of("wing_left_master", "wing_right_master"));
			case "aetherion" -> new Plan(true, 0.08F, false, four("left_front_", "right_front_", "left_hind_", "right_hind_", "leg", "shin", "foot"),
				List.of("tail0", "tail1", "tail2", "tail3", "tail4", "tail5", "tail6"), List.of("neck0", "neck1", "neck2", "neck3", "head"), List.of());
			case "saints/ignivorus" -> new Plan(true, Gait.LIFT, true, List.of(new Leg("leftfrontleg", "leftfrontknee2", "leftfrontankle2"), new Leg("rightfrontleg", "rightfrontknee2", "rightfrontankle2"),
				new Leg("leftbackleg", "leftbackknee", "leftbackfeet"), new Leg("rightbackleg", "rightbackknee", "rightbackfeet")),
				List.of("tail1", "tail2", "tail3", "tail4"), List.of("neck1", "neck2", "neck3", "neck4", "head"), List.of("leftwing", "rightwing"));
			case "saints/raevyx" -> new Plan(two("leftleg", "leftankle", "leftfeet"),
				List.of("tail1", "tail2", "tail3", "tail4", "tail5"), List.of("neck1", "neck2", "neck3", "head"), List.of("leftwing", "rightwing"));
			case "saints/sylvestria" -> new Plan(false, Gait.LIFT, false, two("leftleg", "leftknee", "leftfoot"),
				List.of("tail1", "tail2", "tail3"), List.of("neck1", "head"), List.of("leftwing", "rightwing"));
			case "saints/baby_sylvestria" -> new Plan(two("left_leg", "left_leg", "left_leg"), List.of(), List.of("head"), List.of());
			case "saints/baby_ignivorus" -> new Plan(List.of(new Leg("leftfrontleg", "leftfrontleg", "leftfrontleg"), new Leg("rightfrontleg", "rightfrontleg", "rightfrontleg"),
				new Leg("lefthindleg", "lefthindleg", "lefthindleg"), new Leg("righthindleg", "righthindleg", "righthindleg")),
				List.of("tail1", "tail2", "tail3"), List.of("neck1", "neck2", "head"), List.of("leftwing", "rightwing"));
			case "saints/stegonaut" -> new Plan(List.of(new Leg("leftfrontleg", "leftfrontfemur", "leftfrontfeet"), new Leg("rightfrontleg", "rightfrontfemur", "rightfrontfeet"),
				new Leg("leftbackleg", "leftbackknee", "leftbackfeet"), new Leg("rightbackleg", "rightbackknee", "rightbackfeet")),
				List.of("tail1", "tail2", "tail3", "tail4"), List.of("neck1", "neck2", "head"), List.of());
			case "saints/atroxiia" -> new Plan(two("leftbicep", "leftforearm", "lefthand"),
				List.of("tail1", "tail2", "tail3", "tail4", "tail5", "tail6", "tailtip"), List.of("neck1", "neck2", "head"), List.of());
			case "saints/varasuchus" -> new Plan(List.of(new Leg("leftfrontleg", "leftfrontthigh", "leftfrontfeet"), new Leg("rightfrontleg", "rightfrontthigh", "rightfrontfeet"),
				new Leg("leftbackleg", "leftbackthigh", "leftbackfeet"), new Leg("rightbackleg", "rightbackthigh", "rightbackfeet")),
				List.of("tail1", "tail2", "tail3", "tail4"), List.of("neck1", "neck2", "neck3", "head"), List.of());
			default -> null;
		};
	}

	private static List<Leg> two(String hip, String knee, String foot) {
		return List.of(new Leg(hip, knee, foot), new Leg(hip.replace("left", "right"), knee.replace("left", "right"), foot.replace("left", "right")));
	}

	private static List<Leg> four(String frontLeft, String frontRight, String backLeft, String backRight, String hip, String knee, String foot) {
		List<Leg> legs = new ArrayList<>();
		for (String corner : new String[] {frontLeft, frontRight, backLeft, backRight}) {
			legs.add(new Leg(corner + hip, corner + knee, corner + foot));
		}
		return legs;
	}
}
