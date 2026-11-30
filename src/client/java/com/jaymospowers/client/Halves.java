package com.jaymospowers.client;

import com.jaymospowers.core.Dismember;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;

/**
 * A body split head to toe ({@link Dismember#splitHeadToToe}): its head and trunk are drawn cut down the middle. Each box
 * of those parts has its faces clipped at the part's middle line, the textures cut with them, so one half shows exactly
 * the skin it had and nothing of the other; the cross-section over the cut is {@link Dismembered}'s cut-face pass. The
 * game's models are on the body's own right at -x. Done right after the model animates and put back as soon as it's
 * drawn ({@link #restore}), like every other part {@link Dismembered} hides, so a model shared by many bodies is never left
 * cut. The clipped faces are worked out once per box and side.
 */
final class Halves {
	/** The parts cut down the middle: the head and what's over it, and the trunk and what's over it. */
	static final String[] CUT = {"head", "hat", "nose", "hi_head", "body", "jacket", "torso", "upper_body", "chest", "abdomen"};
	/** Box → its faces as made, and clipped to keep the right half and the left. */
	private static final Map<ModelPart.Cube, ModelPart.Polygon[][]> CLIPPED = new WeakHashMap<>();
	/** Boxes cut for the model being drawn, to put back after. */
	private static final List<ModelPart.Cube> SWAPPED = new ArrayList<>();
	/** Part → its own boxes, found once. */
	private static final Map<ModelPart, List<ModelPart.Cube>> OWN = new WeakHashMap<>();
	private static final PoseStack SCRATCH = new PoseStack();

	private Halves() {
	}

	/** Cuts the head and trunk of the model at {@code root} so only the {@code keep} half shows ({@link Dismember#RIGHT_SIDE} or {@link Dismember#LEFT_SIDE}). */
	static void keep(ModelPart root, int keep) {
		boolean right = keep == Dismember.RIGHT_SIDE;
		for (String name : CUT) {
			ModelPart part = Dismembered.find(root, name);
			if (part != null && !part.isEmpty()) {
				cut(part, right);
			}
		}
	}

	private static void cut(ModelPart part, boolean right) {
		List<ModelPart.Cube> own = ownCubes(part);
		if (own.isEmpty()) {
			return;
		}
		float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
		for (ModelPart.Cube cube : own) {
			min = Math.min(min, cube.minX);
			max = Math.max(max, cube.maxX);
		}
		float mid = (min + max) * 0.5F;
		for (ModelPart.Cube cube : own) {
			if (SWAPPED.contains(cube)) {
				continue;
			}
			ModelPart.Polygon[][] faces = CLIPPED.computeIfAbsent(cube, c -> new ModelPart.Polygon[][] {c.polygons.clone(), null, null});
			int slot = right ? 1 : 2;
			if (faces[slot] == null || faces[slot].length != faces[0].length) {
				faces[slot] = clip(faces[0], mid, right);
			}
			System.arraycopy(faces[slot], 0, cube.polygons, 0, cube.polygons.length);
			SWAPPED.add(cube);
		}
	}

	/** Once the model's drawn: every cut box whole again. */
	static void restore() {
		if (SWAPPED.isEmpty()) {
			return;
		}
		for (ModelPart.Cube cube : SWAPPED) {
			ModelPart.Polygon[][] faces = CLIPPED.get(cube);
			if (faces != null) {
				System.arraycopy(faces[0], 0, cube.polygons, 0, cube.polygons.length);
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

	/** {@code faces} clipped at x = {@code mid}, keeping x at or under it ({@code right}) or at or over it. */
	private static ModelPart.Polygon[] clip(ModelPart.Polygon[] faces, float mid, boolean right) {
		ModelPart.Polygon[] out = new ModelPart.Polygon[faces.length];
		for (int i = 0; i < faces.length; i++) {
			out[i] = clip(faces[i], mid, right);
		}
		return out;
	}

	private static ModelPart.Polygon clip(ModelPart.Polygon face, float mid, boolean right) {
		ModelPart.Vertex[] in = face.vertices();
		List<ModelPart.Vertex> kept = new ArrayList<>(6);
		for (int i = 0; i < in.length; i++) {
			ModelPart.Vertex a = in[i], b = in[(i + 1) % in.length];
			float da = side(a, mid, right), db = side(b, mid, right);
			if (da >= 0.0F) {
				kept.add(a);
			}
			if (da >= 0.0F != db >= 0.0F && Math.abs(da - db) > 1.0E-6F) {
				float t = da / (da - db);
				kept.add(new ModelPart.Vertex(lerp(a.x(), b.x(), t), lerp(a.y(), b.y(), t), lerp(a.z(), b.z(), t), lerp(a.u(), b.u(), t),
					lerp(a.v(), b.v(), t)));
			}
		}
		ModelPart.Vertex[] quad = quad(kept);
		return quad == null ? empty(face) : new ModelPart.Polygon(quad, face.normal());
	}

	/** Which side of the cut {@code v} is on: 0 or more on the kept side. */
	private static float side(ModelPart.Vertex v, float mid, boolean right) {
		return right ? mid - v.x() : v.x() - mid;
	}

	/** The kept corners as a quad (a box face cut straight across stays four-cornered), or null if nothing's left of it. */
	private static ModelPart.Vertex @Nullable [] quad(List<ModelPart.Vertex> kept) {
		// corners where the cut ran through one (a face's edge on the middle line) come twice
		for (int i = kept.size() - 1; i >= 0 && kept.size() > 4; i--) {
			ModelPart.Vertex a = kept.get(i), b = kept.get((i + 1) % kept.size());
			if (Math.abs(a.x() - b.x()) < 1.0E-4F && Math.abs(a.y() - b.y()) < 1.0E-4F && Math.abs(a.z() - b.z()) < 1.0E-4F) {
				kept.remove(i);
			}
		}
		return kept.size() == 4 ? kept.toArray(ModelPart.Vertex[]::new) : null;
	}

	/** A face with nothing left on this side: all four corners on one point, so it draws nothing. */
	private static ModelPart.Polygon empty(ModelPart.Polygon face) {
		ModelPart.Vertex v = face.vertices()[0];
		return new ModelPart.Polygon(new ModelPart.Vertex[] {v, v, v, v}, face.normal());
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}
}
