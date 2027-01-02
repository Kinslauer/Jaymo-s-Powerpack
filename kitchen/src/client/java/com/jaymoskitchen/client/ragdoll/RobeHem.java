package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.mixin.ModelPartAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The long coat of a villager, a witch or an illager is one stiff box from the neck to below the knees, and a leg that walks comes
 * out through the front and back of it. For the one draw it's cut at the hips, and what hangs below is widened to where the legs
 * are, as cloth is pushed out by them: nothing at the hips, the most at the hem.
 * <p>
 * The render thread's own; each model's coat is cut once and nothing is made anew for a body that's drawn.
 */
public final class RobeHem {
	/** A coat hangs at least so far (pixels) below the trunk under it. */
	private static final float HANGS = 5.0F;
	/** Cloth lies so far off a leg (pixels), and is pushed out no further than this at the hem. */
	private static final float OFF = 0.25F, MOST = 7.0F;
	/** A leg pushes the cloth from this far under the hips on (pixels): what is higher is in the joint. */
	private static final float UNDER = 2.5F;
	/** A thigh turned from the trunk by less than the first (its cosine) pushes the coat all the way, and one raised past the second not at all: the coat has slipped off it. */
	private static final float HANGING = 0.6F, RAISED = 0.3F;
	private static final float EDGE = 1.0E-3F;
	private static final String NAME = "jaymoskitchen_hem";

	private static final Map<ModelPart, RobeHem> COATS = new WeakHashMap<>();
	/** For a model without such a coat. */
	private static final RobeHem NONE = new RobeHem();
	/** How far this draw's knees are folded (radians). */
	private static final float[] BENDS = new float[2];
	private static final Vector3f AT = new Vector3f();
	/** The one that's hung for the draw going on. */
	private static @Nullable RobeHem hung;

	/** The part whose box the coat is, its boxes as they are and with the coat cut short, and the skirt cut off it. */
	private ModelPart holder, skirt;
	private List<ModelPart.Cube> plain, cut;
	private Cloth cloth;

	private RobeHem() {
	}

	/** Before the knees of a model are folded. */
	public static void begin() {
		BENDS[0] = BENDS[1] = 0.0F;
		back();
	}

	/** The right (0) or left knee is folded so far for this draw. */
	static void bent(int leg, float bend) {
		BENDS[leg] = bend;
	}

	/** Once {@code model} is as it's drawn: its coat hung over its legs, until {@link #back}. */
	public static void hang(Model<?> model) {
		ModelPart root = model.root();
		RobeHem coat = COATS.get(root);
		if (coat == null) {
			COATS.put(root, coat = of(root));
		}
		if (coat == NONE) {
			return;
		}
		ModelPart body = root.getChild("body"), right = root.getChild("right_leg"), left = root.getChild("left_leg");
		// (a limp body's legs are drawn in halves of their own)
		if (right.skipDraw || left.skipDraw || !right.visible || !left.visible || body.skipDraw
			|| ((ModelPartAccessor) (Object) coat.holder).jaymoskitchen$cubes() != coat.plain) {
			return;
		}
		Cloth cloth = coat.cloth;
		System.arraycopy(cloth.rest, 0, cloth.hem, 0, 4);
		int used = Scratch.open();
		try {
			Quaternionf un = BalanceDraw.turn(body).conjugate();
			float[][][] boxes = RiseFloor.boxesOf(root);
			push(cloth, body, un, right, boxes[3], BENDS[0]);
			push(cloth, body, un, left, boxes[4], BENDS[1]);
		} finally {
			Scratch.close(used);
		}
		float[] rest = cloth.rest, hem = cloth.hem;
		boolean moved = false;
		for (int i = 0; i < 4; i++) {
			hem[i] = Mth.clamp(hem[i], rest[i] - MOST, rest[i] + MOST);
			moved |= Math.abs(hem[i] - rest[i]) > 0.01F;
		}
		if (!moved) {
			return;
		}
		ModelPart skirt = coat.skirt;
		skirt.xScale = (hem[1] - hem[0]) / (rest[1] - rest[0]);
		skirt.zScale = (hem[3] - hem[2]) / (rest[3] - rest[2]);
		skirt.x = hem[0] - rest[0] * skirt.xScale;
		skirt.z = hem[2] - rest[2] * skirt.zScale;
		skirt.visible = true;
		((ModelPartAccessor) (Object) coat.holder).jaymoskitchen$putCubes(coat.cut);
		hung = coat;
	}

	/** The coat in one piece again, once its model is drawn. */
	public static void back() {
		RobeHem coat = hung;
		if (coat != null) {
			hung = null;
			((ModelPartAccessor) (Object) coat.holder).jaymoskitchen$putCubes(coat.plain);
			coat.skirt.visible = false;
			coat.skirt.resetPose();
		}
	}

	/** The cloth's four sides out to where {@code leg} is. */
	private static void push(Cloth cloth, ModelPart body, Quaternionf un, ModelPart leg, float[][] boxes, float bend) {
		if (boxes.length == 0) {
			return;
		}
		float[] b = boxes[0];
		Quaternionf turn = BalanceDraw.turn(leg);
		Vector3f way = un.transform(turn.transform(Scratch.vec(0.0F, 1.0F, 0.0F)));
		float share = Mth.clamp((way.y - RAISED) / (HANGING - RAISED), 0.0F, 1.0F);
		if (share <= 0.0F) {
			return;
		}
		float knee = Math.min(LimbFolds.KNEE, b[4]), middle = (b[2] + b[5]) * 0.5F, sin = Mth.sin(bend), cos = Mth.cos(bend);
		float tilt = (float) Math.tan(Math.min(0.8F, bend * 0.5F));
		Vector3f top = Scratch.vec(), joint = Scratch.vec(), sole = Scratch.vec();
		for (int c = 0; c < 4; c++) {
			float x = (c & 1) == 0 ? b[0] : b[3], z = ((c & 2) == 0 ? b[2] : b[5]) - middle;
			place(top.set(x, b[1], middle + z), body, un, leg, turn);
			place(joint.set(x, knee - z * tilt, middle + z), body, un, leg, turn);
			place(sole.set(x, knee + (b[4] - knee) * cos - z * sin, middle + (b[4] - knee) * sin + z * cos), body, un, leg, turn);
			edge(cloth, top, joint, share);
			edge(cloth, joint, sole, share);
		}
	}

	/** A corner of {@code leg}'s in the trunk's own space. */
	private static void place(Vector3f v, ModelPart body, Quaternionf un, ModelPart leg, Quaternionf turn) {
		turn.transform(v.mul(leg.xScale, leg.yScale, leg.zScale)).add(leg.x - body.x, leg.y - body.y, leg.z - body.z);
		un.transform(v).div(body.xScale, body.yScale, body.zScale);
	}

	/** One edge of a leg, from {@code from} down to {@code to}: what of it is above the hem has the cloth outside it. */
	private static void edge(Cloth cloth, Vector3f from, Vector3f to, float share) {
		float low = cloth.low;
		point(cloth, from.x, from.y, from.z, share);
		if (from.y < low && to.y > low || from.y > low && to.y < low) {
			float f = (low - from.y) / (to.y - from.y);
			point(cloth, from.x + (to.x - from.x) * f, low, from.z + (to.z - from.z) * f, share);
		}
		point(cloth, to.x, to.y, to.z, share);
	}

	private static void point(Cloth cloth, float x, float y, float z, float share) {
		float under = y - cloth.top;
		if (under < UNDER || y > cloth.low + EDGE) {
			return;
		}
		// (the cloth is straight from the hips to the hem)
		float goes = (cloth.low - cloth.top) / under * share * Math.min(1.0F, (under - UNDER) / UNDER);
		float[] rest = cloth.rest, hem = cloth.hem;
		hem[0] = Math.min(hem[0], rest[0] + (x - OFF - rest[0]) * goes);
		hem[1] = Math.max(hem[1], rest[1] + (x + OFF - rest[1]) * goes);
		hem[2] = Math.min(hem[2], rest[2] + (z - OFF - rest[2]) * goes);
		hem[3] = Math.max(hem[3], rest[3] + (z + OFF - rest[3]) * goes);
	}

	private static RobeHem of(ModelPart root) {
		if (!root.hasChild("body") || !root.hasChild("right_leg") || !root.hasChild("left_leg")) {
			return NONE;
		}
		ModelPart body = root.getChild("body");
		List<ModelPart.Cube> trunk = ((ModelPartAccessor) (Object) body).jaymoskitchen$cubes();
		if (trunk.isEmpty()) {
			return NONE;
		}
		float hips = trunk.getFirst().maxY;
		RobeHem found = of(body, hips);
		if (found == null) {
			for (ModelPart child : ((ModelPartAccessor) (Object) body).jaymoskitchen$children().values()) {
				PartPose at = child.getInitialPose();
				if (found == null && at.x() == 0.0F && at.y() == 0.0F && at.z() == 0.0F && at.xRot() == 0.0F && at.yRot() == 0.0F && at.zRot() == 0.0F) {
					found = of(child, hips);
				}
			}
		}
		return found == null ? NONE : found;
	}

	/** The coat among {@code holder}'s own boxes, cut at the {@code hips}; null if there is none. */
	private static @Nullable RobeHem of(ModelPart holder, float hips) {
		ModelPartAccessor access = (ModelPartAccessor) (Object) holder;
		List<ModelPart.Cube> cubes = access.jaymoskitchen$cubes();
		for (int i = 0; i < cubes.size(); i++) {
			ModelPart.Cube cube = cubes.get(i);
			if (cube.maxY < hips + HANGS || cube.minY > hips - HANGS) {
				continue;
			}
			List<ModelPart.Polygon> up = new ArrayList<>(), low = new ArrayList<>();
			for (ModelPart.Polygon side : cube.polygons) {
				float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
				for (ModelPart.Vertex v : side.vertices()) {
					min = Math.min(min, v.y());
					max = Math.max(max, v.y());
				}
				if (max <= hips + EDGE) {
					up.add(side);
				} else if (min >= hips - EDGE) {
					low.add(side);
				} else {
					up.add(LimbSplitter.clip(side, hips, true));
					low.add(LimbSplitter.clip(side, hips, false));
				}
			}
			if (up.isEmpty() || low.isEmpty() || up.size() > 6 || low.size() > 6) {
				return null;
			}
			RobeHem coat = new RobeHem();
			coat.holder = holder;
			coat.plain = cubes;
			coat.cut = new ArrayList<>(cubes);
			coat.cut.set(i, new Cloth(cube, cube.minY, hips, up));
			coat.cloth = new Cloth(cube, hips, cube.maxY, low);
			coat.skirt = new ModelPart(List.of(coat.cloth), new HashMap<>());
			coat.cloth.part = coat.skirt;
			coat.skirt.visible = false;
			Map<String, ModelPart> children = new LinkedHashMap<>(access.jaymoskitchen$children());
			children.put(NAME, coat.skirt);
			access.jaymoskitchen$setChildren(children);
			return coat;
		}
		return null;
	}

	/** A piece of the coat, which draws the sides cut for it itself (as {@code LimbSplitter}'s halves do, for Sodium). */
	private static final class Cloth extends ModelPart.Cube {
		/** The part it hangs as, whose stretch only its hem has; null for the piece over the trunk. */
		@Nullable ModelPart part;
		/** Where its sides are (right, left, front, back) as they were made (a coat is puffed out past what its box says), and at the hem now. */
		final float[] rest = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE}, hem = new float[4];
		final float top, low;

		Cloth(ModelPart.Cube of, float top, float low, List<ModelPart.Polygon> sides) {
			super(0, 0, of.minX, top, of.minZ, of.maxX - of.minX, low - top, of.maxZ - of.minZ, 0.0F, 0.0F, 0.0F, false, 64.0F, 64.0F, faces(sides.size()));
			float deep = top;
			for (int i = 0; i < sides.size(); i++) {
				this.polygons[i] = sides.get(i);
				for (ModelPart.Vertex v : sides.get(i).vertices()) {
					rest[0] = Math.min(rest[0], v.x());
					rest[1] = Math.max(rest[1], v.x());
					rest[2] = Math.min(rest[2], v.z());
					rest[3] = Math.max(rest[3], v.z());
					deep = Math.max(deep, v.y());
				}
			}
			this.top = top;
			this.low = deep;
		}

		private static EnumSet<Direction> faces(int n) {
			EnumSet<Direction> faces = EnumSet.noneOf(Direction.class);
			for (int i = 0; i < n; i++) {
				faces.add(Direction.values()[i]);
			}
			return faces;
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
			Matrix4f matrix = pose.pose();
			for (ModelPart.Polygon side : this.polygons) {
				Vector3f normal = pose.transformNormal(side.normal(), AT);
				float nx = normal.x(), ny = normal.y(), nz = normal.z();
				for (ModelPart.Vertex v : side.vertices()) {
					float x = v.x(), z = v.z();
					if (part != null && v.y() < top + EDGE) {
						// (at the hips it's where it was made)
						x = (x - part.x) / part.xScale;
						z = (z - part.z) / part.zScale;
					}
					Vector3f at = matrix.transformPosition(x / 16.0F, v.y() / 16.0F, z / 16.0F, AT);
					buffer.addVertex(at.x(), at.y(), at.z(), color, v.u(), v.v(), overlay, light, nx, ny, nz);
				}
			}
		}
	}
}
