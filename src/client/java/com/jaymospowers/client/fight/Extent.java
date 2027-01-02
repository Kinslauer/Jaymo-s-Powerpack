package com.jaymospowers.client.fight;

import com.jaymospowers.client.mixin.ItemLayerAccessor;
import com.jaymospowers.client.mixin.ItemStateLayersAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** How long a drawn weapon is from its grip, and where it's wide: told from the corners of its model, once for each model. */
final class Extent {
	/** A guard or a head is at least half as wide as this (pixels), and as much wider than the rest of it. */
	private static final float WIDE = 3.0F, MORE = 1.8F;
	/** Further out than this share of its length are no corners of the weapon, but of the square its picture is on. */
	private static final float SQUARE = 0.42F;
	/** The longest that's believed (pixels). */
	private static final float MOST = 64.0F;

	private record Known(ItemTransform hold, Matrix4f local, boolean left, ShaftClear.@Nullable Reach reach) {
	}

	private static final Map<Vector3fc[], Known> KNOWN = new WeakHashMap<>();

	private Extent() {
	}

	static ShaftClear.@Nullable Reach of(ItemStackRenderState item) {
		ItemStateLayersAccessor state = (ItemStateLayersAccessor) item;
		if (state.jaymospowers$count() != 1) {
			return told(item);
		}
		ItemLayerAccessor layer = (ItemLayerAccessor) state.jaymospowers$layers()[0];
		Vector3fc[] corners = layer.jaymospowers$extents().get();
		boolean left = state.jaymospowers$context().leftHand();
		Known known = KNOWN.get(corners);
		if (known == null || known.left != left || known.hold != layer.jaymospowers$transform() || !known.local.equals(layer.jaymospowers$local())) {
			known = new Known(layer.jaymospowers$transform(), new Matrix4f(layer.jaymospowers$local()), left, told(item));
			KNOWN.put(corners, known);
		}
		return known.reach;
	}

	private static ShaftClear.@Nullable Reach told(ItemStackRenderState item) {
		Matrix4f line = SwingPose.line(item, new Vector3f(), new Quaternionf());
		List<Vector3f> corners = new ArrayList<>();
		item.visitExtents(p -> corners.add(line.transformPosition(p, new Vector3f()).mul(16.0F)));
		return reach(corners);
	}

	/** From its corners, the weapon running up -z and its edge along x. */
	static ShaftClear.@Nullable Reach reach(List<Vector3f> corners) {
		float ahead = 0.0F, behind = 0.0F;
		for (Vector3f at : corners) {
			ahead = Math.max(ahead, -at.z);
			behind = Math.max(behind, at.z);
		}
		float length = ahead + behind;
		if (length <= 0.0F || ahead > MOST || behind > MOST) {
			return null;
		}
		// (how wide it is at each pixel of its length; where it has no corner, there's nothing to tell)
		float[] wide = new float[(int) Math.ceil(length) + 1];
		for (Vector3f at : corners) {
			if (Math.abs(at.x) < length * SQUARE) {
				int i = (int) (behind - at.z);
				wide[i] = Math.max(wide[i], Math.abs(at.x));
			}
		}
		float[] sorted = wide.clone();
		java.util.Arrays.sort(sorted);
		int first = 0;
		while (first < sorted.length - 1 && sorted[first] == 0.0F) {
			first++;
		}
		float usual = sorted[(first + sorted.length) / 2], most = sorted[sorted.length - 1];
		if (most < WIDE || most < usual * MORE) {
			return new ShaftClear.Reach(ahead, behind);
		}
		// (from end to end of what's more than half way out to the widest)
		float over = (usual + most) * 0.5F;
		int from = -1, to = -1;
		for (int i = 0; i < wide.length; i++) {
			if (wide[i] >= over) {
				from = from < 0 ? i : from;
				to = i + 1;
			}
		}
		return new ShaftClear.Reach(ahead, behind, most - 0.5F, from - behind, to - behind);
	}
}
