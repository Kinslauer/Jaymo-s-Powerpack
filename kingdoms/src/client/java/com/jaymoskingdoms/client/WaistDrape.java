package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.bb.BbModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The waist of a set of plate ({@link ReverentLayer}), made in one stiff piece on the body: every step and every crouch had the thighs go
 * through it. Its belt stays on the body, the plate on either hip goes with that leg from the hip down, what hangs down behind is cut off at
 * the hips and swings with the legs, as the harness's skirts do ({@link HarnessDrape}), and so does all that's in front, from the fold of the belly down ({@link Lap}). Standing straight it's drawn as it was made, and the
 * model it's read from isn't changed.
 */
final class WaistDrape {
	/** A box not past the middle by more than this is a hip's own plate, if it goes further under the hips than {@link #UNDER}; one on both sides of the legs that doesn't is the belt (pixels). */
	private static final float MIDDLE = 0.5F, UNDER = 1.5F;
	/** The legs' bones on the body (pixels). */
	private static final float LEG_X = 1.9F;
	private static final float EPS = 0.01F;
	/** A plate's upper edge may come this far up past the hip as the leg turns, and slides down the leg by what it would come further, this far at the most (pixels). */
	private static final float COMES = 0.5F, SLIDES = 1.25F;
	private static final Quaternionf TURN = new Quaternionf();
	private static final Vector3f CORNER = new Vector3f();

	/** What stays on the body, and hung from that what goes with each leg and what swings in front and behind; null for none. */
	final ModelPart belt;
	private final @Nullable ModelPart right, left, front, back;
	/** How far the upper edge of each hip's plate goes from the leg's joint (least x, most x, least z, most z). */
	private final float[] rightEdge, leftEdge;
	private final float frontLong, backLong, frontOut, backOut;

	private WaistDrape(List<List<float[]>> belt, List<List<float[]>> right, List<List<float[]>> left, List<List<float[]>> front, List<List<float[]>> back) {
		this.right = part(right, LEG_X, -HarnessDrape.HIP, 0.0F);
		this.left = part(left, -LEG_X, -HarnessDrape.HIP, 0.0F);
		this.back = part(back, 0.0F, 0.0F, HarnessDrape.HIP);
		this.rightEdge = edge(flat(right), LEG_X);
		this.leftEdge = edge(flat(left), -LEG_X);
		List<float[]> ahead = flat(front), behind = flat(back);
		this.frontLong = HarnessDrape.length(ahead);
		this.backLong = HarnessDrape.length(behind);
		this.frontOut = HarnessDrape.out(ahead, -1.0F);
		this.front = front.isEmpty() ? null : Lap.part(front, this.frontOut, PartPose.ZERO);
		this.backOut = HarnessDrape.out(behind, 1.0F);
		Map<String, ModelPart> hung = new LinkedHashMap<>();
		// (not hung on the legs' own bones: those are bent at the knee, and a plate that goes a little past it would be creased with them)
		if (this.right != null) {
			hung.put("jaymoskingdoms_hip_right", this.right);
		}
		if (this.left != null) {
			hung.put("jaymoskingdoms_hip_left", this.left);
		}
		if (this.front != null) {
			hung.put("jaymoskingdoms_skirt_front", this.front);
		}
		if (this.back != null) {
			hung.put("jaymoskingdoms_skirt_back", this.back);
		}
		this.belt = new ModelPart(bake(belt), hung);
		this.belt.setInitialPose(PartPose.ZERO);
	}

	/** Each box on its own: one that was cut has a face less. */
	static List<ModelPart.Cube> bake(List<List<float[]>> boxes) {
		List<ModelPart.Cube> out = new ArrayList<>();
		for (List<float[]> box : boxes) {
			out.addAll(BbModel.bake(box));
		}
		return out;
	}

	/** {@code boxes} moved by {@code x, y} as a part hung {@code down}; null for none. */
	private static @Nullable ModelPart part(List<List<float[]>> boxes, float x, float y, float down) {
		if (boxes.isEmpty()) {
			return null;
		}
		List<List<float[]>> at = new ArrayList<>();
		for (List<float[]> box : boxes) {
			at.add(moved(box, x, y - down, 0.0F));
		}
		ModelPart part = new ModelPart(bake(at), Map.of());
		part.setInitialPose(PartPose.offset(0.0F, down, 0.0F));
		part.loadPose(part.getInitialPose());
		return part;
	}

	/** {@code x}: what takes them to the leg's own frame. */
	private static float[] edge(List<float[]> plate, float x) {
		return new float[] {-most(plate, 0, -1.0F) + x, most(plate, 0, 1.0F) + x, -most(plate, 2, -1.0F), most(plate, 2, 1.0F)};
	}

	/** A hip's plate let down its leg until its upper edge is out of the breastplate. */
	private static void slide(ModelPart plate, float[] edge) {
		TURN.rotationZYX(plate.zRot, plate.yRot, plate.xRot);
		float up = 0.0F;
		for (int i = 0; i < 4; i++) {
			up = Math.max(up, -TURN.transform(CORNER.set(edge[i & 1], 0.0F, edge[2 + (i >> 1)])).y);
		}
		float by = Math.clamp(up - COMES, 0.0F, SLIDES);
		TURN.transform(CORNER.set(0.0F, by, 0.0F));
		plate.x += CORNER.x;
		plate.y += CORNER.y;
		plate.z += CORNER.z;
	}

	static List<float[]> flat(List<List<float[]>> boxes) {
		List<float[]> out = new ArrayList<>();
		boxes.forEach(out::addAll);
		return out;
	}

	/** {@code model}'s waist ({@code waist}, on {@code holder} if it has one) in its parts; null if it has none, or it's made some way that can't be cut up. */
	static @Nullable WaistDrape of(BbModel model, String waist, String holder) {
		ModelPart made = model.find(waist), on = model.find(holder);
		if (made == null || turned(made) || on != null && (turned(on) || model.children(holder).size() != 1 || !model.quads(holder).isEmpty())) {
			return null;
		}
		PartPose at = made.getInitialPose(), under = on == null ? PartPose.ZERO : on.getInitialPose();
		float x = at.x() + under.x(), y = at.y() + under.y(), z = at.z() + under.z();
		List<float[]> quads = moved(model.quads(waist), x, y, z);
		for (Map.Entry<String, ModelPart> child : model.children(waist).entrySet()) {
			// (one made of panels, each on a bone of its own)
			PartPose own = child.getValue().getInitialPose();
			if (turned(child.getValue()) || !model.children(child.getKey()).isEmpty()) {
				return null;
			}
			quads.addAll(moved(model.quads(child.getKey()), x + own.x(), y + own.y(), z + own.z()));
		}
		List<List<float[]>> belt = new ArrayList<>(), right = new ArrayList<>(), left = new ArrayList<>(), front = new ArrayList<>(), back = new ArrayList<>();
		// (six faces to a box, as the model is read)
		for (int start = 0; start < quads.size(); start += 6) {
			List<float[]> box = quads.subList(start, Math.min(start + 6, quads.size()));
			float lowest = most(box, 1, 1.0F), ahead = -most(box, 2, -1.0F), behind = most(box, 2, 1.0F);
			if (lowest > HarnessDrape.HIP + UNDER && (most(box, 0, 1.0F) < MIDDLE || -most(box, 0, -1.0F) > -MIDDLE)) {
				// (what of it is over the hip stays with the belt: on the leg it went into the breastplate)
				List<List<float[]>> leg = most(box, 0, 1.0F) < MIDDLE ? right : left;
				if (cuts(box)) {
					List<float[]> top = new ArrayList<>(), below = new ArrayList<>();
					for (float[] quad : box) {
						float[][] hip = HarnessDrape.split(quad, 1, HarnessDrape.HIP);
						if (hip[0] != null) {
							top.add(hip[0]);
						}
						if (hip[1] != null) {
							below.add(hip[1]);
						}
					}
					Lap.box(top, belt, front);
					add(leg, below);
				} else {
					add(leg, new ArrayList<>(box));
				}
			} else if (lowest <= HarnessDrape.HIP || ahead < 0.0F && behind > 0.0F && lowest <= HarnessDrape.HIP + UNDER || !square(box)) {
				Lap.box(new ArrayList<>(box), belt, front);
			} else {
				List<float[]> top = new ArrayList<>(), fore = new ArrayList<>(), aft = new ArrayList<>();
				for (float[] quad : box) {
					float[][] hip = HarnessDrape.split(quad, 1, HarnessDrape.HIP);
					if (hip[0] != null) {
						top.add(hip[0]);
					}
					if (hip[1] != null) {
						float[][] half = HarnessDrape.split(hip[1], 2, 0.0F);
						if (half[0] != null) {
							fore.add(half[0]);
						}
						if (half[1] != null) {
							aft.add(half[1]);
						}
					}
				}
				Lap.box(top, belt, front);
				add(front, fore);
				add(back, aft);
			}
		}
		return right.isEmpty() && left.isEmpty() && front.isEmpty() && back.isEmpty() ? null : new WaistDrape(belt, right, left, front, back);
	}

	private static void add(List<List<float[]>> to, List<float[]> box) {
		if (!box.isEmpty()) {
			to.add(box);
		}
	}

	/** What hangs from it set by {@code piece}'s legs as they are now. */
	void hang(HumanoidModel<?> piece) {
		if (this.right != null) {
			HarnessDrape.ride(this.right, piece.body, piece.rightLeg);
			slide(this.right, this.rightEdge);
		}
		if (this.left != null) {
			HarnessDrape.ride(this.left, piece.body, piece.leftLeg);
			slide(this.left, this.leftEdge);
		}
		if (this.front != null) {
			Lap.turn(piece, this.front, this.frontOut, this.frontLong);
		}
		HarnessDrape.skirts(piece, null, this.back, this.frontLong, this.backLong, this.frontOut, this.backOut);
	}

	static boolean turned(ModelPart part) {
		PartPose pose = part.getInitialPose();
		return Math.abs(pose.xRot()) + Math.abs(pose.yRot()) + Math.abs(pose.zRot()) > EPS;
	}

	/** The furthest {@code quads} go along {@code axis} one way ({@code way} 1) or the other (-1), counted that way. */
	static float most(List<float[]> quads, int axis, float way) {
		float most = -Float.MAX_VALUE;
		for (float[] quad : quads) {
			for (int v = 0; v < 4; v++) {
				most = Math.max(most, quad[v * 5 + axis] * way);
			}
		}
		return most;
	}

	/** Whether every face of a box that goes past the hips can be cut in two there. */
	private static boolean cuts(List<float[]> box) {
		for (float[] quad : box) {
			float[][] hip = HarnessDrape.split(quad, 1, HarnessDrape.HIP);
			List<float[]> face = List.of(quad);
			if ((hip[0] == null || hip[1] == null) && -most(face, 1, -1.0F) < HarnessDrape.HIP - EPS && most(face, 1, 1.0F) > HarnessDrape.HIP + EPS) {
				return false;
			}
		}
		return true;
	}

	/** Whether every face lies square to the body: only such a box is cut clean. */
	static boolean square(List<float[]> quads) {
		for (float[] quad : quads) {
			boolean flat = false;
			for (int axis = 0; axis < 3 && !flat; axis++) {
				flat = Math.abs(quad[axis] - quad[5 + axis]) < EPS && Math.abs(quad[axis] - quad[10 + axis]) < EPS && Math.abs(quad[axis] - quad[15 + axis]) < EPS;
			}
			if (!flat) {
				return false;
			}
		}
		return true;
	}

	static List<float[]> moved(List<float[]> quads, float x, float y, float z) {
		List<float[]> out = new ArrayList<>();
		for (float[] quad : quads) {
			float[] to = quad.clone();
			for (int v = 0; v < 4; v++) {
				to[v * 5] += x;
				to[v * 5 + 1] += y;
				to[v * 5 + 2] += z;
			}
			out.add(to);
		}
		return out;
	}
}
