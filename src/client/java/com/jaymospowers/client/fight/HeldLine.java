package com.jaymospowers.client.fight;

import com.jaymospowers.client.mixin.ItemLayerAccessor;
import com.jaymospowers.client.mixin.ItemStateLayersAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Lays a held weapon along the line a fighter's hands and strokes go by. An item's own hold (its model's third person
 * display) leans it, ten degrees for most, and stands it a pixel or two off the middle of the fist, which suits an arm hanging
 * at rest; between two hands on a grip the haft misses the second one, and the blade isn't where the stroke is. The line of
 * the weapon is told from that hold alone: a sprite's lies corner to corner, a model's of its own may stand upright.
 */
final class HeldLine {
	/** A weapon leaning further than this is held so on purpose, or isn't drawn along any of the lines known here. */
	private static final float MOST = 25.0F * Mth.DEG_TO_RAD;

	/** The turn that brings the weapon upright in the hand's frame, and the shift across that brings it to the fist's middle (blocks). */
	private record Line(Quaternionf turn, float x, float z) {
	}

	private static final Line AS_IS = new Line(new Quaternionf(), 0.0F, 0.0F);
	/** Each hold's, worked out once; the left hand's apart. */
	private static final Map<ItemTransform, Line> RIGHT = new WeakHashMap<>(), LEFT = new WeakHashMap<>();

	private HeldLine() {
	}

	/** Turns {@code poses}, in the hand's frame (the weapon up +y), so {@code item} runs up its line. */
	static void lay(ItemStackRenderState item, PoseStack poses) {
		ItemStateLayersAccessor state = (ItemStateLayersAccessor) item;
		ItemLayerAccessor layer = (ItemLayerAccessor) state.jaymospowers$layers()[0];
		if (layer.jaymospowers$special() != null) {
			return;
		}
		boolean left = state.jaymospowers$context().leftHand();
		ItemTransform hold = layer.jaymospowers$transform();
		Map<ItemTransform, Line> lines = left ? LEFT : RIGHT;
		Line line = lines.get(hold);
		if (line == null) {
			lines.put(hold, line = line(hold, left));
		}
		if (line != AS_IS) {
			poses.translate(line.x, 0.0F, line.z);
			poses.rotate(line.turn);
		}
	}

	private static Line line(ItemTransform hold, boolean left) {
		PoseStack stack = new PoseStack();
		hold.apply(left, stack.last());
		Matrix4f held = stack.last().pose();
		Vector3f up = null;
		for (int across = -1; across <= 1; across++) {
			Vector3f along = held.transformDirection(new Vector3f(across, 1.0F, 0.0F)).normalize();
			up = up == null || along.y > up.y ? along : up;
		}
		if (!up.isFinite() || up.y < Mth.cos(MOST)) {
			return AS_IS;
		}
		Quaternionf turn = new Quaternionf().rotationTo(up, new Vector3f(0.0F, 1.0F, 0.0F));
		Vector3f middle = turn.transform(held.transformPosition(new Vector3f(0.5F)));
		return new Line(turn, -middle.x, -middle.z);
	}
}
