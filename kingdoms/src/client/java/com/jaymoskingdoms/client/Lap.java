package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.bb.BbModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * What a breastplate or a belt ({@link ReverentLayer}, {@link WaistDrape}) has in front of the belly, from the fold of it down. Its boxes go
 * right round the trunk in one piece, so the thighs of one who sits, kneels, crouches or curls up came out through the front of it. That front
 * is cut off at the fold and turns up out of the thighs' way about its own upper edge, and stays on them, as a fauld does; the sides and the
 * back stay on the body, and what was inside the trunk, where nobody sees it, is left out. With the legs straight it's drawn as it was made,
 * and the model it's read from isn't changed.
 */
final class Lap {
	/** Where the belly folds, and half as wide and half as deep as the trunk is (pixels). */
	static final float TOP = HarnessDrape.HIP - HarnessDrape.FOLD;
	private static final float WIDE = 4.0F, DEEP = 2.0F;
	/** One that goes no further than this under the fold, or stands out no further than that from the trunk, is left whole (pixels). */
	private static final float LEAST = 0.5F, CLOSE = 0.3F;
	private static final float EPS = 0.01F;
	/** How far one that's turned right up is lifted for each pixel it stands out: a belt's lies over the breastplate's then, not in it. */
	private static final float OVER = 0.25F;
	private static final String NAME = "jaymoskingdoms_lap";

	/** The breastplate with its lap hung from it. */
	final ModelPart body;
	private final ModelPart front;
	private final float length, out;

	private Lap(List<List<float[]>> kept, List<List<float[]>> front, Map<String, ModelPart> children, PartPose at) {
		List<float[]> all = WaistDrape.flat(front);
		this.length = HarnessDrape.length(all);
		this.out = HarnessDrape.out(all, -1.0F);
		this.front = part(front, this.out, at);
		children.put(NAME, this.front);
		this.body = new ModelPart(WaistDrape.bake(kept), children);
		this.body.setInitialPose(at);
		this.body.loadPose(at);
	}

	/** {@code model}'s {@code bone} on the body with its lap cut off; null if nothing of it is in the thighs' way. */
	static @Nullable Lap of(BbModel model, String bone) {
		ModelPart made = model.find(bone);
		if (made == null || WaistDrape.turned(made)) {
			return null;
		}
		PartPose at = made.getInitialPose();
		List<List<float[]>> kept = new ArrayList<>(), front = new ArrayList<>();
		cut(WaistDrape.moved(model.quads(bone), at.x(), at.y(), at.z()), kept, front);
		Map<String, ModelPart> children = new LinkedHashMap<>();
		model.children(bone).forEach((name, child) -> {
			PartPose on = child.getInitialPose();
			List<List<float[]>> stays = new ArrayList<>(), swings = new ArrayList<>();
			if (model.children(name).isEmpty() && !WaistDrape.turned(child)) {
				cut(WaistDrape.moved(model.quads(name), at.x() + on.x(), at.y() + on.y(), at.z() + on.z()), stays, swings);
			}
			if (swings.isEmpty()) {
				children.put(name, child);
			} else {
				kept.addAll(stays);
				front.addAll(swings);
			}
		});
		if (front.isEmpty()) {
			return null;
		}
		kept.replaceAll(box -> WaistDrape.moved(box, -at.x(), -at.y(), -at.z()));
		return new Lap(kept, front, children, at);
	}

	private static void cut(List<float[]> quads, List<List<float[]>> kept, List<List<float[]>> front) {
		// (six faces to a box, as the model is read)
		for (int start = 0; start < quads.size(); start += 6) {
			box(new ArrayList<>(quads.subList(start, Math.min(start + 6, quads.size()))), kept, front);
		}
	}

	/** One {@code box} (in the body's frame): to {@code front} what's before the trunk under the fold, to {@code kept} the rest that shows. */
	static void box(List<float[]> box, List<List<float[]>> kept, List<List<float[]>> front) {
		if (box.isEmpty()) {
			return;
		}
		if (WaistDrape.most(box, 1, 1.0F) < TOP + LEAST || WaistDrape.most(box, 2, -1.0F) < DEEP + CLOSE) {
			kept.add(box);
			return;
		}
		List<float[]> top = new ArrayList<>(), fore = new ArrayList<>(), aft = new ArrayList<>(), right = new ArrayList<>(), left = new ArrayList<>();
		for (float[] quad : box) {
			float[] rest = quad;
			for (int i = 0; i < 5 && rest != null; i++) {
				int axis = i == 0 ? 1 : i < 3 ? 2 : 0;
				float at = i == 0 ? TOP : i == 1 ? -DEEP : i == 2 ? DEEP : i == 3 ? -WIDE : WIDE;
				boolean below = i == 0 || i == 1 || i == 3;
				float[][] two = HarnessDrape.split(rest, axis, at);
				if ((two[0] == null || two[1] == null) && crosses(rest, axis, at)) {
					// (one that stands too much askew to be cut clean)
					kept.add(box);
					return;
				}
				float[] taken = below ? two[0] : two[1];
				if (taken != null) {
					(i == 0 ? top : i == 1 ? fore : i == 2 ? aft : i == 3 ? right : left).add(taken);
				}
				rest = below ? two[1] : two[0];
			}
		}
		for (List<float[]> wall : List.of(top, aft, right, left)) {
			if (!wall.isEmpty()) {
				kept.add(wall);
			}
		}
		if (!fore.isEmpty()) {
			front.add(fore);
		}
	}

	private static boolean crosses(float[] quad, int axis, float at) {
		List<float[]> one = List.of(quad);
		return -WaistDrape.most(one, axis, -1.0F) < at - EPS && WaistDrape.most(one, axis, 1.0F) > at + EPS;
	}

	/** {@code boxes} (in the body's frame) as a part that turns about the fold, {@code out} before the body's middle, on a bone that's {@code at}. */
	static ModelPart part(List<List<float[]>> boxes, float out, PartPose at) {
		List<List<float[]>> hung = new ArrayList<>();
		for (List<float[]> box : boxes) {
			hung.add(WaistDrape.moved(box, 0.0F, -TOP, out));
		}
		ModelPart part = new ModelPart(WaistDrape.bake(hung), Map.of());
		part.setInitialPose(PartPose.offset(-at.x(), TOP - at.y(), -out - at.z()));
		part.loadPose(part.getInitialPose());
		return part;
	}

	/** {@code front}, made so, turned out of the way of {@code piece}'s legs as they are now. */
	static void turn(HumanoidModel<?> piece, ModelPart front, float out, float length) {
		front.xRot = -Math.max(HarnessDrape.swing(piece.body, piece.rightLeg, -1.0F, out, length), HarnessDrape.swing(piece.body, piece.leftLeg, -1.0F, out, length));
		front.y = front.getInitialPose().y() + OVER * (out - DEEP) * Mth.sin(front.xRot);
	}

	void hang(HumanoidModel<?> piece) {
		turn(piece, this.front, this.out, this.length);
	}
}
