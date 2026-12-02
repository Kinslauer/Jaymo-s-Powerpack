package com.jaymospowers.client;

import com.jaymospowers.client.mixin.ModelCubeAccessor;
import com.jaymospowers.core.Dismember;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;

/**
 * A body cut in two through the trunk, drawn as the piece it is. Each box of the parts the cut runs through has its faces
 * clipped at the cut, the textures cut with them, so a piece shows exactly the skin it had and nothing of the other; the
 * cross-section over the cut is {@link Dismembered}'s cut-face pass. The game's models are on the body's own right at -x,
 * and run downward in y.
 * <ul>
 * <li><b>Split head to toe</b> ({@link Dismember#splitHeadToToe}): the head and trunk cut down the middle.</li>
 * <li><b>Shoulder to hip</b> ({@link Dismember#cleaveDiagonal}): the trunk cut along the slant from one shoulder to the
 * other hip; the head and the arm above it go whole with the upper piece.</li>
 * </ul>
 * Done right after the model animates and put back as soon as it's drawn ({@link #restore}), like every other part
 * {@link Dismembered} hides, so a model shared by many bodies is never left cut. The clipped faces are worked out once per
 * box and cut.
 */
final class Halves {
	/** The parts cut down the middle: the head and what's over it, and the trunk and what's over it. */
	static final String[] CUT = {"head", "hat", "nose", "hi_head", "body", "jacket", "torso", "upper_body", "chest", "abdomen"};
	/** The parts a shoulder-to-hip cut runs through: the trunk and what's over it. */
	static final String[] TRUNK = {"body", "jacket", "torso", "upper_body", "chest", "abdomen"};
	/** Box → its faces as made. */
	private static final Map<ModelPart.Cube, ModelPart.Polygon[]> WHOLE = new WeakHashMap<>();
	/** Box → each cut's faces (by {@link #key}). */
	private static final Map<ModelPart.Cube, Map<Integer, ModelPart.Polygon[]>> CLIPPED = new WeakHashMap<>();
	/** Boxes cut for the model being drawn, to put back after. */
	private static final Map<ModelPart.Cube, Boolean> SWAPPED = new IdentityHashMap<>();
	/** Part → its own boxes, found once. */
	private static final Map<ModelPart, List<ModelPart.Cube>> OWN = new WeakHashMap<>();
	private static final PoseStack SCRATCH = new PoseStack();

	/** A cut plane in a part's own space: kept where {@code a x + b y + c} is 0 or more. */
	private record Plane(float a, float b, float c) {
		float at(ModelPart.Vertex v) {
			return this.a * v.x() + this.b * v.y() + this.c;
		}
	}

	private Halves() {
	}

	/** Cuts the head and trunk of the model at {@code root} so only the {@code keep} half shows ({@link Dismember#RIGHT_SIDE} or {@link Dismember#LEFT_SIDE}). */
	static void keep(ModelPart root, int keep) {
		boolean right = keep == Dismember.RIGHT_SIDE;
		for (String name : CUT) {
			ModelPart part = Dismembered.find(root, name);
			if (part != null && !part.isEmpty()) {
				cut(part, right ? 1 : 2, right);
			}
		}
	}

	/**
	 * Cuts the trunk of the model at {@code root} along a shoulder-to-hip slant ({@link Dismember#RIGHT_DIAGONAL}: the piece
	 * above holds the right arm), keeping the piece above ({@code upper}) or the one below.
	 */
	static void keepDiagonal(ModelPart root, int diagonal, boolean upper) {
		boolean right = diagonal == Dismember.RIGHT_DIAGONAL;
		int key = 3 + (right ? 0 : 2) + (upper ? 0 : 1);
		for (String name : TRUNK) {
			ModelPart part = Dismembered.find(root, name);
			if (part != null && !part.isEmpty()) {
				cut(part, key, right);
			}
		}
	}

	/** Cut {@code key}: 1 and 2 the right and left halves; 3 to 6 the right slant's upper and lower pieces, then the left's. */
	private static void cut(ModelPart part, int key, boolean right) {
		List<ModelPart.Cube> own = ownCubes(part);
		if (own.isEmpty()) {
			return;
		}
		float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
		for (ModelPart.Cube cube : own) {
			minX = Math.min(minX, cube.minX);
			maxX = Math.max(maxX, cube.maxX);
			minY = Math.min(minY, cube.minY);
			maxY = Math.max(maxY, cube.maxY);
		}
		Plane plane;
		if (key <= 2) {
			float mid = (minX + maxX) * 0.5F;
			plane = right ? new Plane(-1.0F, 0.0F, mid) : new Plane(1.0F, 0.0F, -mid);
		} else {
			// from the top of the far shoulder down to the hip on the arm's side; "up" is toward the arm's shoulder
			float w = maxX - minX, h = maxY - minY;
			Plane up = right
				? new Plane(-h, -w, h * maxX + w * minY)
				: new Plane(h, -w, -h * minX + w * minY);
			boolean upper = key == 3 || key == 5;
			plane = upper ? up : new Plane(-up.a(), -up.b(), -up.c());
		}
		for (ModelPart.Cube cube : own) {
			if (SWAPPED.containsKey(cube)) {
				continue;
			}
			ModelPart.Polygon[] whole = WHOLE.computeIfAbsent(cube, c -> c.polygons);
			ModelPart.Polygon[] faces = CLIPPED.computeIfAbsent(cube, c -> new HashMap<>()).computeIfAbsent(key, k -> clip(whole, plane));
			((ModelCubeAccessor) cube).jaymospowers$setPolygons(faces);
			SWAPPED.put(cube, Boolean.TRUE);
		}
	}

	/** Once the model's drawn: every cut box whole again. */
	static void restore() {
		if (SWAPPED.isEmpty()) {
			return;
		}
		for (ModelPart.Cube cube : SWAPPED.keySet()) {
			ModelPart.Polygon[] whole = WHOLE.get(cube);
			if (whole != null) {
				((ModelCubeAccessor) cube).jaymospowers$setPolygons(whole);
			}
		}
		SWAPPED.clear();
	}

	/** The boxes of {@code part} itself (not its children's): the ones its visit reports at its own path. */
	private static List<ModelPart.Cube> ownCubes(ModelPart part) {
		return OWN.computeIfAbsent(part, p -> {
			List<ModelPart.Cube> own = new ArrayList<>();
			p.visit(SCRATCH, (pose, path, index, cube) -> {
				if (path.isEmpty()) {
					own.add(cube);
				}
			});
			return List.copyOf(own);
		});
	}

	/** {@code faces} clipped to the kept side of {@code plane}: a face cut slantwise can come out with three or five corners, drawn as one or two quads. */
	private static ModelPart.Polygon[] clip(ModelPart.Polygon[] faces, Plane plane) {
		List<ModelPart.Polygon> out = new ArrayList<>(faces.length + 2);
		for (ModelPart.Polygon face : faces) {
			List<ModelPart.Vertex> kept = clip(face, plane);
			int n = kept.size();
			if (n < 3) {
				continue;
			}
			// a fan of quads from the first corner (a triangle's last corner doubled)
			for (int i = 1; i + 1 < n; i += 2) {
				ModelPart.Vertex a = kept.get(0), b = kept.get(i), c = kept.get(i + 1), d = i + 2 < n ? kept.get(i + 2) : c;
				out.add(new ModelPart.Polygon(new ModelPart.Vertex[] {a, b, c, d}, face.normal()));
			}
		}
		return out.toArray(ModelPart.Polygon[]::new);
	}

	private static List<ModelPart.Vertex> clip(ModelPart.Polygon face, Plane plane) {
		ModelPart.Vertex[] in = face.vertices();
		List<ModelPart.Vertex> kept = new ArrayList<>(6);
		for (int i = 0; i < in.length; i++) {
			ModelPart.Vertex a = in[i], b = in[(i + 1) % in.length];
			float da = plane.at(a), db = plane.at(b);
			if (da >= 0.0F) {
				kept.add(a);
			}
			if (da >= 0.0F != db >= 0.0F && Math.abs(da - db) > 1.0E-6F) {
				float t = da / (da - db);
				kept.add(new ModelPart.Vertex(lerp(a.x(), b.x(), t), lerp(a.y(), b.y(), t), lerp(a.z(), b.z(), t), lerp(a.u(), b.u(), t),
					lerp(a.v(), b.v(), t)));
			}
		}
		// corners where the cut ran through one come twice
		for (int i = kept.size() - 1; i >= 0 && kept.size() > 1; i--) {
			ModelPart.Vertex a = kept.get(i), b = kept.get((i + 1) % kept.size());
			if (Math.abs(a.x() - b.x()) < 1.0E-4F && Math.abs(a.y() - b.y()) < 1.0E-4F && Math.abs(a.z() - b.z()) < 1.0E-4F) {
				kept.remove(i);
			}
		}
		return kept;
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}
}
