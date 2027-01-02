package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.client.mixin.ModelPartCubesAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * A coat on the trunk that hangs down over the thighs, made in one stiff box: each step and every stance had a thigh go through it. Below
 * the belt it's drawn in four, in front and behind, right and left, each of which a thigh that comes against it takes along. With the legs
 * straight down it's as it was made. Only the picture: the model it's taken from isn't changed.
 */
final class HungCoat {
	/** The belt, where the hanging part starts; a box from over {@link #HIGH} to under {@link #LOW}, and no thinner than {@link #THICK}, is such a coat (pixels). */
	private static final float BELT = 8.0F, HIGH = 4.0F, LOW = 15.0F, THICK = 3.0F;
	/** Half as thick as a leg is, bare and in armour, and how deep one may press into the cloth (pixels). */
	private static final float LEG = 2.25F, PLATED = 3.1F, GRAZE = 0.3F;
	/** How far each part swings at the most (radians). */
	private static final float MOST = 1.75F;
	/** Where down a leg it's looked at (pixels). */
	private static final float[] DOWN = {0.0F, 3.0F, 6.0F, 9.0F, 12.0F};
	private static final float KNEE = 6.0F;

	/** What's drawn. */
	final ModelPart part;
	/** The picture it was last used in. */
	long used;
	/** How far down from the belt it goes (pixels). */
	private float length;
	/** In front on the right and the left, behind on the right and the left. */
	private final ModelPart[] hung = new ModelPart[4];

	// (the render thread's own, used over and over)
	private static final Quaternionf TRUNK = new Quaternionf(), TURN = new Quaternionf();
	private static final Vector3f HIP = new Vector3f(), POINT = new Vector3f();
	private static final float[] SWING = new float[4];

	private HungCoat(ModelPart part) {
		this.part = part;
	}

	/** Whether {@code part} is such a coat. */
	static boolean is(ModelPart part) {
		for (ModelPart.Cube cube : ((ModelPartCubesAccessor) (Object) part).jaymoskitchen$cubes()) {
			if (is(cube)) {
				return true;
			}
		}
		return false;
	}

	private static boolean is(ModelPart.Cube cube) {
		return cube.minY < HIGH && cube.maxY > LOW && cube.maxZ - cube.minZ > THICK && cube.minX < 0.0F && cube.maxX > 0.0F && cube.minZ < 0.0F && cube.maxZ > 0.0F;
	}

	/** {@code coat} in its parts. */
	static HungCoat of(ModelPart coat) {
		ModelPartCubesAccessor access = (ModelPartCubesAccessor) (Object) coat;
		List<ModelPart.Cube> whole = new ArrayList<>();
		List<List<ModelPart.Cube>> low = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		float front = 0.0F, back = 0.0F, hem = 0.0F;
		for (ModelPart.Cube cube : access.jaymoskitchen$cubes()) {
			if (is(cube)) {
				// (its faces are where it's drawn: a box made bigger all round doesn't say so itself)
				for (ModelPart.Polygon face : cube.polygons) {
					for (ModelPart.Vertex v : face.vertices()) {
						front = Math.min(front, v.z());
						back = Math.max(back, v.z());
						hem = Math.max(hem, v.y());
					}
				}
			}
		}
		for (ModelPart.Cube cube : access.jaymoskitchen$cubes()) {
			if (!is(cube)) {
				whole.add(cube);
				continue;
			}
			for (ModelPart.Polygon face : cube.polygons) {
				if (hem(face)) {
					continue;
				}
				add(whole, cut(face, 1, BELT, false), 0.0F);
				ModelPart.Polygon under = cut(face, 1, BELT, true);
				for (int i = 0; i < 4 && under != null; i++) {
					ModelPart.Polygon side = cut(under, 0, 0.0F, (i & 1) == 1);
					add(low.get(i), side == null ? null : cut(side, 2, 0.0F, i >= 2), i < 2 ? front : back);
				}
			}
		}
		Map<String, ModelPart> children = new LinkedHashMap<>(access.jaymoskitchen$children());
		HungCoat made = new HungCoat(new ModelPart(whole, children));
		made.length = hem - BELT;
		for (int i = 0; i < 4; i++) {
			ModelPart hung = made.hung[i] = new ModelPart(low.get(i), Map.of());
			hung.y = BELT;
			hung.z = i < 2 ? front : back;
			children.put("hung" + i, hung);
		}
		return made;
	}

	/** Hangs it on a {@code trunk} over its legs, whose knees are folded as {@code bends} has it ({@link DrawnPoses#legs}). */
	void hang(ModelPart trunk, ModelPart right, ModelPart left, float[] bends, boolean plated) {
		SWING[0] = SWING[1] = SWING[2] = SWING[3] = 0.0F;
		TRUNK.rotationZYX(trunk.zRot, trunk.yRot, trunk.xRot).conjugate();
		float thick = plated ? PLATED : LEG;
		for (int i = 0; i < 2; i++) {
			ModelPart leg = i == 0 ? right : left;
			if (!leg.visible) {
				continue;
			}
			TRUNK.transform(HIP.set(leg.x - trunk.x, leg.y - trunk.y, leg.z - trunk.z));
			TURN.rotationZYX(leg.zRot, leg.yRot, leg.xRot).premul(TRUNK);
			for (float down : DOWN) {
				if (down > KNEE && down - 3.0F <= KNEE) {
					// (from here on the shin)
					HIP.add(TURN.transform(POINT.set(0.0F, KNEE, 0.0F)));
					TURN.rotateX(bends[3 * i]);
				}
				for (int k = 0; k < 4; k++) {
					boolean behind = k >= 2;
					TURN.transform(POINT.set((k & 1) == 0 ? -thick : thick, down > KNEE ? down - KNEE : down, behind ? thick : -thick)).add(HIP);
					float low = POINT.y - BELT, out = (behind ? POINT.z - this.hung[2].z : this.hung[0].z - POINT.z) - GRAZE;
					// (what's over the belt is the coat's upper part's: less and less the higher it is)
					float swing = out <= 0.0F || low <= -3.0F ? 0.0F : Math.min(MOST, (float) Math.atan2(out, Math.max(low, 0.0F) + 0.5F)) * Math.min(1.0F, 1.0F + low / 3.0F);
					// (and what's under its hem is out of it)
					swing *= Mth.clamp((this.length + 2.0F - Mth.sqrt(low * low + Math.max(out, 0.0F) * Math.max(out, 0.0F))) / 3.0F, 0.0F, 1.0F);
					// (a leg that's over on the other side takes that one along too)
					int to = behind ? 2 : 0;
					SWING[to] = Math.max(SWING[to], swing * Mth.clamp(0.5F - POINT.x, 0.0F, 1.0F));
					SWING[to + 1] = Math.max(SWING[to + 1], swing * Mth.clamp(0.5F + POINT.x, 0.0F, 1.0F));
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			this.hung[i].xRot = i < 2 ? -SWING[i] : SWING[i];
		}
	}

	private static void add(List<ModelPart.Cube> to, ModelPart.@Nullable Polygon face, float z) {
		if (face != null) {
			to.add(new Sheet(z == 0.0F ? face : moved(face, z)));
		}
	}

	/** Whether {@code face} is the underside of a coat: it is open there, the legs come out of it. */
	private static boolean hem(ModelPart.Polygon face) {
		for (ModelPart.Vertex v : face.vertices()) {
			if (v.y() < LOW) {
				return false;
			}
		}
		return true;
	}

	/** {@code face} seen from the belt at {@code z}. */
	private static ModelPart.Polygon moved(ModelPart.Polygon face, float z) {
		ModelPart.Vertex[] to = face.vertices().clone();
		for (int i = 0; i < to.length; i++) {
			to[i] = new ModelPart.Vertex(to[i].x(), to[i].y() - BELT, to[i].z() - z, to[i].u(), to[i].v());
		}
		return new ModelPart.Polygon(to, face.normal());
	}

	private static float of(ModelPart.Vertex v, int axis) {
		return axis == 0 ? v.x() : axis == 1 ? v.y() : v.z();
	}

	/** What of a box's {@code face} is beyond {@code at} on an {@code axis} ({@code over}) or short of it; null if nothing is. */
	private static ModelPart.@Nullable Polygon cut(ModelPart.Polygon face, int axis, float at, boolean over) {
		ModelPart.Vertex[] from = face.vertices();
		float least = Float.MAX_VALUE, most = -Float.MAX_VALUE;
		for (ModelPart.Vertex v : from) {
			least = Math.min(least, of(v, axis));
			most = Math.max(most, of(v, axis));
		}
		if (over ? most <= at : least >= at) {
			return null;
		}
		if (over ? least >= at : most <= at) {
			return face;
		}
		// (four corners, two on either side of it: those that are out go along their own edges)
		int n = from.length;
		ModelPart.Vertex[] to = from.clone();
		for (int i = 0; i < n; i++) {
			ModelPart.Vertex v = from[i], before = from[(i + n - 1) % n], after = from[(i + 1) % n];
			if (over ? of(v, axis) < at : of(v, axis) > at) {
				ModelPart.Vertex in = (over ? of(after, axis) >= at : of(after, axis) <= at) ? after : before;
				float t = (at - of(in, axis)) / (of(v, axis) - of(in, axis));
				to[i] = new ModelPart.Vertex(Mth.lerp(t, in.x(), v.x()), Mth.lerp(t, in.y(), v.y()), Mth.lerp(t, in.z(), v.z()), Mth.lerp(t, in.u(), v.u()),
					Mth.lerp(t, in.v(), v.v()));
			}
		}
		return new ModelPart.Polygon(to, face.normal());
	}

	/** One face, a box without thickness. (Its own way of drawing itself: other mods draw a box from how it was made.) */
	private static final class Sheet extends ModelPart.Cube {
		private static final Vector3f NORMAL = new Vector3f(), AT = new Vector3f();
		private final ModelPart.Polygon face;

		Sheet(ModelPart.Polygon face) {
			this(face, face.vertices());
		}

		private Sheet(ModelPart.Polygon face, ModelPart.Vertex[] v) {
			this(face, Math.min(v[0].x(), v[2].x()), Math.min(v[0].y(), v[2].y()), Math.min(v[0].z(), v[2].z()), Math.abs(v[0].x() - v[2].x()),
				Math.abs(v[0].y() - v[2].y()), Math.abs(v[0].z() - v[2].z()));
		}

		private Sheet(ModelPart.Polygon face, float x, float y, float z, float wide, float high, float deep) {
			super(0, 0, x, y, z, wide, high, deep, 0.0F, 0.0F, 0.0F, false, 64.0F, 32.0F, Set.of());
			this.face = face;
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
			Vector3fc own = this.face.normal();
			Vector3f n = pose.transformNormal(own.x(), own.y(), own.z(), NORMAL);
			for (ModelPart.Vertex v : this.face.vertices()) {
				Vector3f at = pose.pose().transformPosition(v.worldX(), v.worldY(), v.worldZ(), AT);
				out.addVertex(at.x, at.y, at.z, color, v.u(), v.v(), overlay, light, n.x, n.y, n.z);
			}
		}
	}
}
