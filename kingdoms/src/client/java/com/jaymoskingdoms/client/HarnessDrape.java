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
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The harness's cloth hung on the body ({@link HeraldryLayer}) kept out of the limbs as they move. Andy (2026-12-03): "The
 * harness seems to clip on a few of these npcs, one while swimming, another while opening a chest".
 * <p>
 * A piece hangs on one bone, and everything on the body bone stood still while the arms and legs under it moved:
 * <ul>
 * <li><b>The shoulders</b>: a hood's or a coif's short cape, a cowl, a mantle and the cloak's collar reach out over the
 * tops of the arms, and the cloak's sides fall inside them. An arm raised to reach into a chest, or swung in a stroke,
 * came up through the cloth, and the cloak's side showed as a slab where the arm had been. The cloth past the body's
 * sides ({@link #SHOULDER}) is cut off its cube and turns with the arm under it, about the shoulder, as a spaulder does.</li>
 * <li><b>The skirts</b>: a tabard's, a giornea's and a robe's panels, a cuirass's tassets and the hem of every coat hang
 * below the waist on the body, and a leg kicked forward or back (walking, and most of all swimming) went through them.
 * Below the hips ({@link #HIP}) they are cut off, the front from the back, and each swings with the leg that goes
 * furthest its way once that leg would touch it ({@link #swing}: a tabard standing well off the legs hardly moves, a
 * tight skirt goes with the knee), from the fold of the belly a little over the hips ({@link #hang}): crouching, the hips
 * come up into the belly and out of its middle, and the thighs with them.</li>
 * </ul>
 * The cut pieces stay children of the body, so whatever fits the body ({@link HarnessFit}, {@link McaHarnessFit}) fits
 * them too, and standing still the piece is drawn exactly as it was made. The cloak's cape, which hangs from the
 * shoulders behind, is lifted clear of the legs and arms that swing back into it ({@link #capeClear}).
 */
final class HarnessDrape {
	/** Where a body piece's cloth is cut for the arms (pixels across, the body's sides) and for the legs (down, the hips). */
	static final float SHOULDER = 4.0F, HIP = 12.0F;
	/**
	 * A body cube reaching this far out on either side (pixels) is cloth over the shoulders, if it starts no higher than
	 * {@link #SHOULDER_TOP} (a bevor's or a wrapper's sides go up round the chin, on the neck) and above {@link #SHOULDER_DEPTH}.
	 */
	static final float SHOULDER_REACH = 5.15F, SHOULDER_TOP = -1.5F, SHOULDER_DEPTH = 10.0F;
	/** How far before or behind its bone a leg's face is with plate on (pixels), and the most a skirt is swung (radians). */
	static final float LEG_FACE = 2.8F, SKIRT_MAX = 1.6F;
	/** How far over the hips the belly folds, where a skirt swings from, and how much room it keeps from a leg (pixels). */
	static final float FOLD = 4.0F, SKIRT_ROOM = 0.3F;
	/** How far down a leg it's looked at, every so much (pixels): down to the knee, what's under it folds the other way. */
	private static final float KNEE = 7.0F, EACH = 1.0F;
	/** A leg this far past a skirt's hem no longer moves it, and it's less and less over so much before that (pixels). */
	private static final float PAST_HEM = 4.0F, HEM_EASE = 3.0F;
	/** Swung this far (radians) a skirt has gone all the way up into the fold. */
	private static final float FOLDED = 0.5F;
	/** Where the cloak's cape hangs from (the model's {@code cape} bone: pixels down and back), and how long it is. */
	static final float CAPE_Y = 0.0F, CAPE_Z = 3.2F, CAPE_LENGTH = 21.0F;
	/** How far behind its bone a leg's or an arm's back stands with clothes on (pixels), and the room kept from the cape. */
	static final float LEG_BACK = 2.5F, ARM_BACK = 2.5F, CAPE_ROOM = 0.4F;
	/** Half as wide as the cape is, and half a limb (pixels). */
	private static final float CAPE_HALF = 5.5F;
	/** The most the cape is lifted back (radians). */
	static final float CAPE_MAX = 1.4F;
	/** The bones the cut pieces hang from, by side. */
	private static final String RIGHT = "jaymoskingdoms_drape_right", LEFT = "jaymoskingdoms_drape_left", FRONT = "jaymoskingdoms_skirt_front",
		BACK = "jaymoskingdoms_skirt_back";
	/** The arms' pivots on the body (pixels): where the shoulders' cloth turns about. */
	private static final float ARM_X = 5.0F, ARM_Y = 2.0F;
	private static final float EPS = 0.01F;

	/** The parts of one piece that move on their own; any may be null (nothing of the piece there). */
	record Parts(@Nullable ModelPart right, @Nullable ModelPart left, @Nullable ModelPart front, @Nullable ModelPart back, float frontLong, float backLong,
		float frontOut, float backOut) {
		boolean any() {
			return this.right != null || this.left != null || this.front != null || this.back != null;
		}
	}

	private HarnessDrape() {
	}

	/**
	 * {@code model}'s body bone ({@code body}, as {@link HeraldryLayer} names it) cut up: the cloth over the shoulders and the
	 * skirts below the hips as children of their own, the rest as it was, with the bone's own children (a cloak's cape).
	 * Null when nothing of it needs cutting.
	 */
	static @Nullable Cut cut(BbModel model, String body, int chestCut) {
		ModelPart made = model.find(body);
		if (made == null) {
			return null;
		}
		List<float[]> quads = model.quads(body);
		List<float[]> keep = new ArrayList<>(), right = new ArrayList<>(), left = new ArrayList<>(), front = new ArrayList<>(), back = new ArrayList<>();
		// six quads to a cube, as the model is read: a cube is over the shoulders as a whole
		for (int start = 0; start < quads.size(); start += 6) {
			List<float[]> cube = quads.subList(start, Math.min(start + 6, quads.size()));
			boolean shoulder = shoulder(cube);
			for (float[] quad : cube) {
				List<float[]> rest = new ArrayList<>();
				if (shoulder) {
					// the cloth past each side rides that arm
					float[][] r = split(quad, 0, -SHOULDER);
					if (r[0] != null) {
						right.add(r[0]);
					}
					if (r[1] != null) {
						float[][] l = split(r[1], 0, SHOULDER);
						if (l[0] != null) {
							rest.add(l[0]);
						}
						if (l[1] != null) {
							left.add(l[1]);
						}
					}
				} else {
					rest.add(quad);
				}
				for (float[] q : rest) {
					// below the hips: the front swings with the forward leg, the back with the leg behind
					float[][] hip = split(q, 1, HIP);
					if (hip[0] != null) {
						if (chestCut == 0) {
							keep.add(hip[0]);
						} else {
							// Split long panels at the upper chest and waist so the collar stays flush and the chest gently eases back to the hip.
							for (float[] upper : split(hip[0], 1, 3.0F)) {
								if (upper == null) {
									continue;
								}
								for (float[] face : split(upper, 1, 7.0F)) {
									if (face != null) {
										keep.add(taper(face, chestCut));
									}
								}
							}
						}
					}
					if (hip[1] != null) {
						float[][] fb = split(hip[1], 2, 0.0F);
						if (fb[0] != null) {
							front.add(fb[0]);
						}
						if (fb[1] != null) {
							back.add(fb[1]);
						}
					}
				}
			}
		}
		if (chestCut == 0 && right.isEmpty() && left.isEmpty() && front.isEmpty() && back.isEmpty()) {
			return null;
		}
		Map<String, ModelPart> children = model.children(body);
		ModelPart r = part(right, -ARM_X, ARM_Y, 0.0F), l = part(left, ARM_X, ARM_Y, 0.0F), f = part(front, 0.0F, HIP, 0.0F), b = part(back, 0.0F, HIP, 0.0F);
		Map<String, ModelPart> all = new LinkedHashMap<>(children);
		putIf(all, RIGHT, r);
		putIf(all, LEFT, l);
		putIf(all, FRONT, f);
		putIf(all, BACK, b);
		ModelPart cut = new ModelPart(BbModel.bake(keep), all);
		cut.setInitialPose(made.getInitialPose());
		cut.loadPose(made.getInitialPose());
		return new Cut(cut, new Parts(r, l, f, b, length(front), length(back), out(front, -1.0F), out(back, 1.0F)));
	}

	/** Never mutate the shared source quads. Collar and hip stay at their original Z; the chest eases gently forward. */
	private static float[] taper(float[] face, int cut) {
		float[] fitted = face.clone();
		for (int i = 0; i < 20; i += 5) {
			float y = face[i + 1];
			float upper = Mth.clamp((y - 0.5F) / 2.5F, 0.0F, 1.0F);
			float lower = Mth.clamp((HIP - y) / (HIP - 7.0F), 0.0F, 1.0F);
			float fraction = Math.min(upper, lower);
			if (face[i + 2] < 0.0F) {
				fitted[i + 2] -= (cut * 0.25F) * fraction;
			}
		}
		return fitted;
	}

	/** A body bone cut up ({@link #cut}): the part drawn in its place, and the parts that move. */
	record Cut(ModelPart body, Parts parts) {
	}

	/** How far a skirt's hem is under the hips (pixels). */
	static float length(List<float[]> quads) {
		float low = HIP;
		for (float[] quad : quads) {
			for (int v = 0; v < 4; v++) {
				low = Math.max(low, quad[v * 5 + 1]);
			}
		}
		return low - HIP;
	}

	/** How far a skirt's face stands out on its {@code side} (-1 the front, 1 the back) of the body's middle (pixels). */
	static float out(List<float[]> quads, float side) {
		float out = 0.0F;
		for (float[] quad : quads) {
			for (int v = 0; v < 4; v++) {
				out = Math.max(out, quad[v * 5 + 2] * side);
			}
		}
		return out;
	}

	/** Whether a cube's quads are cloth over the shoulders: reaching past the body's sides out over the arms, above the waist. */
	private static boolean shoulder(List<float[]> cube) {
		float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE;
		for (float[] quad : cube) {
			for (int v = 0; v < 4; v++) {
				minX = Math.min(minX, quad[v * 5]);
				maxX = Math.max(maxX, quad[v * 5]);
				minY = Math.min(minY, quad[v * 5 + 1]);
			}
		}
		return (maxX > SHOULDER_REACH || minX < -SHOULDER_REACH) && minY >= SHOULDER_TOP && minY < SHOULDER_DEPTH;
	}

	private static void putIf(Map<String, ModelPart> map, String name, @Nullable ModelPart part) {
		if (part != null) {
			map.put(name, part);
		}
	}

	/** {@code quads} (in the body's frame) as a part turning about ({@code x}, {@code y}, {@code z}) of the body; null for none. */
	static @Nullable ModelPart part(List<float[]> quads, float x, float y, float z) {
		if (quads.isEmpty()) {
			return null;
		}
		List<float[]> moved = new ArrayList<>();
		for (float[] quad : quads) {
			float[] m = quad.clone();
			for (int v = 0; v < 4; v++) {
				m[v * 5] -= x;
				m[v * 5 + 1] -= y;
				m[v * 5 + 2] -= z;
			}
			moved.add(m);
		}
		ModelPart part = new ModelPart(BbModel.bake(moved), Map.of());
		PartPose pose = PartPose.offset(x, y, z);
		part.setInitialPose(pose);
		part.loadPose(pose);
		return part;
	}

	/**
	 * A quad ({x, y, z, u, v} four times, then the normal) cut by the plane where coordinate {@code axis} (0 x, 1 y, 2 z) is
	 * {@code at}: {the part below it, the part above it}, either null for none. A quad the plane crosses is cut only where
	 * both halves are four-cornered (a face square to the plane, as every face of an unturned cube is); a turned one goes
	 * whole to the side its middle is on.
	 */
	static float[][] split(float[] quad, int axis, float at) {
		float[] d = new float[4];
		boolean below = false, above = false;
		float middle = 0.0F;
		for (int v = 0; v < 4; v++) {
			d[v] = quad[v * 5 + axis] - at;
			below |= d[v] < -EPS;
			above |= d[v] > EPS;
			middle += d[v] / 4.0F;
		}
		if (!above) {
			return new float[][] {quad, null};
		}
		if (!below) {
			return new float[][] {null, quad};
		}
		float[] lo = clip(quad, d, -1.0F), hi = clip(quad, d, 1.0F);
		if (lo == null || hi == null) {
			return middle < 0.0F ? new float[][] {quad, null} : new float[][] {null, quad};
		}
		return new float[][] {lo, hi};
	}

	/** The part of {@code quad} on {@code side} (-1 below, 1 above) of the plane its corners are {@code d} from; null if it isn't four-cornered. */
	private static float @Nullable [] clip(float[] quad, float[] d, float side) {
		List<float[]> corners = new ArrayList<>();
		for (int v = 0; v < 4; v++) {
			int n = (v + 1) % 4;
			float dv = d[v] * side, dn = d[n] * side;
			boolean in = dv >= -EPS, nextIn = dn >= -EPS;
			if (in) {
				corners.add(corner(quad, v));
			}
			if (in != nextIn && Math.abs(dv) > EPS && Math.abs(dn) > EPS) {
				float t = dv / (dv - dn);
				float[] a = corner(quad, v), b = corner(quad, n), c = new float[5];
				for (int i = 0; i < 5; i++) {
					c[i] = a[i] + (b[i] - a[i]) * t;
				}
				corners.add(c);
			}
		}
		if (corners.size() != 4) {
			return null;
		}
		float[] out = quad.clone();
		for (int v = 0; v < 4; v++) {
			System.arraycopy(corners.get(v), 0, out, v * 5, 5);
		}
		return out;
	}

	private static float[] corner(float[] quad, int v) {
		float[] c = new float[5];
		System.arraycopy(quad, v * 5, c, 0, 5);
		return c;
	}

	/**
	 * Poses one piece's cut parts on {@code piece} (posed as the wearer): the shoulders' cloth turned as the arms are turned
	 * from the body, the skirts swung with the legs. Once as it's animated and again right before it's drawn: the poses laid
	 * over a body (catching its balance, walking a shove off, lying limp) turn its legs after the first time.
	 */
	static void pose(HumanoidModel<?> piece, Parts parts) {
		ModelPart body = piece.body;
		Quaternionf unBody = new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot).conjugate();
		Vector3f euler = new Vector3f();
		if (parts.right() != null) {
			turnAs(parts.right(), piece.rightArm, unBody, euler);
		}
		if (parts.left() != null) {
			turnAs(parts.left(), piece.leftArm, unBody, euler);
		}
		skirts(piece, parts.front(), parts.back(), parts.frontLong(), parts.backLong(), parts.frontOut(), parts.backOut());
	}

	/** The skirts on {@code piece}'s body swung with its legs as they are now: the {@code front} and the {@code back}, null for none. */
	static void skirts(HumanoidModel<?> piece, @Nullable ModelPart front, @Nullable ModelPart back, float frontLong, float backLong, float frontOut, float backOut) {
		if (front != null) {
			hang(front, Math.max(swing(piece.body, piece.rightLeg, -1.0F, frontOut, frontLong), swing(piece.body, piece.leftLeg, -1.0F, frontOut, frontLong)), -1.0F,
				frontOut);
		}
		if (back != null) {
			hang(back, Math.max(swing(piece.body, piece.rightLeg, 1.0F, backOut, backLong), swing(piece.body, piece.leftLeg, 1.0F, backOut, backLong)), 1.0F, backOut);
		}
	}

	// (the render thread's own, used over and over)
	private static final Quaternionf UN_BODY = new Quaternionf(), LEG = new Quaternionf();
	private static final Vector3f AT = new Vector3f(), ALONG = new Vector3f(), FACE = new Vector3f();

	/**
	 * How far (radians) a skirt on {@code side} (-1 the front, 1 the back), its face {@code out} from the body's middle and {@code length} long
	 * below the hips, swings out of {@code leg}'s way: none while the leg is behind its face, and no leap as it comes to it.
	 */
	static float swing(ModelPart body, ModelPart leg, float side, float out, float length) {
		if (!leg.visible) {
			return 0.0F;
		}
		set(body, leg);
		LEG.transform(ALONG.set(0.0F, 1.0F, 0.0F));
		// (one that hangs close has the leg's face on its own while it's straight: that doesn't swing it)
		LEG.transform(FACE.set(0.0F, 0.0F, side * Math.min(LEG_FACE, out - SKIRT_ROOM)));
		float most = 0.0F;
		for (float down = 0.0F; down <= KNEE; down += EACH) {
			float under = AT.y + FACE.y + ALONG.y * down - HIP + FOLD, past = (AT.z + FACE.z + ALONG.z * down) * side - out + SKIRT_ROOM;
			if (past <= 0.0F || under <= -2.0F) {
				continue;
			}
			float low = Math.max(under, 0.0F);
			float turn = Math.min(SKIRT_MAX, (float)Mth.atan2(past, low + 0.25F));
			turn *= Mth.clamp((length + FOLD + PAST_HEM - Mth.sqrt(low * low + past * past)) / HEM_EASE, 0.0F, 1.0F);
			most = Math.max(most, turn * Mth.clamp((under + 2.0F) / 2.0F, 0.0F, 1.0F));
		}
		return most;
	}

	/** {@code part} (a child of the body) set as {@code leg} is, about the same spot. */
	static void ride(ModelPart part, ModelPart body, ModelPart leg) {
		part.visible = leg.visible;
		set(body, leg);
		LEG.getEulerAnglesZYX(FACE);
		part.setPos(AT.x, AT.y, AT.z);
		part.setRotation(FACE.x, FACE.y, FACE.z);
		part.xScale = leg.xScale / scale(body.xScale);
		part.yScale = leg.yScale / scale(body.yScale);
		part.zScale = leg.zScale / scale(body.zScale);
	}

	/** Where {@code limb} is on the {@code body}, and how it's turned there, into {@link #AT} and {@link #LEG}. */
	private static void set(ModelPart body, ModelPart limb) {
		UN_BODY.rotationZYX(body.zRot, body.yRot, body.xRot).conjugate();
		UN_BODY.transform(AT.set(limb.x - body.x, limb.y - body.y, limb.z - body.z)).div(scale(body.xScale), scale(body.yScale), scale(body.zScale));
		LEG.rotationZYX(limb.zRot, limb.yRot, limb.xRot).premul(UN_BODY);
	}

	private static float scale(float scale) {
		return Math.abs(scale) < 0.01F ? 1.0F : scale;
	}

	/**
	 * A skirt swung out by {@code turn} on its {@code side}, from the fold of the belly, its face {@code out} from the middle. It starts at
	 * the hips hanging straight, and goes up into the fold by degrees as it swings, so its top stays on the belly.
	 */
	static void hang(ModelPart skirt, float turn, float side, float out) {
		float in = Math.min(1.0F, turn / FOLDED), down = FOLD * (1.0F - in * in * (3.0F - 2.0F * in));
		float cos = Mth.cos(turn), sin = Mth.sin(turn) * side;
		skirt.xRot = turn * side;
		skirt.y = HIP - FOLD + down * cos + side * out * sin;
		skirt.z = side * out + down * sin - side * out * cos;
	}

	/** {@code part} (a child of the body) turned as {@code arm} is turned from the body ({@code unBody}: the body's turn undone). */
	private static void turnAs(ModelPart part, ModelPart arm, Quaternionf unBody, Vector3f euler) {
		new Quaternionf(unBody).mul(new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot)).getEulerAnglesZYX(euler);
		part.xRot = euler.x;
		part.yRot = euler.y;
		part.zRot = euler.z;
	}

	/**
	 * How far back (radians, as the cape's own turn) the cloak's cape must hang to clear the legs and arms of {@code piece}
	 * swung back into it: never less than {@code now}. The cape hangs from {@link #CAPE_Y}, {@link #CAPE_Z} on the body,
	 * {@link #CAPE_LENGTH} long; each limb's back is tried at a few points along it, where it really is: an arm flung out to
	 * the side is beside the cape, not behind it, and used to swing it into the ground under somebody lying on it.
	 */
	static float capeClear(HumanoidModel<?> piece, float now) {
		float need = Math.max(clear(piece.body, piece.rightLeg, 12.0F, LEG_BACK, now), clear(piece.body, piece.leftLeg, 12.0F, LEG_BACK, now));
		need = Math.max(need, Math.max(clear(piece.body, piece.rightArm, 10.0F, ARM_BACK, now), clear(piece.body, piece.leftArm, 10.0F, ARM_BACK, now)));
		return Math.min(need, Math.max(now, CAPE_MAX));
	}

	/** The cape's turn that clears {@code limb}, {@code length} long and {@code depth} behind its middle thick; {@code now} if it's not in the cape's way. */
	private static float clear(ModelPart body, ModelPart limb, float length, float depth, float now) {
		if (!limb.visible) {
			return now;
		}
		set(body, limb);
		LEG.transform(ALONG.set(0.0F, 1.0F, 0.0F));
		float back = depth * Mth.sqrt(Math.max(0.0F, 1.0F - ALONG.z * ALONG.z)), need = now;
		for (float along = 0.0F; along <= length; along += 2.0F) {
			float y = AT.y + ALONG.y * along - CAPE_Y, z = AT.z + ALONG.z * along + back + CAPE_ROOM - CAPE_Z;
			// (less and less the further it's past the cape's side)
			float beside = Mth.clamp(1.0F - (Math.abs(AT.x + ALONG.x * along) - CAPE_HALF) / 2.0F, 0.0F, 1.0F);
			if (beside > 0.0F && z > 0.0F && y > 0.5F && y <= CAPE_LENGTH) {
				need = Math.max(need, now + Math.max(0.0F, (float)Mth.atan2(z, y) - now) * beside);
			}
		}
		return need;
	}
}
