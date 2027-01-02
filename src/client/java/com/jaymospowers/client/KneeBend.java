package com.jaymospowers.client;

import com.jaymospowers.client.mixin.ModelPartCubesAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.18) Andy: "crouching looks like a split right now, the back leg is fine, but the front leg should bend at the knee,
 * and stay bent while firing". A leg is one straight box, so for the one draw of a model on one knee its boxes are swapped
 * for bent copies ({@link #bend}, put back by {@link #restore} once that model is drawn): every side cut in two at
 * {@link #KNEE}, the shin swung back about the middle of the leg, and the cut itself tilted halfway so the two halves meet.
 * The texture is cut with it, so skin, trousers, armour and MCA bodies all bend the same way. Boxes that are drawn by
 * other mods' fast paths (Sodium's) are drawn by us while bent, then handed back.
 * <p>
 * (0.19.30) Elbows too, and joints that fold sideways: {@link #bend(ModelPart, float, float, boolean)} cuts at any height
 * down the part and can swing the lower half about the part's own Z (across, in the plane the part sweeps in with its
 * zRot) instead of X. The crawl folds its forearms and shins flat along the ground that way ({@code CrawlPose}).
 */
public final class KneeBend {
	/** The knee: this far down the leg from the hip (pixels; half of a 12 pixel leg). */
	static final float KNEE = 6.0F;
	/** The cut at the knee tilts at most this far (radians), so a very deep bend doesn't stretch it out of shape. */
	static final float MAX_HALF = 0.8F;
	private static final float EPS = 0.001F;

	/** Parts drawn bent just now. */
	private static final List<Folded> SWAPPED = new ArrayList<>();
	/** Each part's bent boxes, made once and kept on it. */
	public interface Kept {
		@Nullable Object jaymospowers$folded();

		void jaymospowers$folded(Object folded);
	}

	private static @Nullable Folded folded(ModelPart part) {
		return (Folded) ((Kept) (Object) part).jaymospowers$folded();
	}

	// (the render thread's own, used over and over: nothing is made anew for a body that's drawn)
	private static final List<ModelPart> PARTS = new ArrayList<>();
	private static final BiConsumer<String, ModelPart> ADD = (name, part) -> PARTS.add(part);

	/** A part's own boxes and their bent copies. */
	private static final class Folded {
		/** The part, while it's drawn bent. */
		@Nullable ModelPart part;
		List<ModelPart.Cube> plain = List.of();
		final List<ModelPart.Cube> bent = new ArrayList<>();

		/** Whether the bent copies are of these very boxes. */
		boolean of(List<ModelPart.Cube> cubes) {
			int size = cubes.size();
			if (this.bent.size() != size) {
				return false;
			}
			for (int i = 0; i < size; i++) {
				ModelPart.Cube cube = cubes.get(i);
				if (this.bent.get(i) != cube && ((Bent) this.bent.get(i)).cube != cube) {
					return false;
				}
			}
			return true;
		}
	}

	private KneeBend() {
	}

	/**
	 * Draw {@code leg} (and what hangs straight off it, like the trouser layer) bent at the knee by {@code angle} radians,
	 * the shin swinging back, until {@link #restore}. Only call it right before the model is drawn.
	 */
	public static void bend(ModelPart leg, float angle) {
		bend(leg, angle, KNEE, false);
	}

	/**
	 * (0.19.30) Draw {@code limb} bent at {@code joint} pixels down it by {@code angle} radians until {@link #restore}: about
	 * its X (+ swings the lower half back, as a knee) or, {@code sideways}, about its Z (+ swings it toward -X, the way a
	 * + zRot turns the whole part). Only call it right before the model is drawn.
	 */
	public static void bend(ModelPart limb, float angle, float joint, boolean sideways) {
		ModelPart leg = limb;
		if (Math.abs(angle) < EPS) {
			return;
		}
		float scythe = ScytheBend.angle(leg);
		if (scythe != 0.0F) {
			// (the Dark Scythe's own bend: the deeper of the two is the limb's)
			ScytheBend.off(leg, scythe);
			if (!sideways && Math.abs(scythe) > Math.abs(angle)) {
				angle = scythe;
			}
		}
		List<ModelPart> parts = all(leg);
		for (int p = 0; p < parts.size(); p++) {
			ModelPart part = parts.get(p);
			// (a fold ahead or back is the same wherever the part is to the side)
			if (part != leg && (sideways && part.x != 0.0F || part.y != 0.0F || part.z != 0.0F || part.xRot != 0.0F || part.yRot != 0.0F
				|| part.zRot != 0.0F)) {
				continue;
			}
			ModelPartCubesAccessor access = (ModelPartCubesAccessor) (Object) part;
			List<ModelPart.Cube> cubes = access.jaymospowers$cubes();
			if (cubes.isEmpty()) {
				continue;
			}
			Folded folded = folded(part);
			if (folded == null) {
				((Kept) (Object) part).jaymospowers$folded(folded = new Folded());
			} else if (folded.part != null) {
				continue;
			}
			if (!folded.of(cubes)) {
				folded.bent.clear();
				for (int i = 0; i < cubes.size(); i++) {
					ModelPart.Cube cube = cubes.get(i);
					folded.bent.add(cube instanceof Bent already ? already : new Bent(cube));
				}
			}
			for (int i = 0; i < folded.bent.size(); i++) {
				Bent b = (Bent) folded.bent.get(i);
				b.angle = angle;
				b.joint = joint;
				b.sideways = sideways;
			}
			folded.part = part;
			folded.plain = cubes;
			SWAPPED.add(folded);
			access.jaymospowers$setCubes(folded.bent);
		}
	}

	/** {@code limb} and all that hangs on it. */
	private static List<ModelPart> all(ModelPart limb) {
		PARTS.clear();
		PARTS.add(limb);
		for (int i = 0; i < PARTS.size(); i++) {
			((ModelPartCubesAccessor) (Object) PARTS.get(i)).jaymospowers$children().forEach(ADD);
		}
		return PARTS;
	}

	private static @Nullable Bent bent(ModelPart part) {
		Folded folded = folded(part);
		if (folded != null && folded.part != null) {
			return (Bent) folded.bent.getFirst();
		}
		if (((ModelPartCubesAccessor) (Object) part).jaymospowers$cubes().isEmpty()) {
			// (a limb that is only what hangs on it folds all the same)
			List<ModelPart> parts = all(part);
			for (int i = 1; i < parts.size(); i++) {
				folded = folded(parts.get(i));
				if (folded != null && folded.part != null) {
					return (Bent) folded.bent.getFirst();
				}
			}
		}
		return null;
	}

	/** Whether {@code limb} has anything to fold: of a boot's model the arms haven't. */
	public static boolean has(ModelPart limb) {
		List<ModelPart> parts = all(limb);
		for (int i = 0; i < parts.size(); i++) {
			if (!((ModelPartCubesAccessor) (Object) parts.get(i)).jaymospowers$cubes().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** How {@code part} is bent now: the angle, the joint and 1 if sideways, or null if it's straight. */
	public static float @Nullable [] of(ModelPart part) {
		float[] out = new float[3];
		return read(part, out, 0) ? out : null;
	}

	/** The same from {@code at} on in {@code out}, which is left as it is if {@code part} is straight; whether it isn't. */
	public static boolean read(ModelPart part, float[] out, int at) {
		Bent b = bent(part);
		if (b == null) {
			float scythe = ScytheBend.angle(part);
			if (scythe == 0.0F) {
				return false;
			}
			out[at] = scythe;
			out[at + 1] = ScytheBend.joint(part);
			out[at + 2] = 0.0F;
			return true;
		}
		out[at] = b.angle;
		out[at + 1] = b.joint;
		out[at + 2] = b.sideways ? 1.0F : 0.0F;
		return true;
	}

	/** {@code limb} bent by {@code angle} more than it is, if it folds that way already; or bent, if it's straight. */
	public static void more(ModelPart limb, float angle, float joint, boolean sideways) {
		if (Math.abs(angle) < EPS) {
			return;
		}
		if (bent(limb) == null) {
			float scythe = ScytheBend.angle(limb);
			if (scythe != 0.0F) {
				ScytheBend.off(limb, scythe);
			}
			bend(limb, sideways ? angle : angle + scythe, joint, sideways);
			return;
		}
		List<ModelPart> parts = all(limb);
		for (int p = 0; p < parts.size(); p++) {
			Folded folded = folded(parts.get(p));
			for (int i = 0; folded != null && folded.part != null && i < folded.bent.size(); i++) {
				Bent bent = (Bent) folded.bent.get(i);
				if (bent.sideways == sideways) {
					bent.angle += angle;
				}
			}
		}
	}

	/** Every bent part back to its own boxes. */
	public static void restore() {
		for (int i = 0; i < SWAPPED.size(); i++) {
			Folded folded = SWAPPED.get(i);
			((ModelPartCubesAccessor) (Object) folded.part).jaymospowers$setCubes(folded.plain);
			folded.part = null;
			folded.plain = List.of();
		}
		SWAPPED.clear();
		ScytheBend.back();
	}

	/** A box drawn bent at the knee. */
	static final class Bent extends ModelPart.Cube {
		final ModelPart.Cube cube;
		float angle;
		/** (0.19.30) Where the joint is (pixels down the part), and whether it folds about Z. */
		float joint = KNEE;
		boolean sideways;

		Bent(ModelPart.Cube cube) {
			// (no faces of its own: it draws the original's)
			super(0, 0, cube.minX, cube.minY, cube.minZ, cube.maxX - cube.minX, cube.maxY - cube.minY, cube.maxZ - cube.minZ, 0.0F, 0.0F,
				0.0F, false, 64.0F, 64.0F, EnumSet.noneOf(Direction.class));
			this.cube = cube;
		}

		/** The box's sides as they're cut at {@link #cutAt}. */
		private Side @Nullable [] sides;
		private float cutAt;

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
			float joint = this.joint;
			if (this.cube.maxY <= joint + EPS) {
				// all thigh
				this.cube.compile(pose, out, light, overlay, color);
				return;
			}
			if (this.sides == null || this.cutAt != joint) {
				this.sides = new Side[this.cube.polygons.length];
				this.cutAt = joint;
				for (int i = 0; i < this.sides.length; i++) {
					this.sides[i] = Side.of(this.cube.polygons[i], joint, this.cube.minY >= joint - EPS);
				}
			}
			BEND.set(this.angle, joint, (this.cube.minX + this.cube.maxX) * 0.5F, (this.cube.minZ + this.cube.maxZ) * 0.5F, this.sideways);
			for (Side side : this.sides) {
				if (side.thigh != null) {
					emit(pose, out, side.thigh, false, TURNED.set(side.normal), light, overlay, color);
				}
				if (side.shin != null) {
					emit(pose, out, side.shin, side.whole, BEND.turn(TURNED.set(side.normal)), light, overlay, color);
				}
			}
		}

		/** {@code whole}: every corner swings with the shin; otherwise corners past the knee do, and those on it tilt halfway. */
		private static void emit(PoseStack.Pose pose, VertexConsumer out, ModelPart.Vertex[] v, boolean whole, Vector3f n, int light, int overlay, int color) {
			pose.transformNormal(n, NORMAL);
			Matrix4f matrix = pose.pose();
			Vector3f at = AT;
			for (ModelPart.Vertex vertex : v) {
				BEND.place(vertex, whole, at);
				matrix.transformPosition(at.x() / 16.0F, at.y() / 16.0F, at.z() / 16.0F, at);
				out.addVertex(at.x(), at.y(), at.z(), color, vertex.u(), vertex.v(), overlay, light, NORMAL.x(), NORMAL.y(), NORMAL.z());
			}
		}
	}

	private static final Vector3f NORMAL = new Vector3f(), AT = new Vector3f(), TURNED = new Vector3f();
	private static final Knee BEND = new Knee();

	/** One side of a box, cut at the knee: what's drawn as the thigh and as the shin (null: nothing), and whether it's all shin. */
	private record Side(ModelPart.Vertex @Nullable [] thigh, ModelPart.Vertex @Nullable [] shin, boolean whole, Vector3fc normal) {
		static Side of(ModelPart.Polygon polygon, float joint, boolean allShin) {
			ModelPart.Vertex[] v = polygon.vertices();
			boolean above = true, below = true;
			for (ModelPart.Vertex vertex : v) {
				above &= vertex.y() <= joint + EPS;
				below &= vertex.y() >= joint - EPS;
			}
			if (allShin || below && !above) {
				return new Side(null, v, true, polygon.normal());
			}
			// (one running past the knee, as thigh and shin; whole if it isn't a box side after all)
			Side cut = above ? null : split(v, joint, polygon.normal());
			return cut == null ? new Side(v, null, false, polygon.normal()) : cut;
		}

		private static @Nullable Side split(ModelPart.Vertex[] v, float joint, Vector3fc normal) {
			if (v.length != 4) {
				return null;
			}
			ModelPart.Vertex[] thigh = new ModelPart.Vertex[4], shin = new ModelPart.Vertex[4];
			for (int i = 0; i < 4; i++) {
				ModelPart.Vertex partner = null;
				for (ModelPart.Vertex o : v) {
					if (o != v[i] && Math.abs(o.x() - v[i].x()) < EPS && Math.abs(o.z() - v[i].z()) < EPS && Math.abs(o.y() - v[i].y()) > EPS) {
						partner = o;
						break;
					}
				}
				if (partner == null) {
					return null;
				}
				ModelPart.Vertex top = v[i].y() < partner.y() ? v[i] : partner;
				ModelPart.Vertex bottom = top == v[i] ? partner : v[i];
				float f = (joint - top.y()) / (bottom.y() - top.y());
				ModelPart.Vertex mid = new ModelPart.Vertex(Mth.lerp(f, top.x(), bottom.x()), joint, Mth.lerp(f, top.z(), bottom.z()), Mth.lerp(f, top.u(), bottom.u()),
					Mth.lerp(f, top.v(), bottom.v()));
				// the thigh: the top corners as they are, the bottom ones cut at the knee; the shin: from the cut down
				thigh[i] = v[i].y() < joint ? v[i] : mid;
				shin[i] = v[i].y() > joint ? v[i] : mid;
			}
			return new Side(thigh, shin, false, normal);
		}
	}

	/**
	 * The bend: the shin swung back by {@code angle} about the leg's middle at the knee ({@code joint} down it); (0.19.30) or,
	 * {@code sideways}, swung across about the part's middle ({@code xc}) in its X-Y plane.
	 */
	private static final class Knee {
		private float angle = Float.NaN, joint, xc, zc, sin, cos, tilt;
		private boolean sideways;

		void set(float angle, float joint, float xc, float zc, boolean sideways) {
			if (angle != this.angle) {
				this.angle = angle;
				this.sin = Mth.sin(angle);
				this.cos = Mth.cos(angle);
				this.tilt = (float) Math.tan(Mth.clamp(angle * 0.5F, -MAX_HALF, MAX_HALF));
			}
			this.joint = joint;
			this.xc = xc;
			this.zc = zc;
			this.sideways = sideways;
		}

		/** A corner where it's drawn (in the part's pixels). */
		void place(ModelPart.Vertex v, boolean shin, Vector3f at) {
			float dy = v.y() - this.joint;
			if (!shin && dy < -EPS) {
				at.set(v.x(), v.y(), v.z());
				return;
			}
			if (this.sideways) {
				float dx = v.x() - this.xc;
				if (!shin && dy <= EPS) {
					// on the cut: tilted halfway across
					at.set(v.x(), this.joint + dx * this.tilt, v.z());
				} else {
					at.set(this.xc + dx * this.cos - dy * this.sin, this.joint + dx * this.sin + dy * this.cos, v.z());
				}
				return;
			}
			float dz = v.z() - this.zc;
			if (!shin && dy <= EPS) {
				// on the cut: tilted halfway, stretched so the leg keeps its depth
				at.set(v.x(), this.joint - dz * this.tilt, v.z());
			} else {
				at.set(v.x(), this.joint + dy * this.cos - dz * this.sin, this.zc + dy * this.sin + dz * this.cos);
			}
		}

		Vector3f turn(Vector3f n) {
			if (this.sideways) {
				return n.set(n.x() * this.cos - n.y() * this.sin, n.x() * this.sin + n.y() * this.cos, n.z());
			}
			return n.set(n.x(), n.y() * this.cos - n.z() * this.sin, n.y() * this.sin + n.z() * this.cos);
		}
	}
}
