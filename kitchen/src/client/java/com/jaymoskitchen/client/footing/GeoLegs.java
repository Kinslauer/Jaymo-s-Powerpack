package com.jaymoskitchen.client.footing;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.renderer.base.BoneSnapshots;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The legs of a GeckoLib model, found in the model itself: the bones named for a leg or a foot that reach its floor, up to
 * the joint each hangs from. {@link #shift} brings a leg's foot somewhere else along the floor. Lengths are blocks, before
 * the renderer's scale.
 */
final class GeoLegs {
	/**
	 * One leg: its bones from the top down; the joint it hangs from, and its foot's own joint (null on a leg that has none or
	 * no knee); the bone that stands on the ground, the middle of its sole and the sole's corners; how long the leg is.
	 */
	record Leg(GeoBone[] chain, GeoBone hip, @Nullable GeoBone ankle, GeoBone foot, Vector3f sole, Vector3f[] under, float tall) {
	}

	private static final Pattern LEG = Pattern.compile("leg|foot|feet|hoof|paw|toe|talon|shin|ankle|boot|pants|thigh|calf", Pattern.CASE_INSENSITIVE);
	private static final Pattern NOT = Pattern.compile("fore?arm", Pattern.CASE_INSENSITIVE);
	/** A model whose lowest foot is further off its floor than this (blocks) floats or swims: its legs are left alone. */
	private static final float STANDS = 0.16F;

	final Leg[] legs;
	/** The leg last looked at, and what it's turned with. Bones are set on the render thread alone. */
	private static final Matrix4f AT = new Matrix4f();
	private static final Vector3f HIP = new Vector3f(), END = new Vector3f(), TO = new Vector3f(), EULER = new Vector3f();
	private static final Quaternionf BY = new Quaternionf(), OVER_HIP = new Quaternionf(), OVER_ANKLE = new Quaternionf(), MINE = new Quaternionf(), TURN = new Quaternionf();
	private static final Vector3f CORNER = new Vector3f();
	private static boolean stretched;
	/** How far out along the floor from its hip a foot may be held, of the leg's length. */
	private static final float REACH = 0.85F;
	/** How much lower than its animation has it a foot may come by that (blocks). */
	private static final float SINK = 0.02F;

	private GeoLegs(Leg[] legs) {
		this.legs = legs;
	}

	/** The model's legs, or null when it has fewer than two that reach its floor. */
	static @Nullable GeoLegs of(BakedGeoModel model) {
		List<GeoBone> named = new ArrayList<>();
		for (GeoBone bone : model.topLevelBones()) {
			gather(bone, named);
		}
		Map<GeoBone, Vector3f[]> corners = new IdentityHashMap<>();
		Map<GeoBone, Float> low = new IdentityHashMap<>();
		float floor = Float.MAX_VALUE, top = -Float.MAX_VALUE;
		for (GeoBone bone : named) {
			Vector3f[] mine = corners(bone);
			if (mine.length == 0) {
				continue;
			}
			Matrix4f at = at(bone, false, new Matrix4f());
			float lowest = Float.MAX_VALUE;
			for (Vector3f corner : mine) {
				float y = at.transformPosition(corner, new Vector3f()).y;
				lowest = Math.min(lowest, y);
				top = Math.max(top, y);
			}
			corners.put(bone, mine);
			low.put(bone, lowest);
			floor = Math.min(floor, lowest);
		}
		if (corners.isEmpty() || Math.abs(floor) > STANDS) {
			return null;
		}
		float near = 2.0F * Math.max(1.0F / 16.0F, (top - floor) / 32.0F);
		List<GeoBone> feet = new ArrayList<>();
		for (GeoBone bone : named) {
			if (low.containsKey(bone) && low.get(bone) - floor <= near) {
				feet.add(bone);
			}
		}
		List<Leg> legs = new ArrayList<>();
		List<GeoBone> done = new ArrayList<>();
		for (GeoBone foot : feet) {
			if (done.contains(foot)) {
				continue;
			}
			GeoBone hip = foot;
			List<GeoBone> mine = under(hip, feet);
			for (GeoBone over = hip.parent(); over != null; over = over.parent()) {
				List<GeoBone> all = under(over, feet);
				boolean toes = LEG.matcher(over.name()).find() && !NOT.matcher(over.name()).find() && Math.abs(over.pivotX()) > 0.5F;
				if (all.size() != mine.size() && !toes) {
					break;
				}
				hip = over;
				mine = all;
			}
			done.addAll(mine);
			float lowest = Float.MAX_VALUE;
			for (GeoBone bone : mine) {
				lowest = Math.min(lowest, low.get(bone));
			}
			GeoBone stands = null;
			for (GeoBone bone : mine) {
				if (low.get(bone) - lowest < 0.04F && (stands == null || depth(bone) < depth(stands))) {
					stands = bone;
				}
			}
			Leg leg = leg(hip, stands, corners.get(stands));
			if (leg != null) {
				legs.add(leg);
			}
		}
		return legs.size() < 2 ? null : new GeoLegs(legs.toArray(new Leg[0]));
	}

	private static @Nullable Leg leg(GeoBone hip, GeoBone foot, Vector3f[] corners) {
		List<GeoBone> chain = new ArrayList<>();
		for (GeoBone bone = foot; bone != null; bone = bone.parent()) {
			chain.addFirst(bone);
			if (bone == hip) {
				break;
			}
		}
		Matrix4f at = at(foot, false, new Matrix4f());
		float low = Float.MAX_VALUE;
		for (Vector3f corner : corners) {
			low = Math.min(low, at.transformPosition(corner, new Vector3f()).y);
		}
		Vector3f sole = new Vector3f();
		List<Vector3f> under = new ArrayList<>();
		for (Vector3f corner : corners) {
			if (at.transformPosition(corner, new Vector3f()).y - low < 0.07F) {
				sole.add(corner);
				under.add(corner);
			}
		}
		sole.div(under.size());
		// a hip hung at the very top of a body (an empty bone over the real joint) is passed over for the leg's own
		while (chain.size() > 1 && joint(chain.get(1)).distance(joint(chain.getFirst())) < 0.06F) {
			chain.removeFirst();
		}
		Vector3f from = joint(chain.getFirst()), ground = at.transformPosition(sole, new Vector3f());
		float tall = from.distance(ground);
		if (tall < 0.06F) {
			return null;
		}
		GeoBone ankle = null;
		boolean knee = false;
		if (chain.size() > 2 && joint(foot).distance(ground) < tall * 0.4F) {
			ankle = foot;
		}
		Vector3f end = ankle == null ? ground : joint(ankle);
		float best = 0.1F * tall;
		for (int i = 1; i < chain.size(); i++) {
			if (chain.get(i) == ankle) {
				break;
			}
			Vector3f bend = joint(chain.get(i));
			float least = Math.min(bend.distance(from), bend.distance(end));
			if (least > best) {
				best = least;
				knee = true;
			}
		}
		if (!knee) {
			ankle = null;
		}
		return new Leg(chain.toArray(new GeoBone[0]), chain.getFirst(), ankle, foot, sole, under.toArray(new Vector3f[0]), tall);
	}

	/** Where the middle of the leg's sole is as its bones are set now: looks at the leg that {@link #shift} then moves. */
	static Vector3f sole(Leg leg, Vector3f into) {
		GeoBone over = leg.hip.parent();
		Matrix4f at = AT.identity();
		stretched = false;
		if (over != null) {
			at(over, true, at);
			for (GeoBone bone = over; bone != null; bone = bone.parent()) {
				stretched |= bone.frameSnapshot != null && bone.frameSnapshot.hasScale();
			}
		}
		at.getNormalizedRotation(OVER_HIP);
		for (GeoBone bone : leg.chain) {
			if (bone == leg.ankle) {
				at.getNormalizedRotation(OVER_ANKLE);
			}
			stretched |= bone.frameSnapshot != null && bone.frameSnapshot.hasScale();
			set(bone, true, at);
			if (bone == leg.hip) {
				pivot(bone, at, HIP);
			}
			if (bone == leg.ankle) {
				pivot(bone, at, END);
			}
		}
		at.transformPosition(leg.sole, into);
		if (leg.ankle == null) {
			END.set(into);
		}
		return into;
	}

	/**
	 * Turns the whole leg last looked at ({@link #sole}) at its hip so its foot comes {@code x}, {@code z} along the floor from
	 * where its animation has it, as far as the leg reaches; the foot itself stays turned as it was. The knee keeps its bend:
	 * set by where the foot is to be instead, a nearly straight leg folds and straightens in jerks.
	 */
	static void shift(Leg leg, float x, float z, BoneSnapshots bones) {
		Vector3f was = END.sub(HIP);
		float length = was.length();
		if (stretched || was.y > -0.3F * length) {
			// (stretched by its animation, kicked up or lying: no standing leg)
			return;
		}
		Vector3f to = TO.set(was.x + x, 0.0F, was.z + z);
		float flat = to.length(), most = Math.max(REACH * length, (float) Math.hypot(was.x, was.z));
		if (flat > most) {
			to.mul(most / flat);
			flat = most;
		}
		// a leg that reaches out to the side would put its foot down through the ground as it's brought under the body
		float lowest = Math.min(length, -was.y + SINK), least = (float) Math.sqrt(length * length - lowest * lowest);
		if (flat < least) {
			to.mul(flat < 1.0E-4F ? 0.0F : least / flat);
			flat = to.length();
		}
		to.y = -(float) Math.sqrt(length * length - flat * flat);
		Quaternionf by = BY.rotationTo(was.normalize(), to.normalize());
		turn(leg.hip, OVER_HIP, by, bones);
		if (leg.ankle != null) {
			turn(leg.ankle, OVER_ANKLE, by.conjugate(), bones);
			return;
		}
		// a foot with no joint of its own tips with the leg: what its sole's edge would go down by, the leg is lifted
		float had = Float.MAX_VALUE, has = Float.MAX_VALUE;
		for (Vector3f corner : leg.under) {
			AT.transformPosition(corner, CORNER).sub(HIP);
			had = Math.min(had, CORNER.y);
			has = Math.min(has, by.transform(CORNER).y);
		}
		if (has < had) {
			Vector3f up = OVER_HIP.conjugate(TURN).transform(CORNER.set(0.0F, 16.0F * (had - has), 0.0F));
			BoneSnapshot set = bones.get(leg.hip);
			set.setTranslation(set.getTranslateX() - up.x, set.getTranslateY() + up.y, set.getTranslateZ() + up.z);
		}
	}

	/** Turns a bone by {@code by} (about its own joint, in the model's space) on top of how it's set; {@code over}: how what it hangs from is turned. */
	private static void turn(GeoBone bone, Quaternionf over, Quaternionf by, BoneSnapshots bones) {
		BoneSnapshot set = bones.get(bone);
		MINE.rotationZYX(bone.baseRotZ() + set.getRotZ(), bone.baseRotY() + set.getRotY(), bone.baseRotX() + set.getRotX());
		Vector3f to = over.conjugate(TURN).mul(by).mul(over).mul(MINE).getEulerAnglesZYX(EULER);
		set.setRotation(to.x - bone.baseRotX(), to.y - bone.baseRotY(), to.z - bone.baseRotZ());
	}

	private static Vector3f pivot(GeoBone bone, Matrix4f at, Vector3f into) {
		return at.transformPosition(bone.pivotX() / 16.0F, bone.pivotY() / 16.0F, bone.pivotZ() / 16.0F, into);
	}

	/** Where a bone's joint is as modelled. */
	private static Vector3f joint(GeoBone bone) {
		return pivot(bone, at(bone, false, new Matrix4f()), new Vector3f());
	}

	/** The turn and place of a bone in the model's space, as modelled or as it's set now, put after {@code at}. */
	static Matrix4f at(GeoBone bone, boolean posed, Matrix4f at) {
		if (bone.parent() != null) {
			at(bone.parent(), posed, at);
		}
		return set(bone, posed, at);
	}

	/** A bone's own turn and place under {@code at}. */
	private static Matrix4f set(GeoBone bone, boolean posed, Matrix4f at) {
		BoneSnapshot set = posed ? bone.frameSnapshot : null;
		float x = bone.pivotX() / 16.0F, y = bone.pivotY() / 16.0F, z = bone.pivotZ() / 16.0F;
		if (set == null) {
			return at.translate(x, y, z).rotateZYX(bone.baseRotZ(), bone.baseRotY(), bone.baseRotX()).translate(-x, -y, -z);
		}
		return at.translate(x - set.getTranslateX() / 16.0F, y + set.getTranslateY() / 16.0F, z + set.getTranslateZ() / 16.0F)
			.rotateZYX(bone.baseRotZ() + set.getRotZ(), bone.baseRotY() + set.getRotY(), bone.baseRotX() + set.getRotX())
			.scale(set.getScaleX(), set.getScaleY(), set.getScaleZ()).translate(-x, -y, -z);
	}

	private static void gather(GeoBone bone, List<GeoBone> named) {
		if (LEG.matcher(bone.name()).find() && !NOT.matcher(bone.name()).find()) {
			named.add(bone);
		}
		for (GeoBone child : bone.children()) {
			gather(child, named);
		}
	}

	private static List<GeoBone> under(GeoBone bone, List<GeoBone> feet) {
		List<GeoBone> under = new ArrayList<>();
		for (GeoBone foot : feet) {
			for (GeoBone up = foot; up != null; up = up.parent()) {
				if (up == bone) {
					under.add(foot);
					break;
				}
			}
		}
		return under;
	}

	private static int depth(GeoBone bone) {
		int depth = 0;
		for (GeoBone up = bone.parent(); up != null; up = up.parent()) {
			depth++;
		}
		return depth;
	}

	/** The corners of a bone's own cubes, in the model's space before the bone is turned. */
	private static Vector3f[] corners(GeoBone bone) {
		List<Vector3f> corners = new ArrayList<>();
		if (bone instanceof CuboidGeoBone cuboid) {
			for (GeoCube cube : cuboid.cubes) {
				float x = (float) cube.pivot().x / 16.0F, y = (float) cube.pivot().y / 16.0F, z = (float) cube.pivot().z / 16.0F;
				Matrix4f turn = new Matrix4f().translate(x, y, z)
					.rotateZYX((float) cube.rotation().z, (float) cube.rotation().y, (float) cube.rotation().x).translate(-x, -y, -z);
				for (GeoQuad quad : cube.quads()) {
					if (quad == null) {
						continue;
					}
					for (GeoVertex vertex : quad.vertices()) {
						Vector3f corner = turn.transformPosition(vertex.posX(), vertex.posY(), vertex.posZ(), new Vector3f());
						if (corners.stream().noneMatch(known -> known.distanceSquared(corner) < 1.0E-6F)) {
							corners.add(corner);
						}
					}
				}
			}
		}
		return corners.toArray(new Vector3f[0]);
	}
}
