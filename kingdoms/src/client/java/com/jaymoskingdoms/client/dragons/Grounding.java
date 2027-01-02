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

	/** A body's legs (left, right; the front pair first), and the bones its tail, neck and wings grow from, root to tip; {@code keeps}: it steps as its walking animation does (one whose hops don't suit it takes its own steps); {@code lift}: how high it carries its feet, of the leg's height. */
	record Plan(boolean keeps, float lift, List<Leg> legs, List<String> tail, List<String> neck, List<String> wings) {
		Plan(List<Leg> legs, List<String> tail, List<String> neck, List<String> wings) {
			this(true, Gait.LIFT, legs, tail, neck, wings);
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
	/** How far off the ground a tail, a head or a wing is kept (model pixels), the furthest a joint turns for it, and a wing leans off a leg (radians). */
	static final float CLEAR = 0.5F / 16.0F, TURN_MOST = 1.0F, ASIDE_MOST = 0.3F, STEEP = 1.2F;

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
	/** The most a tail, neck or wing joint is turned for the ground in a tick (radians): where the way up changes sides it goes over by degrees. */
	static final float SWIFT = 0.25F;

	final BakedGeoModel model;
	private final Map<String, Node> bones = new HashMap<>();
	private final Node[] all, tops;
	private final Plan plan;
	final Gait.Home[] homes;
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
	/** Each leg's bones but its foot's own, and how they stand: its steps bend it from there. */
	private final Node[][] limb;
	private final float[][] limbTurns;
	/** Which of them bend with its steps (the rest are its toes). */
	private final boolean[][] bending;
	/** Each joint of its tail, neck and wings: its bone first, then all that hangs off it as far as the next joint. */
	private final Node[][] tail, neck, wings;
	/** The upper bones of its legs. */
	private final List<Node> thighs = new ArrayList<>();

	/** Every joint that's turned for the ground: tail, neck and wings first ({@link #lifted} of them), then the legs. */
	private final Node[] joints;
	private final int lifted;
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
	private final List<Vector3f> skin = new ArrayList<>();
	private final Matrix4f back = new Matrix4f(), in = new Matrix4f();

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
		for (int i = 0; i < this.wings.length; i++) {
			List<Node> all = new ArrayList<>();
			gather(bone(plan.wings.get(i)), all);
			measure(all, skin);
			this.wings[i] = all.toArray(Node[]::new);
		}
		if (!plan.wings.isEmpty()) {
			for (int i = 0; i < n; i++) {
				for (Node limb : this.limb[i]) {
					if (!List.of(this.toes[i]).contains(limb)) {
						this.thighs.add(limb);
						box(limb);
					}
				}
			}
		}
		List<Node> joints = new ArrayList<>();
		for (Node[][] chain : new Node[][][] {this.tail, this.neck, this.wings}) {
			for (Node[] joint : chain) {
				joints.add(joint[0]);
			}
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
			node.laid = false;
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

	private void box(Node bone) {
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
			boxes.add(new Box(new Matrix4f(turned(cube)).invert(), lo, hi));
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
	 * it's on the ground at all.
	 */
	void pose(BoneSnapshots snapshots, Gait gait, float acting, float[] low, float amount) {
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
		float need = -Float.MAX_VALUE;
		for (int i = 0; i < this.homes.length; i++) {
			need = Math.max(need, leg(i, gait, acting, amount));
		}
		if (need > -Float.MAX_VALUE) {
			gait.need = Math.max(gait.sink + need, 0.0F);
		}
		if (amount > 0.0F) {
			chain(this.tail, low[TAIL], low[TIP], amount);
			chain(this.neck, low[HEAD], low[HEAD], amount);
			for (int side = 0; side < this.wings.length; side++) {
				aside(this.wings[side], amount);
				lift(this.wings[side], lies(this.wings[side]), low[LEFT + (side & 1)], amount);
			}
		}
		ease(gait, acting);
	}

	/** Comes to what the ground asks of each joint by degrees, so nothing springs as a move starts, ends or touches down; a walking leg keeps up with its foot. */
	private void ease(Gait gait, float acting) {
		Quaternionf[] were = this.were;
		boolean fresh = gait.moved == null || gait.moved.length != were.length || gait.since < 0.0F;
		if (fresh) {
			gait.moved = new Quaternionf[were.length];
		}
		float soon = 1.0F - (float) Math.exp(-gait.since / SOON), acts = acting * (2.0F - acting);
		for (int i = 0; i < were.length; i++) {
			Node bone = this.joints[i];
			Quaternionf to = WingBoards.turn(bone.bone, bone.snap(), q()).mul(q().set(were[i]).conjugate());
			if (fresh) {
				gait.moved[i] = new Quaternionf(to);
			} else {
				float part;
				if (i >= this.lifted) {
					// (one that's still on its own steps keeps up with its foot, whatever the body does)
					part = Mth.lerp(acts * (1.0F - this.held[this.legOf[i]]), 1.0F, soon);
				} else {
					float off = 2.0F * (float) Math.acos(Math.min(Math.abs(gait.moved[i].dot(to)), 1.0F));
					part = Math.min(soon, SWIFT * gait.since / Math.max(off, 1.0E-4F));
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
		if (weight > 0.0F) {
			// (a walking leg bends from its animation's own step, which keeps time with its feet; its toes lie as it stands)
			for (int t = 0; t < this.limb[i].length; t++) {
				float stands = this.bending[i][t] ? weight * (1.0F - gait.going) : weight;
				if (stands <= 0.0F) {
					continue;
				}
				BoneSnapshot snap = this.limb[i][t].snap();
				float[] to = this.limbTurns[i];
				snap.setRotation(toward(stands, snap.getRotX(), to[t * 3]), toward(stands, snap.getRotY(), to[t * 3 + 1]), toward(stands, snap.getRotZ(), to[t * 3 + 2]));
				this.limb[i][t].moved();
			}
		}
		Quaternionf set = q().rotationY(gait.turn[i]).rotateX(-gait.droop[i]).mul(this.flat[i]);
		Quaternionf turn = turned(foot).slerp(set, weight);
		Vector3f to = v().set(Mth.lerp(weight, clip.x, gait.x[i]), Mth.lerp(weight, clip.y + gait.y[i] * amount, gait.y[i] + this.ankle[i]), Mth.lerp(weight, clip.z, gait.z[i]));
		if (hip == foot) {
			swing(i, hip, to, gait.y[i], weight);
			return -Float.MAX_VALUE;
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
		return spare;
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

	/** Which way a wing goes from its root, over the ground. */
	private Vector3f lies(Node[] wing) {
		Vector3f from = joint(wing[0]), way = v(), p = v();
		for (Node bone : wing) {
			Matrix4f at = at(bone);
			for (Vector3f point : bone.points) {
				way.add(at.transformPosition(point, p).sub(from));
			}
		}
		way.y = 0.0F;
		return way.lengthSquared() < 1.0E-6F ? way.set(from.x < 0.0F ? -1.0F : 1.0F, 0.0F, 0.0F) : way.normalize();
	}

	private void lift(Node[] wing, Vector3f way, float ground, float amount) {
		Vector3f p = v();
		for (int again = 0; again < 2; again++) {
			Vector3f from = joint(wing[0]);
			float most = 0.0F;
			for (Node bone : wing) {
				Matrix4f at = at(bone);
				for (Vector3f point : bone.points) {
					float y = at.m01() * point.x + at.m11() * point.y + at.m21() * point.z + at.m31();
					if (ground + CLEAR - y > 0.0F) {
						most = worse(from, at.transformPosition(point, p), way, ground + CLEAR - y, most);
					}
				}
			}
			// turned up about the level line across it
			Vector3f across = v().set(way).cross(0.0F, 1.0F, 0.0F);
			if (most <= 0.0F || across.lengthSquared() < 1.0E-8F) {
				return;
			}
			turn(wing[0], q().rotationAxis(Math.min((float) Math.atan(most), TURN_MOST) * amount, across.normalize()).mul(turned(wing[0])));
			if (amount < 1.0F) {
				return;
			}
		}
	}

	/** The steeper of the turns that bring two points up out of the ground. */
	private static float worse(Vector3f from, Vector3f p, Vector3f way, float under, float most) {
		float turn = under / Math.max((p.x - from.x) * way.x + (p.z - from.z) * way.z, 0.05F);
		// (a point right under the joint can't be turned up out of the ground)
		turn *= 1.0F - Mth.clamp((turn - STEEP) / STEEP, 0.0F, 1.0F);
		return Math.max(turn, most);
	}

	/** Leans a wing out from the root, off the legs it would pass through. */
	private void aside(Node[] wing, float amount) {
		Vector3f from = joint(wing[0]);
		float out = from.x < 0.0F ? -1.0F : 1.0F, most = 0.0F;
		List<Vector3f> skin = this.skin;
		skin.clear();
		Vector3f p = v();
		for (Node bone : wing) {
			Matrix4f at = at(bone);
			for (Vector3f point : bone.points) {
				if (from.y - at.transformPosition(point, p).y > 0.1F) {
					skin.add(v().set(p));
				}
			}
		}
		if (skin.isEmpty()) {
			return;
		}
		Vector3f inside = v();
		for (int l = 0; l < this.thighs.size(); l++) {
			Node limb = this.thighs.get(l);
			Matrix4f back = this.back.set(at(limb)).invert();
			Vector3f way = back.transformDirection(v().set(out, 0.0F, 0.0F));
			for (Box box : limb.boxes) {
				Matrix4f in = this.in.set(box.back).mul(back);
				Vector3f step = box.back.transformDirection(v().set(way));
				for (int i = 0; i < skin.size(); i++) {
					Vector3f at = skin.get(i);
					float far = box.leave(in.transformPosition(at, inside), step);
					if (far > 0.0F) {
						most = Math.max(most, (far + CLEAR) / (from.y - at.y));
					}
				}
			}
		}
		if (most > 0.0F) {
			turn(wing[0], q().rotationZ(Math.min((float) Math.atan(most), ASIDE_MOST) * out * amount).mul(turned(wing[0])));
		}
	}

	/** One box of a leg, with the way back into its own space. */
	private record Box(Matrix4f back, Vector3f lo, Vector3f hi) {
		/** How far a point inside goes along {@code way} before it's out, or 0 outside. */
		float leave(Vector3f p, Vector3f way) {
			if (p.x <= this.lo.x || p.y <= this.lo.y || p.z <= this.lo.z || p.x >= this.hi.x || p.y >= this.hi.y || p.z >= this.hi.z) {
				return 0.0F;
			}
			float far = Float.MAX_VALUE;
			for (int i = 0; i < 3; i++) {
				float w = way.get(i);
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
		@Nullable BoneSnapshot snap;
		private final BoneSnapshot still;
		/** Its furthest-out drawn points, in its own space, if it may touch the ground. */
		Vector3f[] points = NONE;
		/** The boxes an upper bone of a leg is built of. */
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
			case "aetherion" -> new Plan(true, 0.08F, four("left_front_", "right_front_", "left_hind_", "right_hind_", "leg", "shin", "foot"),
				List.of("tail0", "tail1", "tail2", "tail3", "tail4", "tail5", "tail6"), List.of("neck0", "neck1", "neck2", "neck3", "head"), List.of());
			case "saints/ignivorus" -> new Plan(List.of(new Leg("leftfrontleg", "leftfrontknee2", "leftfrontfeet"), new Leg("rightfrontleg", "rightfrontknee2", "rightfontfeet"),
				new Leg("leftbackleg", "leftbackknee", "leftbackfeet"), new Leg("rightbackleg", "rightbackknee", "rightbackfeet")),
				List.of("tail1", "tail2", "tail3", "tail4"), List.of("neck1", "neck2", "neck3", "neck4", "head"), List.of("leftwing", "rightwing"));
			case "saints/raevyx" -> new Plan(two("leftleg", "leftankle", "leftfeet"),
				List.of("tail1", "tail2", "tail3", "tail4", "tail5"), List.of("neck1", "neck2", "neck3", "head"), List.of("leftwing", "rightwing"));
			case "saints/sylvestria" -> new Plan(false, Gait.LIFT, two("leftleg", "leftknee", "leftfoot"),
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
