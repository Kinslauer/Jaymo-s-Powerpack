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

	/** A body's legs (left, right; the front pair first), and the bones its tail, neck and wings grow from, root to tip. */
	record Plan(List<Leg> legs, List<String> tail, List<String> neck, List<String> wings) {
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
	static final float LEAP = 2.5F;
	/** The most a tail, neck or wing joint is turned for the ground in a tick (radians): where the way up changes sides it goes over by degrees. */
	static final float SWIFT = 0.25F;

	final BakedGeoModel model;
	private final Map<String, GeoBone> bones;
	private final Plan plan;
	final Gait.Home[] homes;
	/** Each of the {@link #SPOTS}, as it stands (model blocks). */
	final Vector3f[] spots = new Vector3f[SPOTS];
	private final float[] ankle;
	/** The bone all its legs hang from (or null), and how that stands. */
	private final @Nullable GeoBone trunk;
	private final Vector3f trunkAt;
	private final Quaternionf trunkTurn;
	private final Vector3f[] rest;
	private final Quaternionf[] flat;
	private final GeoBone[][] toes;
	/** Each leg's bones but its foot's own, and how they stand: its steps bend it from there. */
	private final GeoBone[][] limb;
	private final float[][] limbTurns;
	/** The furthest-out drawn points of each bone that may touch the ground, in its own space. */
	private final Map<GeoBone, Vector3f[]> points = new IdentityHashMap<>();

	private final List<List<GeoBone>> wings = new ArrayList<>(), tail = new ArrayList<>(), neck = new ArrayList<>();

	/** How far each joint of a tail or a neck is over the underside of its bone. */
	private final Map<GeoBone, Float> thick = new IdentityHashMap<>();
	/** The upper bones of its legs, and the boxes they're built of. */
	private final List<GeoBone> thighs = new ArrayList<>();
	private final Map<GeoBone, List<Box>> boxes = new IdentityHashMap<>();

	/** Every joint that's turned for the ground: tail, neck and wings first ({@link #lifted} of them), then the legs. */
	private final List<GeoBone> joints = new ArrayList<>();
	private final int lifted;
	/** Which leg each of the rest is of, and how much each leg's foot is its steps' as it's posed (0 to 1). */
	private final int[] legOf;
	private final float[] held;

	/** How each animation it has been seen in steps (empty for one it doesn't walk in). */
	final Map<Animation, Optional<Gait.Way>> ways = new IdentityHashMap<>();
	private final Map<Animation, Boolean> stepping = new IdentityHashMap<>();
	private final Map<Animation, float[]> whirling = new IdentityHashMap<>();
	private final Map<GeoBone, Matrix4f> laid = new IdentityHashMap<>();
	private BoneSnapshots snapshots;

	/** {@code standing}: the model as it stands in its idle animation. */
	Grounding(BakedGeoModel model, Plan plan, BoneSnapshots standing, Skin skin) {
		this.model = model;
		this.bones = model.boneLookup().get();
		this.plan = plan;
		this.snapshots = standing;
		int n = plan.legs.size();
		this.homes = new Gait.Home[n];
		this.ankle = new float[n];
		this.rest = new Vector3f[n];
		this.flat = new Quaternionf[n];
		this.toes = new GeoBone[n][];
		this.limb = new GeoBone[n][];
		this.limbTurns = new float[n][];
		for (int i = 0; i < n; i++) {
			Leg leg = plan.legs.get(i);
			GeoBone foot = bone(leg.foot);
			List<GeoBone> all = new ArrayList<>();
			gather(foot, all);
			measure(all, skin);
			this.toes[i] = all.subList(1, all.size()).toArray(GeoBone[]::new);
			List<GeoBone> whole = new ArrayList<>(all.subList(1, all.size()));
			for (GeoBone up = foot; up != null && !up.name().equals(leg.hip); ) {
				up = up.parent();
				if (up != null) {
					whole.add(up);
				}
			}
			this.limb[i] = whole.toArray(GeoBone[]::new);
			this.limbTurns[i] = new float[this.limb[i].length * 3];
			for (int t = 0; t < this.limb[i].length; t++) {
				BoneSnapshot snap = standing.get(this.limb[i][t]);
				this.limbTurns[i][t * 3] = snap.getRotX();
				this.limbTurns[i][t * 3 + 1] = snap.getRotY();
				this.limbTurns[i][t * 3 + 2] = snap.getRotZ();
			}
			Vector3f hip = joint(bone(leg.hip)), knee = joint(bone(leg.knee)), at = joint(foot);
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
		for (int i = 0; i < plan.tail.size(); i++) {
			this.tail.add(own(plan.tail, i));
			measure(this.tail.getLast(), skin);
		}
		for (int i = 0; i < plan.neck.size(); i++) {
			this.neck.add(own(plan.neck, i));
			measure(this.neck.getLast(), skin);
		}
		for (String wing : plan.wings) {
			List<GeoBone> all = new ArrayList<>();
			gather(bone(wing), all);
			measure(all, skin);
			this.wings.add(all);
		}
		for (List<List<GeoBone>> chain : List.of(this.tail, this.neck)) {
			for (List<GeoBone> joint : chain) {
				float low = lowest(joint);
				if (low < Float.MAX_VALUE) {
					this.thick.put(joint.getFirst(), Math.max(joint(joint.getFirst()).y - low, 0.0F));
				}
			}
		}
		if (!plan.wings.isEmpty()) {
			for (int i = 0; i < n; i++) {
				for (GeoBone limb : this.limb[i]) {
					if (!List.of(this.toes[i]).contains(limb)) {
						this.thighs.add(limb);
						box(limb);
					}
				}
			}
		}
		this.tail.forEach(joint -> this.joints.add(joint.getFirst()));
		this.neck.forEach(joint -> this.joints.add(joint.getFirst()));
		this.wings.forEach(joint -> this.joints.add(joint.getFirst()));
		this.lifted = this.joints.size();
		this.held = new float[n];
		for (int i = 0; i < n; i++) {
			this.joints.addAll(List.of(this.limb[i]));
			this.joints.add(bone(plan.legs.get(i).foot));
		}
		this.legOf = new int[this.joints.size()];
		for (int i = 0, t = this.lifted; i < n; i++) {
			for (int k = 0; k <= this.limb[i].length; k++) {
				this.legOf[t++] = i;
			}
		}
		this.spots[TAIL] = plan.tail.isEmpty() ? new Vector3f() : joint(bone(plan.tail.get(plan.tail.size() / 2)));
		this.spots[TIP] = plan.tail.isEmpty() ? new Vector3f() : joint(bone(plan.tail.getLast()));
		this.spots[HEAD] = plan.neck.isEmpty() ? new Vector3f() : joint(bone(plan.neck.getLast()));
		for (int side = 0; side < 2; side++) {
			this.spots[LEFT + side] = plan.wings.size() < 2 ? new Vector3f() : lowPoint(plan.wings.get(side));
		}
		this.laid.clear();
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
			this.snapshots = round.apply(t);
			this.laid.clear();
			for (int i = 0; i < n; i++) {
				feet[t][i] = joint(bone(this.plan.legs.get(i).foot)).z;
			}
		}
		this.laid.clear();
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
			if (far < this.homes[i].tall() * 0.1F || !bends(this.plan.legs.get(i))) {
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
			known = moves(animation) && !swings(animation);
			this.stepping.put(animation, known);
		}
		return known;
	}

	/** Whether an animation has the body swinging round too fast to step, {@code time} seconds in, or is about to. */
	boolean whirls(Animation animation, double time) {
		if (!this.whirling.containsKey(animation)) {
			this.whirling.put(animation, whirl(animation));
		}
		float[] when = this.whirling.get(animation);
		return when != null && time > when[0] - LEAP / 20.0F && time < when[1];
	}

	/** From when to when an animation whirls the body round (seconds), or null. */
	private float @Nullable [] whirl(Animation animation) {
		float from = Float.MAX_VALUE, to = 0.0F;
		for (Keyframe key : swing(animation)) {
			if (key.length() > 0.0 && Math.abs(key.endValue().get(PoseCarry.NOTHING) - key.startValue().get(PoseCarry.NOTHING)) > Gait.WHIRL * 20.0F * key.length()) {
				// (a key's time is when it's come to)
				from = Math.min(from, (float) (key.startTime() - key.length()));
				to = Math.max(to, (float) key.startTime());
			}
		}
		return to > 0.0F ? new float[] {from, to} : null;
	}

	private boolean swings(Animation animation) {
		return most(swing(animation)) > ROUND;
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
		for (GeoBone up = this.trunk; up != null; up = up.parent()) {
			for (BoneAnimation moved : animation.boneAnimations()) {
				if (moved.boneName().equals(up.name()) && most(moved.rotationKeyFrames().yKeyframes()) > most(furthest)) {
					furthest = moved.rotationKeyFrames().yKeyframes();
				}
			}
		}
		return furthest;
	}

	private boolean moves(Animation a) {
		for (BoneAnimation moved : a.boneAnimations()) {
			GeoBone bone = this.bones.get(moved.boneName());
			for (Leg leg : this.plan.legs) {
				for (GeoBone up = bone(leg.foot); bone != null && up != null; up = up.parent()) {
					if (up == bone) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** How far a foot's drawn parts go out from its joint. */
	private float wide(Vector3f at, List<GeoBone> foot) {
		float out = 0.0F;
		for (GeoBone bone : foot) {
			for (Vector3f point : this.points.getOrDefault(bone, NONE)) {
				Vector3f p = at(bone).transformPosition(new Vector3f(point)).sub(at);
				out = Math.max(out, Math.max(Math.abs(p.x), Math.abs(p.z)));
			}
		}
		return out;
	}

	/** How far out the underside of a foot goes either way, and how far back of its joint the middle of it is. */
	private float[] sole(Vector3f at, List<GeoBone> foot, float tall) {
		float low = lowest(foot) + tall * 0.06F, fore = Float.MAX_VALUE, back = -Float.MAX_VALUE;
		for (GeoBone bone : foot) {
			for (Vector3f point : this.points.getOrDefault(bone, NONE)) {
				Vector3f p = at(bone).transformPosition(new Vector3f(point));
				if (p.y <= low) {
					fore = Math.min(fore, p.z - at.z);
					back = Math.max(back, p.z - at.z);
				}
			}
		}
		return fore > back ? new float[] {wide(at, foot), 0.0F} : new float[] {Math.max((back - fore) * 0.5F, 0.05F), (back + fore) * 0.5F};
	}

	boolean of(BakedGeoModel model) {
		return this.model == model;
	}

	private GeoBone bone(String name) {
		GeoBone bone = this.bones.get(name);
		if (bone == null) {
			throw new IllegalStateException("no bone " + name);
		}
		return bone;
	}

	/** A chain's bone and all that hangs off it, as far as the chain's next bone. */
	private List<GeoBone> own(List<String> chain, int i) {
		List<GeoBone> all = new ArrayList<>();
		gather(bone(chain.get(i)), all);
		if (i + 1 < chain.size()) {
			List<GeoBone> rest = new ArrayList<>();
			gather(bone(chain.get(i + 1)), rest);
			all.removeAll(rest);
		}
		return all;
	}

	private static void gather(GeoBone bone, List<GeoBone> to) {
		to.add(bone);
		for (GeoBone child : bone.children()) {
			gather(child, to);
		}
	}

	private Vector3f lowPoint(String wing) {
		List<GeoBone> all = new ArrayList<>();
		gather(bone(wing), all);
		Vector3f low = new Vector3f(0.0F, Float.MAX_VALUE, 0.0F);
		for (GeoBone bone : all) {
			for (Vector3f point : this.points.getOrDefault(bone, NONE)) {
				Vector3f p = at(bone).transformPosition(new Vector3f(point));
				if (p.y < low.y) {
					low = p;
				}
			}
		}
		return low.y == Float.MAX_VALUE ? joint(bone(wing)) : low;
	}

	private static final Vector3f[] NONE = {};
	/** How finely a face is looked over for where its skin is drawn. */
	private static final int FINE = 8;

	/** Keeps, for each of these bones, the drawn points that reach furthest each way. */
	private void measure(List<GeoBone> bones, Skin skin) {
		for (GeoBone bone : bones) {
			if (!(bone instanceof CuboidGeoBone boxes) || this.points.containsKey(bone)) {
				continue;
			}
			List<Vector3f> kept = new ArrayList<>();
			for (GeoCube cube : boxes.cubes) {
				Matrix4f turn = turned(cube);
				Vector3f[] far = new Vector3f[8];
				float[] most = new float[8];
				for (GeoQuad quad : cube.quads()) {
					if (quad == null) {
						continue;
					}
					GeoVertex[] v = quad.vertices();
					for (int i = 0; i <= FINE; i++) {
						for (int j = 0; j <= FINE; j++) {
							float a = i / (float) FINE, b = j / (float) FINE, ia = Mth.clamp(a, 0.06F, 0.94F), ib = Mth.clamp(b, 0.06F, 0.94F);
							if (!skin.drawn(mix(v[0].texU(), v[1].texU(), v[2].texU(), v[3].texU(), ia, ib), mix(v[0].texV(), v[1].texV(), v[2].texV(), v[3].texV(), ia, ib))) {
								continue;
							}
							Vector3f p = new Vector3f(mix(v[0].posX(), v[1].posX(), v[2].posX(), v[3].posX(), a, b),
								mix(v[0].posY(), v[1].posY(), v[2].posY(), v[3].posY(), a, b), mix(v[0].posZ(), v[1].posZ(), v[2].posZ(), v[3].posZ(), a, b));
							turn.transformPosition(p);
							for (int c = 0; c < 8; c++) {
								float out = ((c & 1) == 0 ? p.x : -p.x) + ((c & 2) == 0 ? p.y : -p.y) + ((c & 4) == 0 ? p.z : -p.z);
								if (far[c] == null || out > most[c]) {
									far[c] = p;
									most[c] = out;
								}
							}
						}
					}
				}
				for (int c = 0; c < 8; c++) {
					if (far[c] != null && !kept.contains(far[c])) {
						kept.add(far[c]);
					}
				}
			}
			this.points.put(bone, kept.toArray(Vector3f[]::new));
		}
	}

	private void box(GeoBone bone) {
		if (!(bone instanceof CuboidGeoBone cuboid)) {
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
		this.boxes.put(bone, boxes);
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
		this.snapshots = snapshots;
		this.laid.clear();
		if (gait.sink > 0.001F) {
			for (GeoBone top : this.model.topLevelBones()) {
				BoneSnapshot snap = snapshots.get(top);
				snap.setTranslateY(snap.getTranslateY() - gait.sink * 16.0F);
			}
		}
		Quaternionf[] were = new Quaternionf[this.joints.size()];
		for (int i = 0; i < were.length; i++) {
			were[i] = WingBoards.turn(this.joints.get(i), snapshots.get(this.joints.get(i)));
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
			for (int side = 0; side < this.plan.wings.size(); side++) {
				GeoBone wing = bone(this.plan.wings.get(side));
				aside(wing, this.wings.get(side), amount);
				lift(wing, this.wings.get(side), null, lies(wing, this.wings.get(side)), low[LEFT + (side & 1)], amount);
			}
		}
		ease(gait, acting, were);
		this.laid.clear();
	}

	/** Comes to what the ground asks of each joint by degrees, so nothing springs as a move starts, ends or touches down; a walking leg keeps up with its foot. */
	private void ease(Gait gait, float acting, Quaternionf[] were) {
		boolean fresh = gait.moved == null || gait.moved.length != were.length || gait.since < 0.0F;
		if (fresh) {
			gait.moved = new Quaternionf[were.length];
		}
		float soon = 1.0F - (float) Math.exp(-gait.since / SOON), acts = acting * (2.0F - acting);
		for (int i = 0; i < were.length; i++) {
			GeoBone bone = this.joints.get(i);
			BoneSnapshot snap = this.snapshots.get(bone);
			Quaternionf to = WingBoards.turn(bone, snap).mul(new Quaternionf(were[i]).conjugate());
			if (fresh) {
				gait.moved[i] = to;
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
				WingBoards.set(bone, snap, new Quaternionf(now).mul(were[i]));
			}
		}
	}

	/** The nearest bone over all of its hips. */
	private @Nullable GeoBone trunk() {
		for (GeoBone up = bone(this.plan.legs.getFirst().hip).parent(); up != null; up = up.parent()) {
			boolean all = true;
			for (Leg leg : this.plan.legs) {
				all &= above(up, bone(leg.hip));
			}
			if (all) {
				return up;
			}
		}
		return null;
	}

	/** How far its animation has swung the body round over its feet (a tail sweep): they step round after it, from the next frame on. A sway isn't one. */
	private void round(Gait gait) {
		gait.round = gait.aside = gait.along = 0.0F;
		if (this.trunk == null) {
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
		Leg leg = this.plan.legs.get(i);
		GeoBone hip = bone(leg.hip), knee = bone(leg.knee), foot = bone(leg.foot);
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
				float stands = this.limb[i][t] == hip || this.limb[i][t] == knee || above(this.limb[i][t], foot) ? weight * (1.0F - gait.going) : weight;
				if (stands <= 0.0F) {
					continue;
				}
				BoneSnapshot snap = this.snapshots.get(this.limb[i][t]);
				float[] to = this.limbTurns[i];
				snap.setRotation(toward(stands, snap.getRotX(), to[t * 3]), toward(stands, snap.getRotY(), to[t * 3 + 1]), toward(stands, snap.getRotZ(), to[t * 3 + 2]));
			}
			this.laid.clear();
		}
		Quaternionf set = new Quaternionf().rotationY(gait.turn[i]).rotateX(-gait.droop[i]).mul(this.flat[i]);
		Quaternionf turn = turned(foot).slerp(set, weight);
		Vector3f to = new Vector3f(Mth.lerp(weight, clip.x, gait.x[i]), Mth.lerp(weight, clip.y + gait.y[i] * amount, gait.y[i] + this.ankle[i]), Mth.lerp(weight, clip.z, gait.z[i]));
		if (leg.hip.equals(leg.foot)) {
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

	private static boolean above(GeoBone bone, GeoBone foot) {
		for (GeoBone up = foot.parent(); up != null; up = up.parent()) {
			if (up == bone) {
				return true;
			}
		}
		return false;
	}

	/** Whether it has a knee of its own. */
	private static boolean bends(Leg leg) {
		return !leg.hip.equals(leg.foot);
	}

	/** Part of the way from one angle to another, the short way round. */
	private static float toward(float part, float from, float to) {
		float by = to - from;
		return from + part * (Math.abs(by) <= Mth.PI ? by : by - Mth.TWO_PI * Math.round(by / Mth.TWO_PI));
	}

	private float shortOf(GeoBone hip, GeoBone knee, GeoBone foot, Vector3f to) {
		Vector3f h = joint(hip), k = joint(knee);
		float whole = (h.distance(k) + k.distance(joint(foot))) * 0.99F, across = Mth.square(to.x - h.x) + Mth.square(to.z - h.z);
		return h.y - to.y - Mth.sqrt(Math.max(whole * whole - across, 0.0F));
	}

	/** A leg of one piece swings from the hip so its foot is as far forward and across as it should be, drawn up or let down to the ground. */
	private void swing(int i, GeoBone hip, Vector3f to, float ground, float weight) {
		Vector3f at = joint(hip), down = new Vector3f(to.x - at.x, 0.0F, to.z - at.z).mul(weight);
		float tall = Math.max(at.y, 0.1F);
		turn(hip, new Quaternionf().rotationTo(new Vector3f(0.0F, -1.0F, 0.0F), new Vector3f(down.x, -tall, down.z).normalize()).mul(turned(hip).slerp(this.flat[i], weight)));
		float off = Mth.clamp(ground - lowest(hip, this.toes[i]), -tall * 0.35F, tall * 0.5F) * weight;
		BoneSnapshot snap = this.snapshots.get(hip);
		snap.setTranslateY(snap.getTranslateY() + off * 16.0F);
		this.laid.clear();
	}

	/** Bends a leg at the knee and turns it at the hip so its foot's joint comes to {@code to}, or as near as it reaches. */
	private void reach(GeoBone hip, GeoBone knee, GeoBone foot, Vector3f to, float tall) {
		Vector3f h = joint(hip), k = joint(knee), a = joint(foot);
		Vector3f up = new Vector3f(h).sub(k), down = new Vector3f(a).sub(k), axis = new Vector3f(up).cross(down);
		float thigh = up.length(), shin = down.length();
		if (thigh < 1.0E-4F || shin < 1.0E-4F || axis.lengthSquared() < 1.0E-10F) {
			return;
		}
		// never folded up past the hip: it would turn over
		to.y = Math.min(to.y, h.y - tall * 0.2F);
		float far = Mth.clamp(h.distance(to), Math.abs(thigh - shin) * 1.02F + 1.0E-3F, (thigh + shin) * 0.995F);
		float bent = up.angle(down), want = (float) Math.acos(Mth.clamp((thigh * thigh + shin * shin - far * far) / (2.0F * thigh * shin), -1.0F, 1.0F));
		turn(knee, new Quaternionf().rotationAxis(want - bent, axis.normalize()).mul(turned(knee)));
		Vector3f now = joint(foot).sub(h), aim = new Vector3f(to).sub(h);
		if (now.lengthSquared() > 1.0E-8F && aim.lengthSquared() > 1.0E-8F) {
			turn(hip, new Quaternionf().rotationTo(now, aim).mul(turned(hip)));
		}
	}

	/** Lifts a tail or a neck joint by joint, root to tip, as far as it and the next joint along need to clear the ground. */
	private void chain(List<List<GeoBone>> chain, float near, float far, float amount) {
		if (chain.isEmpty()) {
			return;
		}
		// the way each joint lies, so it's only ever turned up and never over
		Vector3f[] ways = new Vector3f[chain.size()];
		for (int i = 0; i < ways.length; i++) {
			Vector3f way = i + 1 < ways.length ? joint(chain.get(i + 1).getFirst()).sub(joint(chain.get(i).getFirst())) : new Vector3f();
			float up = Math.abs(way.y);
			way.y = 0.0F;
			if (way.length() < Math.max(up * 0.3F, 0.02F)) {
				way.set(i > 0 ? ways[i - 1] : new Vector3f(0.0F, 0.0F, chain == this.tail ? 1.0F : -1.0F));
			}
			ways[i] = way.normalize();
		}
		// twice: what's lifted near the root may swing the tip down
		for (int n = 0; n < chain.size() * 2; n++) {
			int i = n % chain.size();
			float ground = Mth.lerp(Mth.clamp(2.0F * i / chain.size() - 1.0F, 0.0F, 1.0F), near, far);
			lift(chain.get(i).getFirst(), chain.get(i), i + 1 < chain.size() ? chain.get(i + 1).getFirst() : null, ways[i], ground, amount);
		}
	}

	/** Which way a wing goes from its root, over the ground. */
	private Vector3f lies(GeoBone wing, List<GeoBone> all) {
		Vector3f from = joint(wing), way = new Vector3f();
		for (GeoBone bone : all) {
			Matrix4f at = at(bone);
			for (Vector3f point : this.points.getOrDefault(bone, NONE)) {
				way.add(at.transformPosition(new Vector3f(point)).sub(from));
			}
		}
		way.y = 0.0F;
		return way.lengthSquared() < 1.0E-6F ? way.set(from.x < 0.0F ? -1.0F : 1.0F, 0.0F, 0.0F) : way.normalize();
	}

	private void lift(GeoBone root, List<GeoBone> all, @Nullable GeoBone next, Vector3f way, float ground, float amount) {
		for (int again = 0; again < 2; again++) {
			Vector3f from = joint(root), worst = new Vector3f();
			float most = 0.0F;
			for (GeoBone bone : all) {
				Matrix4f at = at(bone);
				for (Vector3f point : this.points.getOrDefault(bone, NONE)) {
					float y = at.m01() * point.x + at.m11() * point.y + at.m21() * point.z + at.m31();
					if (ground + CLEAR - y > 0.0F) {
						most = worse(from, at.transformPosition(new Vector3f(point)), way, ground + CLEAR - y, most, worst);
					}
				}
			}
			if (next != null) {
				Vector3f p = joint(next);
				float under = ground + CLEAR + this.thick.getOrDefault(next, 0.0F) - p.y;
				if (under > 0.0F) {
					most = worse(from, p, way, under, most, worst);
				}
			}
			// turned up about the level line across it
			Vector3f across = new Vector3f(way).cross(0.0F, 1.0F, 0.0F);
			if (most <= 0.0F || across.lengthSquared() < 1.0E-8F) {
				return;
			}
			turn(root, new Quaternionf().rotationAxis(Math.min((float) Math.atan(most), TURN_MOST) * amount, across.normalize()).mul(turned(root)));
			if (amount < 1.0F) {
				return;
			}
		}
	}

	/** The steeper of the turns that bring two points up out of the ground; {@code worst} is set to the point that needs it. */
	private static float worse(Vector3f from, Vector3f p, Vector3f way, float under, float most, Vector3f worst) {
		float turn = under / Math.max((p.x - from.x) * way.x + (p.z - from.z) * way.z, 0.05F);
		// (a point right under the joint can't be turned up out of the ground)
		turn *= 1.0F - Mth.clamp((turn - STEEP) / STEEP, 0.0F, 1.0F);
		if (turn <= most) {
			return most;
		}
		worst.set(p);
		return turn;
	}

	/** Leans a wing out from the root, off the legs it would pass through. */
	private void aside(GeoBone wing, List<GeoBone> all, float amount) {
		Vector3f from = joint(wing);
		float out = from.x < 0.0F ? -1.0F : 1.0F, most = 0.0F;
		List<Vector3f> skin = new ArrayList<>();
		for (GeoBone bone : all) {
			Matrix4f at = at(bone);
			for (Vector3f point : this.points.getOrDefault(bone, NONE)) {
				Vector3f p = at.transformPosition(new Vector3f(point));
				if (from.y - p.y > 0.1F) {
					skin.add(p);
				}
			}
		}
		if (skin.isEmpty()) {
			return;
		}
		Vector3f inside = new Vector3f();
		for (GeoBone limb : this.thighs) {
			Matrix4f back = new Matrix4f(at(limb)).invert();
			Vector3f way = back.transformDirection(new Vector3f(out, 0.0F, 0.0F));
			for (Box box : this.boxes.getOrDefault(limb, List.of())) {
				Matrix4f in = new Matrix4f(box.back).mul(back);
				Vector3f step = box.back.transformDirection(new Vector3f(way));
				for (Vector3f p : skin) {
					float far = box.leave(in.transformPosition(p, inside), step);
					if (far > 0.0F) {
						most = Math.max(most, (far + CLEAR) / (from.y - p.y));
					}
				}
			}
		}
		if (most > 0.0F) {
			turn(wing, new Quaternionf().rotationZ(Math.min((float) Math.atan(most), ASIDE_MOST) * out * amount).mul(turned(wing)));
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

	private float lowest(List<GeoBone> bones) {
		float low = Float.MAX_VALUE;
		for (GeoBone bone : bones) {
			low = Math.min(low, lowest(bone));
		}
		return low;
	}

	private float lowest(GeoBone foot, GeoBone[] toes) {
		float low = lowest(foot);
		for (GeoBone toe : toes) {
			low = Math.min(low, lowest(toe));
		}
		return low;
	}

	private float lowest(GeoBone bone) {
		float low = Float.MAX_VALUE;
		Vector3f[] points = this.points.get(bone);
		if (points != null && points.length > 0) {
			Matrix4f at = at(bone);
			for (Vector3f p : points) {
				low = Math.min(low, at.m01() * p.x + at.m11() * p.y + at.m21() * p.z + at.m31());
			}
		}
		return low;
	}

	/** Where a bone's joint is now (model blocks). */
	private Vector3f joint(GeoBone bone) {
		return at(bone).transformPosition(new Vector3f(bone.pivotX() / 16.0F, bone.pivotY() / 16.0F, bone.pivotZ() / 16.0F));
	}

	/** Which way a bone lies now, in the model's own space. */
	private Quaternionf turned(GeoBone bone) {
		return at(bone).getUnnormalizedRotation(new Quaternionf());
	}

	private void turn(GeoBone bone, Quaternionf to) {
		Quaternionf parent = bone.parent() == null ? new Quaternionf() : turned(bone.parent()).conjugate();
		WingBoards.set(bone, this.snapshots.get(bone), parent.mul(to));
		// it and all that hangs off it lie elsewhere now
		this.laid.clear();
	}

	/** A bone's whole place as GeckoLib lays it, for the snapshots as they are. */
	private Matrix4f at(GeoBone bone) {
		Matrix4f known = this.laid.get(bone);
		if (known != null) {
			return known;
		}
		BoneSnapshot snap = this.snapshots.get(bone);
		float x = bone.pivotX() / 16.0F, y = bone.pivotY() / 16.0F, z = bone.pivotZ() / 16.0F;
		Matrix4f at = bone.parent() == null ? new Matrix4f() : new Matrix4f(at(bone.parent()));
		at.translate(x - snap.getTranslateX() / 16.0F, y + snap.getTranslateY() / 16.0F, z + snap.getTranslateZ() / 16.0F)
			.rotateZYX(bone.baseRotZ() + snap.getRotZ(), bone.baseRotY() + snap.getRotY(), bone.baseRotX() + snap.getRotX())
			.scale(snap.getScaleX(), snap.getScaleY(), snap.getScaleZ()).translate(-x, -y, -z);
		this.laid.put(bone, at);
		return at;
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
			case "aetherion" -> new Plan(four("left_front_", "right_front_", "left_hind_", "right_hind_", "leg", "shin", "foot"),
				List.of("tail0", "tail1", "tail2", "tail3", "tail4", "tail5", "tail6"), List.of("neck0", "neck1", "neck2", "neck3", "head"), List.of());
			case "saints/ignivorus" -> new Plan(List.of(new Leg("leftfrontleg", "leftfrontknee2", "leftfrontfeet"), new Leg("rightfrontleg", "rightfrontknee2", "rightfontfeet"),
				new Leg("leftbackleg", "leftbackknee", "leftbackfeet"), new Leg("rightbackleg", "rightbackknee", "rightbackfeet")),
				List.of("tail1", "tail2", "tail3", "tail4"), List.of("neck1", "neck2", "neck3", "neck4", "head"), List.of("leftwing", "rightwing"));
			case "saints/raevyx" -> new Plan(two("leftleg", "leftankle", "leftfeet"),
				List.of("tail1", "tail2", "tail3", "tail4", "tail5"), List.of("neck1", "neck2", "neck3", "head"), List.of("leftwing", "rightwing"));
			case "saints/sylvestria" -> new Plan(two("leftleg", "leftknee", "leftfoot"),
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
