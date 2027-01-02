package com.jaymospowers.client.fight;

import com.jaymospowers.client.mixin.ItemLayerAccessor;
import com.jaymospowers.client.mixin.ItemStateLayersAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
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

	/** Whether a left hand's hold has the weapon's edge on the same side as the right hand's: each worked out once. */
	private static final Map<ItemTransform, Boolean> TURNED = new WeakHashMap<>();
	/** Two holds nearer each other than this are the same (the trace of the turn between them: 60 degrees). */
	private static final float SAME = 2.0F;

	/**
	 * Whether {@code item} is to be turned half round in the left hand for its edge to lead. The game holds most things the same way round in
	 * both hands, but a left hand's strokes are the right one's in a mirror, and would be struck with the back of an axe.
	 */
	static boolean turned(ItemStackRenderState item, ItemStack stack) {
		ItemStateLayersAccessor state = (ItemStateLayersAccessor) item;
		if (!state.jaymospowers$context().leftHand()) {
			return false;
		}
		ItemTransform hold = ((ItemLayerAccessor) state.jaymospowers$layers()[0]).jaymospowers$transform();
		Boolean turned = TURNED.get(hold);
		if (turned == null) {
			ItemStackRenderState other = new ItemStackRenderState();
			Minecraft minecraft = Minecraft.getInstance();
			minecraft.getItemModelResolver().updateForTopItem(other, stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, minecraft.level, null, 0);
			turned = !other.isEmpty() && same(hold, ((ItemLayerAccessor) ((ItemStateLayersAccessor) (Object) other).jaymospowers$layers()[0]).jaymospowers$transform());
			TURNED.put(hold, turned);
		}
		return turned;
	}

	/** Whether {@code left} in the left hand has a weapon just as {@code right} has it in the right one. */
	static boolean same(ItemTransform left, ItemTransform right) {
		PoseStack one = new PoseStack(), two = new PoseStack();
		left.apply(true, one.last());
		right.apply(false, two.last());
		Quaternionf turn = one.last().pose().getUnnormalizedRotation(new Quaternionf()).conjugate().mul(two.last().pose().getUnnormalizedRotation(new Quaternionf()));
		// (held flat side ahead, an edge is to one side in either hand)
		Vector3f flat = two.last().pose().transformDirection(new Vector3f(0.0F, 0.0F, 1.0F)).normalize();
		return 4.0F * turn.w * turn.w - 1.0F > SAME && Math.abs(flat.x) > 0.5F;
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
