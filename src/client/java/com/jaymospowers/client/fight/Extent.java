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

	/** What's known of a model held one way, and the next way it has been held in. */
	private static final class Known {
		private final ItemTransform[] hold;
		private final Matrix4f[] local;
		private final @Nullable Vector3fc[][] corners;
		private final boolean left;
		private final ShaftClear.@Nullable Reach reach;
		private final @Nullable Known next;

		Known(ItemStateLayersAccessor state, int count, boolean left, ShaftClear.@Nullable Reach reach, @Nullable Known next) {
			this.hold = new ItemTransform[count];
			this.local = new Matrix4f[count];
			this.corners = new Vector3fc[count][];
			for (int i = 0; i < count; i++) {
				ItemLayerAccessor layer = (ItemLayerAccessor) state.jaymospowers$layers()[i];
				this.hold[i] = layer.jaymospowers$transform();
				this.local[i] = new Matrix4f(layer.jaymospowers$local());
				// (the first one's are the key: held here, they'd never be let go)
				this.corners[i] = i == 0 ? null : layer.jaymospowers$extents().get();
			}
			this.left = left;
			this.reach = reach;
			this.next = next;
		}

		boolean is(ItemStateLayersAccessor state, int count, boolean left) {
			if (this.hold.length != count || this.left != left) {
				return false;
			}
			for (int i = 0; i < count; i++) {
				ItemLayerAccessor layer = (ItemLayerAccessor) state.jaymospowers$layers()[i];
				if (this.hold[i] != layer.jaymospowers$transform() || i > 0 && this.corners[i] != layer.jaymospowers$extents().get() || !this.local[i].equals(layer.jaymospowers$local())) {
					return false;
				}
			}
			return true;
		}

		int ways() {
			int n = 1;
			for (Known known = this.next; known != null; known = known.next) {
				n++;
			}
			return n;
		}
	}

	private static final Map<Vector3fc[], Known> KNOWN = new WeakHashMap<>();
	/** So many ways to hold one model are kept (one that moves in the hand has a new one every frame), and so many models. */
	private static final int WAYS = 8, MODELS = 512;

	private Extent() {
	}

	static ShaftClear.@Nullable Reach of(ItemStackRenderState item) {
		ItemStateLayersAccessor state = (ItemStateLayersAccessor) item;
		int count = state.jaymospowers$count();
		if (count <= 0) {
			return null;
		}
		Vector3fc[] corners = ((ItemLayerAccessor) state.jaymospowers$layers()[0]).jaymospowers$extents().get();
		boolean left = state.jaymospowers$context().leftHand();
		Known first = KNOWN.get(corners);
		for (Known known = first; known != null; known = known.next) {
			if (known.is(state, count, left)) {
				return known.reach;
			}
		}
		if (KNOWN.size() > MODELS) {
			KNOWN.clear();
		}
		Known known = new Known(state, count, left, told(item), first == null || first.ways() >= WAYS ? null : first);
		KNOWN.put(corners, known);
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
