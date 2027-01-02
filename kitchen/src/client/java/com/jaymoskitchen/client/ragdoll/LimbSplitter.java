// Ported from Ragdoll Deaths' Frostfleee Library Modules (https://github.com/Frostfleee/Frostfleee-Library-Modules), MIT
// License, Copyright (c) 2026 Frostfleee; see kitchen/src/main/resources/LICENSE_ragdoll_deaths. Package and names changed
// for Jaymo's Kitchen.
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
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Andy's pick from Ragdoll Deaths (2026-12-10): a model's arms and legs with a knee or an elbow. A Minecraft limb is
 * one stiff box; a ragdoll's (RigidParts) now bends in the middle, so its drawn limb has to as well.
 * <p>
 * The limb's own cubes are never touched. Two extra child parts are added to it, an upper half and a lower half that
 * pivots at the cut, built by slicing every face of the limb's cubes at the middle and keeping each half's share of the
 * texture. Both stay hidden, so a living mob is drawn exactly as before; only while a ragdoll is drawn is the whole limb
 * hidden and the two halves shown. A second skin on the limb (a player's sleeve or trouser leg) is cut with it, and so
 * is anything drawn by a model of the same build (armour), since each model's limbs are split the same way.
 * <p>
 * The lower half turns about the middle of the limb, and the cut itself is tilted halfway between the two, so that they
 * meet in one slanted face: nothing of the one is inside the other, and no gap opens. {@code KneeBend} folds a standing
 * body's limbs the same way, so a limb doesn't change its shape as its body gets up.
 */
final class LimbSplitter {
	static final String UPPER = "jaymoskitchen_upper";
	static final String LOWER = "jaymoskitchen_lower";

	private static final float EDGE = 1.0E-3F;
	/** Limbs shorter than this many pixels, or not clearly longer than they are thick, are left whole. */
	private static final float MIN_LENGTH = 6.0F;
	/** The lower half is a hair narrower: past the deepest tilt of the cut the halves overlap, and their sides would flicker. */
	private static final float LOWER_WIDTH = 0.985F;
	/** The cut tilts at most this far (radians), as KneeBend's, so a very deep bend doesn't stretch it out of shape. */
	private static final float MOST_TILT = 0.8F;

	/**
	 * A limb that has halves: the limb, its halves, and the second skins on it cut with it.
	 * <p>
	 * Andy (2026-12-23): "the zombies are shambling at me and floating, they DONT have any limbs, they are torsos". Each
	 * split used to keep whether the limb's cubes were hidden when it was made, and put that back every time the model was
	 * drawn whole again. A burning body's flesh is hidden part by part as it burns to the bone (Jaymo's Powers skips the
	 * limb's cubes for that one draw), so a split first made on a burning zombie's ragdoll kept "hidden" for good, and every
	 * zombie that renderer drew after had no arms or legs. Now {@link #show} notes only whether it hid the limb itself, and
	 * {@link #rest} undoes just that, whatever else hides the limb for a draw.
	 */
	static final class Split {
		final ModelPart limb, upper, lower;
		final List<Overlay> overlays;
		/** Whether {@link #show} hid the limb's own cubes (they were drawn till then), for {@link #rest} to show them again. */
		boolean hidByShow;

		Split(ModelPart limb, ModelPart upper, ModelPart lower, List<Overlay> overlays) {
			this.limb = limb;
			this.upper = upper;
			this.lower = lower;
			this.overlays = overlays;
		}
	}

	/** A part lying over a limb, and its two halves, which hang from the limb's halves. */
	static final class Overlay {
		final ModelPart whole, upper, lower;
		/** Whether {@link #show} hid its cubes, as for {@link Split#hidByShow}. */
		boolean hidByShow;

		Overlay(ModelPart whole, ModelPart upper, ModelPart lower) {
			this.whole = whole;
			this.upper = upper;
			this.lower = lower;
		}
	}

	private static final Map<ModelPart, List<Split>> BY_ROOT = new WeakHashMap<>();
	/** Limbs found not to split (too short, or cubes that can't be rebuilt), so they aren't tried every frame. */
	private static final Map<ModelPart, Boolean> WHOLE = new WeakHashMap<>();

	private LimbSplitter() {
	}

	/** Where along the limb (its own y, pixels) to cut it, or NaN for a part that stays whole. */
	static float planeOf(ModelPart limb) {
		List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) limb).jaymoskitchen$cubes();
		if (cubes.isEmpty()) {
			return Float.NaN;
		}
		float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
		for (ModelPart.Cube cube : cubes) {
			minX = Math.min(minX, cube.minX);
			minY = Math.min(minY, cube.minY);
			minZ = Math.min(minZ, cube.minZ);
			maxX = Math.max(maxX, cube.maxX);
			maxY = Math.max(maxY, cube.maxY);
			maxZ = Math.max(maxZ, cube.maxZ);
		}
		float length = maxY - minY;
		if (length < MIN_LENGTH || length < 1.5F * Math.max(maxX - minX, maxZ - minZ)) {
			return Float.NaN;
		}
		return (minY + maxY) * 0.5F;
	}

	/**
	 * The limb's two halves, made on first use ({@code root}: the model it belongs to, so they can be hidden again when
	 * that model is drawn for a living mob). Null when the limb stays whole.
	 */
	static Split split(ModelPart root, ModelPart limb) {
		List<Split> known = BY_ROOT.computeIfAbsent(root, r -> new ArrayList<>());
		for (int i = 0; i < known.size(); i++) {
			Split split = known.get(i);
			if (split.limb == limb) {
				return split;
			}
		}
		if (WHOLE.containsKey(limb)) {
			return null;
		}
		Split made = make(limb);
		if (made == null) {
			WHOLE.put(limb, Boolean.TRUE);
			return null;
		}
		known.add(made);
		return made;
	}

	private static Split make(ModelPart limb) {
		float plane = planeOf(limb);
		if (Float.isNaN(plane)) {
			return null;
		}
		ModelPartAccessor access = (ModelPartAccessor) (Object) limb;
		List<ModelPart.Cube> cubes = access.jaymoskitchen$cubes();
		float minX = Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
		for (ModelPart.Cube cube : cubes) {
			minX = Math.min(minX, cube.minX);
			minZ = Math.min(minZ, cube.minZ);
			maxX = Math.max(maxX, cube.maxX);
			maxZ = Math.max(maxZ, cube.maxZ);
		}
		float pivotX = (minX + maxX) * 0.5F, pivotZ = (minZ + maxZ) * 0.5F;
		List<ModelPart.Cube> upper = new ArrayList<>();
		List<ModelPart.Cube> lower = new ArrayList<>();
		for (ModelPart.Cube cube : cubes) {
			if (!halve(cube, plane, pivotX, pivotZ, upper, lower)) {
				return null;
			}
		}
		if (upper.isEmpty() || lower.isEmpty()) {
			return null;
		}
		// a second skin sitting exactly on the limb bends with it; left whole it would stick out of the bent limb
		Map<String, ModelPart> upperChildren = new HashMap<>(), lowerChildren = new HashMap<>();
		List<Overlay> overlays = new ArrayList<>();
		for (Map.Entry<String, ModelPart> child : access.jaymoskitchen$children().entrySet()) {
			ModelPart whole = child.getValue();
			List<ModelPart.Cube> wholeCubes = ((ModelPartAccessor) (Object) whole).jaymoskitchen$cubes();
			if (child.getKey().startsWith("jaymoskitchen_") || wholeCubes.isEmpty() || !sitsOnParent(whole)) {
				continue;
			}
			List<ModelPart.Cube> up = new ArrayList<>(), low = new ArrayList<>();
			boolean cut = true;
			for (ModelPart.Cube cube : wholeCubes) {
				cut &= halve(cube, plane, pivotX, pivotZ, up, low);
			}
			if (cut && !up.isEmpty() && !low.isEmpty()) {
				ModelPart overlayUp = new ModelPart(up, new HashMap<>()), overlayLow = new ModelPart(low, new HashMap<>());
				upperChildren.put("jaymoskitchen_" + child.getKey(), overlayUp);
				lowerChildren.put("jaymoskitchen_" + child.getKey(), overlayLow);
				overlays.add(new Overlay(whole, overlayUp, overlayLow));
			}
		}
		ModelPart upperPart = new ModelPart(upper, upperChildren);
		ModelPart lowerPart = new ModelPart(lower, lowerChildren);
		lowerPart.setInitialPose(PartPose.offset(pivotX, plane, pivotZ));
		lowerPart.resetPose();
		upperPart.visible = false;
		lowerPart.visible = false;
		Map<String, ModelPart> children = new LinkedHashMap<>(access.jaymoskitchen$children());
		children.put(UPPER, upperPart);
		children.put(LOWER, lowerPart);
		access.jaymoskitchen$setChildren(children);
		return new Split(limb, upperPart, lowerPart, overlays);
	}

	/**
	 * Shows the two halves in place of the whole limb, the lower bent {@code bend} radians about the limb's own x (plus
	 * carries it back: a knee 0 to 89 degrees, an elbow 0 to minus that).
	 */
	static void show(Split split, float bend) {
		if (!split.limb.skipDraw) {
			split.limb.skipDraw = true;
			split.hidByShow = true;
		}
		split.upper.visible = true;
		split.lower.visible = true;
		split.lower.resetPose();
		split.lower.xRot = bend;
		tilt(split.upper, bend);
		tilt(split.lower, bend);
		for (int i = 0; i < split.overlays.size(); i++) {
			Overlay overlay = split.overlays.get(i);
			tilt(overlay.upper, bend);
			tilt(overlay.lower, bend);
			// whether it shows at all is the game's to say (a player can turn each sleeve off)
			overlay.upper.visible = overlay.whole.visible;
			overlay.lower.visible = overlay.whole.visible;
			if (!overlay.whole.skipDraw) {
				overlay.whole.skipDraw = true;
				overlay.hidByShow = true;
			}
		}
	}

	private static void tilt(ModelPart half, float bend) {
		List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) half).jaymoskitchen$cubes();
		// (counted, here and above: for every limb of every model of a limp body, every frame, each walker through a list would be made anew)
		for (int i = 0; i < cubes.size(); i++) {
			if (cubes.get(i) instanceof Half cut) {
				cut.bend = bend;
			}
		}
	}

	/** Puts a model back to whole limbs; called whenever it's drawn for anything that isn't a bending ragdoll. */
	static void rest(ModelPart root) {
		if (BY_ROOT.isEmpty()) {
			return;
		}
		List<Split> known = BY_ROOT.get(root);
		if (known == null) {
			return;
		}
		for (int i = 0; i < known.size(); i++) {
			Split split = known.get(i);
			// (only what show hid: anything else hiding the limb for a draw puts it back itself)
			if (split.hidByShow) {
				split.limb.skipDraw = false;
				split.hidByShow = false;
			}
			split.upper.visible = false;
			split.lower.visible = false;
			for (int o = 0; o < split.overlays.size(); o++) {
				Overlay overlay = split.overlays.get(o);
				if (overlay.hidByShow) {
					overlay.whole.skipDraw = false;
					overlay.hidByShow = false;
				}
			}
		}
	}

	/** Whether a part is where its parent is, unturned: then its cubes are in the limb's own space. */
	private static boolean sitsOnParent(ModelPart part) {
		PartPose rest = part.getInitialPose();
		return Math.abs(rest.x()) + Math.abs(rest.y()) + Math.abs(rest.z()) < EDGE
			&& Math.abs(rest.xRot()) + Math.abs(rest.yRot()) + Math.abs(rest.zRot()) < EDGE;
	}

	/** Cuts one cube at the plane into the two lists. The lower piece is stored relative to the pivot. */
	private static boolean halve(ModelPart.Cube cube, float plane, float pivotX, float pivotZ, List<ModelPart.Cube> upper,
		List<ModelPart.Cube> lower) {
		List<ModelPart.Polygon> up = new ArrayList<>();
		List<ModelPart.Polygon> low = new ArrayList<>();
		for (ModelPart.Polygon polygon : cube.polygons) {
			float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				min = Math.min(min, vertex.y());
				max = Math.max(max, vertex.y());
			}
			if (max <= plane + EDGE) {
				up.add(polygon);
			} else if (min >= plane - EDGE) {
				low.add(polygon);
			} else {
				up.add(clip(polygon, plane, true));
				low.add(clip(polygon, plane, false));
			}
			// the cube's end faces also close the cut: its top, moved down, tops the lower half, and its bottom, moved
			// up, closes the upper half; they show when the limb bends
			if (max - min < EDGE && cube.minY < plane - EDGE && cube.maxY > plane + EDGE) {
				(min < plane ? low : up).add(flatten(polygon, plane));
			}
		}
		if (!up.isEmpty()) {
			ModelPart.Cube made = cube(cube.minX, cube.minY, cube.minZ, cube.maxX, Math.min(cube.maxY, plane), cube.maxZ, up, 0.0F, 0.0F, 0.0F,
				1.0F, plane, pivotZ, false);
			if (made == null) {
				return false;
			}
			upper.add(made);
		}
		if (!low.isEmpty()) {
			ModelPart.Cube made = cube(cube.minX, Math.max(cube.minY, plane), cube.minZ, cube.maxX, cube.maxY, cube.maxZ, low, pivotX, plane,
				pivotZ, LOWER_WIDTH, 0.0F, 0.0F, true);
			if (made == null) {
				return false;
			}
			lower.add(made);
		}
		return true;
	}

	/**
	 * A cube with the given faces, moved by minus the offset. The game only builds cubes from a texture layout, so one is
	 * built with the right number of faces and its faces are then replaced. {@code cut}, {@code middle}, {@code below}: see {@link Half}.
	 */
	private static ModelPart.Cube cube(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, List<ModelPart.Polygon> faces,
		float offsetX, float offsetY, float offsetZ, float widthX, float cut, float middle, boolean below) {
		Direction[] directions = Direction.values();
		if (faces.size() > directions.length) {
			return null;
		}
		Set<Direction> sides = EnumSet.noneOf(Direction.class);
		for (int i = 0; i < faces.size(); i++) {
			sides.add(directions[i]);
		}
		ModelPart.Cube cube = new Half(minX - offsetX, minY - offsetY, minZ - offsetZ, maxX - minX, maxY - minY, maxZ - minZ, sides, cut, middle, below);
		if (cube.polygons.length != faces.size()) {
			return null;
		}
		for (int i = 0; i < faces.size(); i++) {
			ModelPart.Polygon face = faces.get(i);
			ModelPart.Vertex[] moved = new ModelPart.Vertex[face.vertices().length];
			for (int k = 0; k < moved.length; k++) {
				ModelPart.Vertex v = face.vertices()[k];
				moved[k] = new ModelPart.Vertex((v.x() - offsetX) * widthX, v.y() - offsetY, v.z() - offsetZ, v.u(), v.v());
			}
			cube.polygons[i] = new ModelPart.Polygon(moved, new Vector3f(face.normal()));
		}
		return cube;
	}

	/**
	 * A half limb's cube, which draws the faces cut for it. Sodium draws every cube from a box it builds out of the
	 * constructor's numbers instead of the cube's faces: a half built at texture corner (0, 0) then showed the head's corner
	 * of the skin (Andy, 2026-12-10: Vanilla+ corpses with gingham arms and legs, his bandana's checks).
	 */
	private static final class Half extends ModelPart.Cube {
		/** Where the limb was cut (this half's own y), the limb's middle there (z), and whether this is the half below the cut. */
		private final float cut, middle;
		private final boolean below;
		/** How far the limb is bent now (radians). */
		float bend;

		Half(float x, float y, float z, float width, float height, float depth, Set<Direction> sides, float cut, float middle, boolean below) {
			super(0, 0, x, y, z, width, height, depth, 0.0F, 0.0F, 0.0F, false, 64.0F, 64.0F, sides);
			this.cut = cut;
			this.middle = middle;
			this.below = below;
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
			Matrix4f matrix = pose.pose();
			Vector3f scratch = new Vector3f();
			float tilt = (float) Math.tan(Math.max(-MOST_TILT, Math.min(MOST_TILT, this.bend * 0.5F)));
			float sin = (float) Math.sin(this.bend), cos = (float) Math.cos(this.bend);
			for (ModelPart.Polygon polygon : this.polygons) {
				Vector3f normal = pose.transformNormal(polygon.normal(), scratch);
				float nx = normal.x(), ny = normal.y(), nz = normal.z();
				for (ModelPart.Vertex vertex : polygon.vertices()) {
					float y = vertex.y(), z = vertex.z();
					if (Math.abs(y - this.cut) < EDGE) {
						// on the cut, tilted halfway; the lower half has the same corner, seen from how it's turned
						float deep = z - this.middle, down = -deep * tilt;
						y = this.cut + (this.below ? down * cos + deep * sin : down);
						z = this.middle + (this.below ? deep * cos - down * sin : deep);
					}
					Vector3f at = matrix.transformPosition(vertex.worldX(), y / 16.0F, z / 16.0F, scratch);
					buffer.addVertex(at.x(), at.y(), at.z(), color, vertex.u(), vertex.v(), overlay, light, nx, ny, nz);
				}
			}
		}
	}

	/** The part of a side face above the plane (smaller y) or below it, with the texture cut at the same place. */
	private static ModelPart.Polygon clip(ModelPart.Polygon polygon, float plane, boolean keepAbove) {
		ModelPart.Vertex[] from = polygon.vertices();
		ModelPart.Vertex[] to = new ModelPart.Vertex[from.length];
		for (int i = 0; i < from.length; i++) {
			ModelPart.Vertex v = from[i];
			boolean kept = keepAbove ? v.y() <= plane : v.y() >= plane;
			if (kept) {
				to[i] = v;
				continue;
			}
			// slide this corner along its edge to the plane: its partner is the corner on the kept side straight above or
			// below it
			ModelPart.Vertex partner = null;
			float nearest = Float.MAX_VALUE;
			for (ModelPart.Vertex other : from) {
				boolean otherKept = keepAbove ? other.y() <= plane : other.y() >= plane;
				float distance = Math.abs(other.x() - v.x()) + Math.abs(other.z() - v.z());
				if (otherKept && distance < nearest) {
					nearest = distance;
					partner = other;
				}
			}
			if (partner == null) {
				to[i] = v;
				continue;
			}
			float f = (plane - v.y()) / (partner.y() - v.y());
			to[i] = new ModelPart.Vertex(v.x() + (partner.x() - v.x()) * f, plane, v.z() + (partner.z() - v.z()) * f,
				v.u() + (partner.u() - v.u()) * f, v.v() + (partner.v() - v.v()) * f);
		}
		return new ModelPart.Polygon(to, new Vector3f(polygon.normal()));
	}

	private static ModelPart.Polygon flatten(ModelPart.Polygon polygon, float y) {
		ModelPart.Vertex[] from = polygon.vertices();
		ModelPart.Vertex[] to = new ModelPart.Vertex[from.length];
		for (int i = 0; i < from.length; i++) {
			to[i] = new ModelPart.Vertex(from[i].x(), y, from[i].z(), from[i].u(), from[i].v());
		}
		return new ModelPart.Polygon(to, new Vector3f(polygon.normal()));
	}
}
