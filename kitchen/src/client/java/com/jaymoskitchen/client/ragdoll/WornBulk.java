package com.jaymoskitchen.client.ragdoll;

import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.jaymoskitchen.client.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * How far what a limp body wears stands off it: {@link RiseFloor} lays a body on its own boxes, and plate, a helmet or a pack on its
 * back was in the ground by as much as it's thick. What is worn is told by what is drawn on the body after the body itself, whosever
 * it is, so it counts from the next frame on. Each thing is measured once, as it's made (not as it hangs or flutters), as the few
 * points of it that stand out furthest from each limb.
 * <p>
 * The render thread's own; drawing only. Nothing is made anew but for a body or a thing seen for the first time.
 */
public final class WornBulk {
	/** How far down from the neck a trunk counts ({@link RiseFloor}), and how far off a limb a thing does (pixels): a banner's pole isn't lain on. */
	private static final float TRUNK = 13.0F, MOST = 8.0F;
	/** A trunk and its legs lie no higher than this for what's on them (pixels): a pack or a tail of cloth gives under them. */
	static final float GIVES = 3.0F;
	/** What's no thicker than this is a skin (pixels). */
	private static final float SKIN = 0.3F;
	/** A person's limbs as the game makes them, in {@link RiseFloor#PARTS}' order: min and max x y z from the joint (pixels). */
	private static final float[][] LIMBS = {{-4, -8, -4, 4, 0, 4}, {-3, -2, -2, 1, 10, 2}, {-1, -2, -2, 3, 10, 2}, {-2, 0, -2, 2, 12, 2}, {-2, 0, -2, 2, 12, 2},
		{-4, 0, -2, 4, 12, 2}};
	/** What hangs on no limb by name belongs to the one it's nearest to, if that's within this (pixels). */
	private static final float NEAR = 10.0F;
	/** How long (ticks) a thing put on or taken off takes to count, and after how long unseen a body starts afresh. */
	private static final float EASES = 5.0F, AFRESH = 5.0F;
	private static final int BODIES = 256, ITEMS = 256;

	/** A thing that's worn: for each of {@link RiseFloor#PARTS} its outermost points (x y z, pixels from the joint), null for none there. */
	static final class Bulk {
		final float[] @Nullable [] points = new float[LIMBS.length][];
	}

	/** It stands off nothing. */
	private static final Bulk NONE = new Bulk();

	/** What a body wears, each with how much of it counts (0 to 1) and when it was last drawn. */
	static final class Body {
		private Bulk[] things = new Bulk[8];
		private float[] counts = new float[8];
		private double[] seen = new double[8];
		private int count;
		private double before = Double.NaN, time = Double.NaN;
		/** It was lying already when it was first drawn: what it wears counts at once. */
		private boolean lay;
		private int frames;

		/** It's drawn at {@code at} (ticks): brings on what was drawn on it the last time, and lets go of what wasn't. */
		private void moves(double at) {
			if (at == time) {
				return;
			}
			float passed = (float) (at - time);
			boolean afresh = !(Math.abs(passed) <= AFRESH);
			before = time;
			time = at;
			frames++;
			int kept = 0;
			for (int i = 0; i < count; i++) {
				float to = seen[i] >= before ? 1.0F : 0.0F, step = afresh ? 1.0F : Math.max(0.0F, passed) / EASES;
				float now = Math.max(counts[i] - step, Math.min(counts[i] + step, to));
				if (now <= 0.0F && to == 0.0F) {
					continue;
				}
				things[kept] = things[i];
				counts[kept] = now;
				seen[kept++] = seen[i];
			}
			Arrays.fill(things, kept, count, null);
			count = kept;
		}

		private void wears(Bulk thing) {
			if (thing == NONE) {
				return;
			}
			for (int i = 0; i < count; i++) {
				if (things[i] == thing) {
					seen[i] = time;
					return;
				}
			}
			if (count == things.length) {
				things = Arrays.copyOf(things, count * 2);
				counts = Arrays.copyOf(counts, count * 2);
				seen = Arrays.copyOf(seen, count * 2);
			}
			things[count] = thing;
			counts[count] = lay && frames <= 1 ? 1.0F : 0.0F;
			seen[count++] = time;
		}

		/** Says whether what it wears has changed. */
		float sum() {
			float sum = 0.0F;
			for (int i = 0; i < count; i++) {
				sum += counts[i] * (i + 1);
			}
			return sum;
		}

		/**
		 * The lowest of part {@code i} with what's on it, {@code own} being the lowest of that alone: {@code up} how high each of the part's own
		 * pixels is, {@code joint} its joint; what's below {@code fold} (pixels) is turned by a fold of that cosine and sine; {@code pixel}: one as drawn.
		 */
		float low(int i, float own, float joint, Vector3f up, float fold, float cos, float sin, float pixel) {
			float low = own, foldedY = up.y * cos + up.z * sin, foldedZ = up.z * cos - up.y * sin;
			for (int t = 0; t < count; t++) {
				float[] points = things[t].points[i];
				if (points == null) {
					continue;
				}
				float least = Float.MAX_VALUE;
				for (int p = 0; p < points.length; p += 3) {
					float y = points[p + 1];
					least = Math.min(least, up.x * points[p] + (sin == 0.0F || y <= fold ? up.y * y + up.z * points[p + 2]
						: up.y * fold + foldedY * (y - fold) + foldedZ * points[p + 2]));
				}
				float deeper = Math.min(own - joint - least, (i < 3 ? MOST : GIVES) * pixel);
				if (deeper > 0.0F) {
					low = Math.min(low, own - deeper * BalanceDraw.smooth(counts[t]));
				}
			}
			return low;
		}
	}

	private static final Map<SteadyLimbs, Body> BY_LIMBS = new WeakHashMap<>();
	/** By who it is: a corpse goes on in what its body wore. */
	private static final Map<UUID, Body> BY_WHO = new LinkedHashMap<>(64, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<UUID, Body> eldest) {
			return size() > BODIES;
		}
	};

	private static final Map<ModelPart, Made> MODELS = new WeakHashMap<>();
	private static final Map<ModelPart, Bulk> HUNG = new WeakHashMap<>();
	private static final Map<BakedGeoModel, Map<String, Bulk>> GEO = new WeakHashMap<>();
	private static final Map<ItemQuads, Bulk> HATS = new IdentityHashMap<>();
	private static final Map<ItemQuads, Back> BACKS = new IdentityHashMap<>();
	private static final Map<Object, Bulk> OTHERS = new WeakHashMap<>();
	/** The same thing in another model (the armour of a corpse, the next body's) is the same. */
	private static final Map<Integer, Bulk> ALIKE = new HashMap<>();

	/** The body that's about to be drawn, and the one that was last: what comes after it with its state is worn by it. */
	private static @Nullable Body next, now;
	private static @Nullable ModelPart nextRoot, nowRoot;
	private static @Nullable Object nowState;
	private static final Matrix4f BASE = new Matrix4f(), AT = new Matrix4f(), IN = new Matrix4f(), TO = new Matrix4f();
	private static final Vector3f POINT = new Vector3f(), AWAY = new Vector3f();

	private WornBulk() {
	}

	/** What the body whose memory {@code limbs} is wears, as it's to be drawn at {@code time} on the model {@code root}. */
	static Body of(SteadyLimbs limbs, @Nullable UUID who, double time, boolean stands, ModelPart root) {
		Body body = BY_LIMBS.get(limbs);
		if (body == null) {
			body = who == null ? null : BY_WHO.get(who);
			if (body == null) {
				body = new Body();
				body.lay = !stands;
			}
			BY_LIMBS.put(limbs, body);
			if (who != null) {
				BY_WHO.put(who, body);
			}
		}
		body.moves(time);
		next = body;
		nextRoot = root;
		return body;
	}

	// ---- what is drawn

	/** A model is drawn with {@code state}, {@code see}: with see-through light or smoke, which nobody lies on. */
	public static void model(Model<?> model, @Nullable Object state, PoseStack pose, boolean see) {
		if (next == null && now == null) {
			return;
		}
		ModelPart root = model.root();
		if (next != null && root == nextRoot && state instanceof LivingEntityRenderState body && (body.getData(RagdollPose.KEY) != null || body.getData(RisePose.KEY) != null)) {
			now = next;
			nowRoot = root;
			nowState = state;
			next = null;
			nextRoot = null;
			pose.last().pose().invert(BASE);
			return;
		}
		if (now == null) {
			return;
		}
		if (state == nowState) {
			if (root != nowRoot && !see) {
				now.wears(made(root));
			}
		} else if (state instanceof LivingEntityRenderState) {
			done();
		} else if (!see && (model instanceof Model.Simple || state instanceof SkullModelBase.State)) {
			Bulk hung = HUNG.get(root);
			if (hung == null) {
				AT.set(pose.last().pose());
				BASE.mul(AT, IN);
				IN.scale(1.0F / 16.0F).translate(root.x, root.y, root.z).rotateZYX(root.zRot, root.yRot, root.xRot).scale(root.xScale, root.yScale, root.zScale);
				List<Vector3f> points = new ArrayList<>();
				cubes(root, IN, points);
				HUNG.put(root, hung = nearest(points, false));
			}
			now.wears(hung);
		}
	}

	/** An item is drawn: only one on the head is a hat, the rest is held or stuck in it. */
	public static void item(ItemQuads quads, PoseStack pose) {
		if (now == null) {
			return;
		}
		Bulk hat = HATS.get(quads);
		if (hat == null) {
			if (HATS.size() >= ITEMS) {
				HATS.clear();
			}
			BASE.mul(AT.set(pose.last().pose()), IN);
			List<Vector3f> points = new ArrayList<>();
			for (BakedQuad quad : quads.all()) {
				for (int i = 0; i < 4; i++) {
					points.add(IN.transformPosition(quad.position(i), new Vector3f()));
				}
			}
			HATS.put(quads, hat = nearest(points, true));
		}
		now.wears(hat);
	}

	/** A weapon carried on the back, where it was (pixels, from the neck), and the same one in other places. */
	private static final class Back {
		private final Vector3f at;
		private final Bulk thing;
		private final @Nullable Back other;
		private final int count;

		private Back(Vector3f at, Bulk thing, @Nullable Back other) {
			this.at = at;
			this.thing = thing;
			this.other = other;
			this.count = other == null ? 1 : other.count + 1;
		}
	}

	/** One in another place by less than this (pixels) is in the same, and no more of them than that are kept apart. */
	private static final float SAME = 0.5F;
	private static final int PLACES = 16;

	/** A weapon's picture is drawn flat on the body: it's carried on the back. */
	public static void back(ItemQuads quads, PoseStack pose) {
		if (now == null || nowRoot == null || !RiseFloor.top(nowRoot).hasChild("body")) {
			return;
		}
		BASE.mul(AT.set(pose.last().pose()), IN);
		onto(nowRoot, 5, TO).invert().scale(16.0F).mul(IN, IN);
		IN.transformPosition(POINT.set(0.5F));
		float size = IN.getScale(AWAY).x;
		if (!(size > 4.0F && size < 32.0F) || !(Math.abs(POINT.x) < 16.0F && Math.abs(POINT.y - 6.0F) < 16.0F && Math.abs(POINT.z) < 16.0F)) {
			// (a picture in a menu, drawn since)
			return;
		}
		Back first = BACKS.get(quads);
		for (Back back = first; back != null; back = back.other) {
			if (back.at.distanceSquared(POINT) < SAME * SAME) {
				now.wears(back.thing);
				return;
			}
		}
		if (BACKS.size() >= ITEMS) {
			BACKS.clear();
		}
		List<List<Vector3f>> all = none();
		for (BakedQuad quad : quads.all()) {
			for (int i = 0; i < 4; i++) {
				all.get(5).add(IN.transformPosition(quad.position(i), new Vector3f()));
			}
		}
		Back back = new Back(new Vector3f(POINT), bulk(all), first != null && first.count >= PLACES ? null : first);
		BACKS.put(quads, back);
		now.wears(back.thing);
	}

	/** Where {@code root}'s limb {@code i} is now, from where the model is drawn (pixels), in {@code out}. */
	private static Matrix4f onto(ModelPart root, int i, Matrix4f out) {
		ModelPart top = RiseFloor.top(root), part = RiseFloor.part(top, RiseFloor.PARTS[i]);
		posed(out.identity(), root);
		if (top != root) {
			posed(out, top);
		}
		if (i < 5 && RiseFloor.inTrunk(top, RiseFloor.PARTS[i])) {
			posed(out, top.getChild("body"));
			if (!top.getChild("body").hasChild(RiseFloor.PARTS[i])) {
				posed(out, RiseFloor.upper(top));
			}
		}
		if (part != null) {
			posed(out, part);
		}
		return out;
	}

	/** Whether what's drawn now may be worn by a limp body. */
	public static boolean asks() {
		return now != null;
	}

	/** {@code bone} of a GeckoLib model is drawn on the limb {@code part} (as in {@link RiseFloor#PARTS}). */
	public static void geo(BakedGeoModel model, String bone, int part) {
		if (now == null) {
			return;
		}
		Map<String, Bulk> bones = GEO.get(model);
		if (bones == null) {
			GEO.put(model, bones = new HashMap<>());
		}
		Bulk thing = bones.get(bone);
		if (thing == null) {
			List<List<Vector3f>> all = none();
			GeoBone on = model.getBone(bone).orElse(null);
			if (on != null) {
				PoseStack pose = new PoseStack();
				bone(on, pose, all.get(part), true);
				for (Vector3f point : all.get(part)) {
					// (up is down in the game's models, and right is left)
					point.set(on.pivotX() - point.x * 16.0F, on.pivotY() - point.y * 16.0F, point.z * 16.0F - on.pivotZ());
				}
			}
			bones.put(bone, thing = bulk(all));
		}
		now.wears(thing);
	}

	private static void bone(GeoBone bone, PoseStack pose, List<Vector3f> points, boolean first) {
		pose.pushPose();
		if (!first) {
			bone.translateToPivotPoint(pose);
			pose.last().pose().rotateZYX(bone.baseRotZ(), bone.baseRotY(), bone.baseRotX());
			bone.translateAwayFromPivotPoint(pose);
		}
		if (bone instanceof CuboidGeoBone boxes) {
			for (GeoCube cube : boxes.cubes) {
				pose.pushPose();
				cube.translateToPivotPoint(pose);
				cube.rotate(pose);
				cube.translateAwayFromPivotPoint(pose);
				for (GeoQuad quad : cube.quads()) {
					for (int i = 0; quad != null && i < quad.vertices().length; i++) {
						GeoVertex v = quad.vertices()[i];
						points.add(pose.last().pose().transformPosition(v.posX(), v.posY(), v.posZ(), new Vector3f()));
					}
				}
				pose.popPose();
			}
		}
		for (GeoBone child : bone.children()) {
			bone(child, pose, points, false);
		}
		pose.popPose();
	}

	/** Something of another make, {@code key}, is drawn with {@code state}; {@code points}: for each of {@link RiseFloor#PARTS}, asked once. */
	static void other(Object key, Object state, Supplier<List<List<Vector3f>>> points) {
		if (now == null || state != nowState) {
			return;
		}
		Bulk thing = OTHERS.get(key);
		if (thing == null) {
			OTHERS.put(key, thing = bulk(points.get()));
		}
		now.wears(thing);
	}

	/** Nothing drawn from here on is on that body. */
	private static void done() {
		now = null;
		nowRoot = null;
		nowState = null;
	}

	// ---- how big it is

	/** A model as it was measured with those of its limbs shown, and the same one with others. */
	private static final class Made {
		private final int shown;
		private final Bulk thing;
		private @Nullable Made other;

		private Made(int shown, Bulk thing) {
			this.shown = shown;
			this.thing = thing;
		}
	}

	private static Bulk made(ModelPart model) {
		ModelPart root = RiseFloor.top(model);
		int shown = 0;
		for (int i = 0; i < LIMBS.length; i++) {
			ModelPart part = RiseFloor.part(root, RiseFloor.PARTS[i]);
			if (model.visible && root.visible && part != null && part.visible) {
				shown |= 1 << i;
			}
		}
		Made first = MODELS.get(root);
		for (Made made = first; made != null; made = made.other) {
			if (made.shown == shown) {
				return made.thing;
			}
		}
		List<List<Vector3f>> all = none();
		for (int i = 0; i < LIMBS.length; i++) {
			if ((shown & 1 << i) != 0) {
				cubes(RiseFloor.part(root, RiseFloor.PARTS[i]), new Matrix4f(), all.get(i), i == 5);
			}
		}
		Made made = new Made(shown, bulk(all));
		made.other = first;
		MODELS.put(root, made);
		return made.thing;
	}

	static List<List<Vector3f>> none() {
		List<List<Vector3f>> all = new ArrayList<>();
		for (int i = 0; i < LIMBS.length; i++) {
			all.add(new ArrayList<>());
		}
		return all;
	}

	/** The corners of all that's shown of {@code part}, {@code at} being where its own pixels are. */
	private static void cubes(ModelPart part, Matrix4f at, List<Vector3f> points) {
		cubes(part, at, points, false);
	}

	/** {@code trunk}: less the head and the limbs that hang from it. */
	private static void cubes(ModelPart part, Matrix4f at, List<Vector3f> points, boolean trunk) {
		ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		for (ModelPart.Cube cube : access.jaymoskitchen$cubes()) {
			// (not by its size: that leaves out how far it's puffed out)
			for (ModelPart.Polygon polygon : cube.polygons) {
				for (ModelPart.Vertex v : polygon.vertices()) {
					points.add(at.transformPosition(v.x(), v.y(), v.z(), new Vector3f()));
				}
			}
		}
		for (Map.Entry<String, ModelPart> entry : access.jaymoskitchen$children().entrySet()) {
			ModelPart child = entry.getValue();
			// (not the halves it's cut in to be folded)
			if (child.visible && !entry.getKey().startsWith("jaymoskitchen_") && !(trunk && Arrays.asList(RiseFloor.PARTS).contains(entry.getKey()))) {
				PartPose rest = child.getInitialPose();
				cubes(child, new Matrix4f(at).translate(rest.x(), rest.y(), rest.z()).rotateZYX(rest.zRot(), rest.yRot(), rest.xRot())
					.scale(rest.xScale(), rest.yScale(), rest.zScale()), points);
			}
		}
	}

	/** What is made of {@code points} (blocks, as the body's model has them), on the limb it's nearest to; {@code hat}: only on the head. */
	private static Bulk nearest(List<Vector3f> points, boolean hat) {
		ModelPart root = nowRoot;
		if (points.isEmpty() || root == null) {
			return NONE;
		}
		Vector3f middle = new Vector3f();
		for (Vector3f point : points) {
			middle.add(point.mul(16.0F));
		}
		middle.div(points.size());
		int on = -1;
		float near = NEAR;
		Matrix4f its = null;
		for (int i = 0; i < LIMBS.length; i++) {
			if (RiseFloor.part(RiseFloor.top(root), RiseFloor.PARTS[i]) == null) {
				continue;
			}
			Matrix4f to = onto(root, i, new Matrix4f()).invert();
			to.transformPosition(middle, POINT);
			float[] limb = LIMBS[i];
			float x = Math.max(0.0F, Math.max(limb[0] - POINT.x, POINT.x - limb[3])), y = Math.max(0.0F, Math.max(limb[1] - POINT.y, POINT.y - limb[4])),
				z = Math.max(0.0F, Math.max(limb[2] - POINT.z, POINT.z - limb[5])), far = (float) Math.sqrt(x * x + y * y + z * z);
			if (far < near) {
				near = far;
				on = i;
				its = to;
			}
		}
		if (its == null || hat && on != 0) {
			return NONE;
		}
		List<List<Vector3f>> all = none();
		for (Vector3f point : points) {
			all.get(on).add(its.transformPosition(point));
		}
		return bulk(all);
	}

	private static void posed(Matrix4f at, ModelPart part) {
		at.translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot).scale(part.xScale, part.yScale, part.zScale);
	}

	/** Every way a limb may lie: what stands out furthest in one of these is kept. */
	private static final float[][] WAYS = new float[26][];

	static {
		int n = 0;
		for (int i = 0; i < 27; i++) {
			if (i != 13) {
				WAYS[n++] = new float[] {i % 3 - 1, i / 3 % 3 - 1, i / 9 - 1};
			}
		}
	}

	/** {@code all}: the corners on each of {@link RiseFloor#PARTS} (pixels from its joint). */
	private static Bulk bulk(List<List<Vector3f>> all) {
		Bulk thing = new Bulk();
		boolean any = false;
		for (int i = 0; i < LIMBS.length; i++) {
			float[] limb = LIMBS[i];
			boolean out = false;
			for (Vector3f v : all.get(i)) {
				v.set(Math.clamp(v.x, limb[0] - MOST, limb[3] + MOST), Math.clamp(v.y, limb[1] - MOST, i == 5 ? TRUNK : limb[4] + MOST),
					Math.clamp(v.z, limb[2] - MOST, limb[5] + MOST));
				out |= v.x < limb[0] - SKIN || v.x > limb[3] + SKIN || v.y < limb[1] - SKIN || v.y > limb[4] + (i == 5 ? 1.0F : 0.0F) + SKIN
					|| v.z < limb[2] - SKIN || v.z > limb[5] + SKIN;
			}
			if (out) {
				thing.points[i] = outermost(all.get(i), i == 1 || i == 2 ? LimbFolds.ELBOW : i == 3 || i == 4 ? LimbFolds.KNEE : Float.NaN);
				any = true;
			}
		}
		if (!any) {
			return NONE;
		}
		Bulk same = ALIKE.putIfAbsent(Arrays.deepHashCode(thing.points), thing);
		return same != null && Arrays.deepEquals(same.points, thing.points) ? same : thing;
	}

	/** The corners that are the furthest of all in one of {@link #WAYS}, above the fold and below it, each once. */
	private static float[] outermost(List<Vector3f> all, float fold) {
		float[] out = new float[3 * 2 * WAYS.length];
		int count = 0;
		for (int half = Float.isNaN(fold) ? 1 : 0; half < 2; half++) {
			for (float[] way : WAYS) {
				Vector3f best = null;
				float far = -Float.MAX_VALUE;
				for (Vector3f v : all) {
					float d = way[0] * v.x + way[1] * v.y + way[2] * v.z;
					if (d > far + 1.0E-3F && (Float.isNaN(fold) || v.y <= fold == (half == 0))) {
						far = d;
						best = v;
					}
				}
				boolean has = best == null;
				for (int p = 0; p < count && !has; p += 3) {
					has = out[p] == best.x && out[p + 1] == best.y && out[p + 2] == best.z;
				}
				if (!has) {
					out[count++] = best.x;
					out[count++] = best.y;
					out[count++] = best.z;
				}
			}
		}
		return Arrays.copyOf(out, count);
	}
}
