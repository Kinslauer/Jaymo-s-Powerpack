package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.pw.client.DrawnPoses;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Dark Scythe (ports/dark-scythe) bends elbows and knees by itself: each limb keeps an angle, and is drawn by that mod while
 * it has one. A limb the balance, a limp body or a rise has taken would go on being bent for a blow it no longer makes; and one
 * we fold as well isn't drawn at all, as that mod finds no sides on a box of {@code KneeBend}'s. So whatever is taken from it is
 * straightened first ({@link #take}), and what it still has a share of goes into our fold ({@link #with}).
 * <p>
 * The Suit of Death is drawn off the body's own limbs, with the layers: before our poses for the drawing, and knowing only that mod's
 * bends. For as long as a piece is drawn the limbs are posed and bent as the body will be ({@link #wear}, {@link #worn}): by ours, and by
 * the walk, the run and the blows of Jaymo's Powers, whose knees the body's own legs have then.
 * <p>
 * The render thread's own, on kept memory. Without that mod nothing here does anything.
 */
public final class ScytheLimbs {
	private static final String BEND = "com.wope.armorrebalance.core.client.Bend";
	private static final @Nullable MethodHandle ANGLE = find(true), SET = find(false);
	private static final boolean HERE = ANGLE != null && SET != null;
	/** Under this (radians) a fold isn't worth drawing. */
	private static final float LEAST = 0.01F;

	/** The right and left arm, the right and left leg: those taken from that mod, and how much of its bend is still to be drawn. */
	private static final ModelPart[] TAKEN = new ModelPart[4];
	private static final float[] LEFT = new float[4];
	/** How far that mod had each of the four bent before anything was taken from it. */
	private static final float[] BENT = new float[4];
	/** The same four while a piece of the suit is drawn, null for one that's still that mod's to bend; how that mod had them; and how they're folded as the body is drawn. */
	private static final ModelPart[] LIMBS = new ModelPart[4];
	private static final float[] HAD = new float[4], FOLDS = new float[4], READ = new float[3], LEGS = new float[6];
	private static final boolean[] THEIRS = new boolean[4];
	/** Without Jaymo's Powers: those not folded yet while it's asked how they will be. */
	private static final ModelPart[] HELD = new ModelPart[4], STILL = new ModelPart[4];
	/** Head, body and the four limbs as they were before the piece: place, turn and size. */
	private static final float[] WAS = new float[6 * 9];
	private static boolean known, wearing, posed;

	private ScytheLimbs() {
	}

	private static @Nullable MethodHandle find(boolean angle) {
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			ClassLoader loader = ScytheLimbs.class.getClassLoader();
			return angle
				? lookup.findVirtual(Class.forName(BEND + "$Limb", false, loader), "darkscythe$bend", MethodType.methodType(float.class))
					.asType(MethodType.methodType(float.class, ModelPart.class))
				: lookup.findStatic(Class.forName(BEND, false, loader), "set", MethodType.methodType(void.class, ModelPart.class, float.class, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	private static float angle(ModelPart limb) {
		try {
			return (float) ANGLE.invokeExact(limb);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	private static void set(ModelPart limb, float angle, float joint) {
		try {
			SET.invokeExact(limb, angle, joint);
		} catch (Throwable e) {
			// (it stays as that mod has it)
		}
	}

	private static ModelPart limb(HumanoidModel<?> model, int i) {
		return i == 0 ? model.rightArm : i == 1 ? model.leftArm : i == 2 ? model.rightLeg : model.leftLeg;
	}

	/** After every pose: the limbs a pose of ours has taken are no longer bent by that mod. */
	public static void take(Object model, Object state) {
		if (!HERE) {
			return;
		}
		known = false;
		for (int i = 0; i < 4; i++) {
			TAKEN[i] = null;
		}
		if (!(model instanceof HumanoidModel<?> body) || !(state instanceof EntityRenderState render) || !ours(render)) {
			return;
		}
		for (int i = 0; i < 4; i++) {
			ModelPart limb = limb(body, i);
			float angle = angle(limb), own = angle == 0.0F ? 1.0F : own(render, i);
			BENT[i] = angle;
			if (own < 1.0F) {
				set(limb, 0.0F, 0.0F);
				TAKEN[i] = limb;
				LEFT[i] = angle * own;
			}
		}
	}

	private static boolean ours(EntityRenderState state) {
		return state.getData(RagdollPose.KEY) != null || state.getData(RisePose.KEY) != null || state.getData(BalanceDraw.KEY) != null;
	}

	/** How far that mod bent the right or the left elbow of the body {@link #take} was last asked about. */
	static float bent(boolean right) {
		return BENT[right ? 0 : 1];
	}

	/** How much of limb {@code i} (0 to 1) is left to the pose under ours. */
	static float own(EntityRenderState state, int i) {
		RisePose.Frame rise = state.getData(RisePose.KEY);
		if (rise != null) {
			return i < 2 ? RisePose.back(rise) : BalanceDraw.smooth((rise.up() - RisePose.LEGS_BACK) / (1.0F - RisePose.LEGS_BACK));
		}
		if (state.getData(RagdollPose.KEY) != null) {
			return 0.0F;
		}
		BalanceDraw.Frame balance = state.getData(BalanceDraw.KEY);
		return 1.0F - (i < 2 ? BalanceDraw.smooth(balance.thrown) * (1.0F - balance.arms[i]) : Math.max(0.0F, balance.share));
	}

	/** Our fold of {@code limb} with what is left of that mod's bend in it. */
	static float with(ModelPart limb, float bend) {
		for (int i = 0; i < 4; i++) {
			if (TAKEN[i] == limb) {
				TAKEN[i] = null;
				return bend + LEFT[i];
			}
		}
		return bend;
	}

	/** After our folds: what is left of that mod's bends in limbs none of them folded. */
	public static void rest() {
		if (!HERE) {
			return;
		}
		for (int i = 0; i < 4; i++) {
			ModelPart limb = TAKEN[i];
			if (limb != null && Math.abs(LEFT[i]) >= LEAST) {
				LimbFolds.fold(limb, 0.0F, joint(i));
			}
			TAKEN[i] = null;
		}
	}

	private static float joint(int i) {
		return i < 2 ? LimbFolds.ELBOW : LimbFolds.KNEE;
	}

	// ---- the suit

	/** Before a piece of the suit is drawn off {@code body}'s limbs. */
	public static void wear(HumanoidModel<?> body, EntityRenderState state) {
		if (!HERE) {
			return;
		}
		wearing = true;
		boolean limp = state.getData(RagdollPose.KEY) != null;
		// (the balance has posed them for all the layers already)
		posed = limp || state.getData(RisePose.KEY) != null;
		if (posed) {
			keep(body, false);
			if (limp) {
				RagdollPose.apply(body, state);
			}
			RisePose.apply(body, state);
		}
		if (!known) {
			// (one piece after the other: they all fold alike)
			known = true;
			folds(body, state, limp);
		}
		for (int i = 0; i < 4; i++) {
			ModelPart limb = THEIRS[i] ? null : limb(body, i);
			LIMBS[i] = limb;
			if (limb != null) {
				HAD[i] = angle(limb);
				set(limb, FOLDS[i], joint(i));
			}
		}
	}

	private static final String CLIENT = "com.wope.armorrebalance.core.client.";
	private static @Nullable Method dress;
	private static boolean shapeless;

	/** Tells {@link WornBulk} how far {@code stack}'s piece of the suit stands off a limp body. */
	public static void bulk(ItemStack stack, EntityRenderState state) {
		if (!HERE || shapeless || !WornBulk.asks()) {
			return;
		}
		try {
			if (dress == null) {
				dress = Class.forName(CLIENT + "Dress", false, ScytheLimbs.class.getClassLoader()).getMethod("of", ItemStack.class);
			}
			Object mesh = dress.invoke(null, stack);
			if (mesh != null) {
				WornBulk.other(mesh, state, () -> shape(mesh));
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			shapeless = true;
		}
	}

	/** The corners of a piece's bones, for each of {@link RiseFloor#PARTS}: that mod has them as they stand, 24 pixels from the neck to the ground, the middle at 8. */
	private static List<List<Vector3f>> shape(Object mesh) {
		List<List<Vector3f>> all = WornBulk.none();
		try {
			for (Object bone : (List<?>) mesh.getClass().getField("bones").get(mesh)) {
				String name = (String) bone.getClass().getField("name").get(bone);
				if (name.equals("halo")) {
					// (light)
					continue;
				}
				int part = name.equals("head") ? 0 : name.equals("right_arm") ? 1 : name.equals("left_arm") ? 2 : name.equals("right_leg") ? 3 : name.equals("left_leg") ? 4 : 5;
				float x = part == 0 || part == 5 ? 0.0F : (part < 3 ? 5.0F : 1.9F) * (part % 2 == 1 ? -1.0F : 1.0F), y = part == 0 || part == 5 ? 0.0F : part < 3 ? 2.0F : 12.0F;
				for (Object quad : (List<?>) bone.getClass().getField("quads").get(bone)) {
					for (Vector3f corner : (Vector3f[]) quad.getClass().getMethod("pos").invoke(quad)) {
						all.get(part).add(new Vector3f(8.0F - corner.x - x, 24.0F - corner.y - y, corner.z - 8.0F));
					}
				}
			}
		} catch (ReflectiveOperationException | ClassCastException e) {
			shapeless = true;
		}
		return all;
	}

	/** How the limbs of {@code body} will be folded once it's drawn: laid on it just as they are then, asked for, and taken off again. */
	private static void folds(HumanoidModel<?> body, EntityRenderState state, boolean limp) {
		boolean alone = KitchenFreerun.enabled();
		if (alone) {
			for (int i = 0; i < 4; i++) {
				STILL[i] = TAKEN[i];
			}
			DrawnPoses.legs(body, state, LEGS);
			for (int i = 0; i < 4; i++) {
				TAKEN[i] = STILL[i];
				STILL[i] = null;
			}
		}
		for (int i = 0; i < 4; i++) {
			FOLDS[i] = 0.0F;
			HELD[i] = alone ? limb(body, i) : null;
		}
		try {
			BalanceDraw.fold(body, state);
			RisePose.fold(body, state);
			rest();
			LimbFolds.others(body, state);
			for (int i = 0; i < 4; i++) {
				ModelPart limb = limb(body, i);
				READ[0] = alone ? FOLDS[i] : 0.0F;
				READ[2] = 0.0F;
				LimbFolds.read(limb, READ, 0);
				// (one none of us folds is as that mod bends it; the suit has no fold to the side)
				THEIRS[i] = angle(limb) != 0.0F;
				FOLDS[i] = READ[2] == 0.0F ? READ[0] : 0.0F;
			}
		} finally {
			LimbFolds.restore();
			for (int i = 0; i < 4; i++) {
				HELD[i] = null;
			}
		}
		for (int i = 0; i < 4; i++) {
			ModelPart limb = limb(body, i);
			if (alone && i >= 2 && LEGS[3 * i - 6] != 0.0F && LEGS[3 * i - 4] == 0.0F) {
				// (a leg that mod bends as well is the deeper of the two)
				FOLDS[i] = LEGS[3 * i - 6];
				THEIRS[i] = FOLDS[i] == angle(limb);
			}
			if (limp && limb.hasChild(LimbSplitter.LOWER) && limb.getChild(LimbSplitter.LOWER).visible) {
				FOLDS[i] = limb.getChild(LimbSplitter.LOWER).xRot;
				THEIRS[i] = false;
			}
			if (Math.abs(FOLDS[i]) < LEAST) {
				FOLDS[i] = 0.0F;
			}
		}
	}

	/** Without Jaymo's Powers: {@code limb} is folded by {@code bend}. The first to fold a limb has it. */
	static void folded(ModelPart limb, float bend) {
		for (int i = 0; i < 4; i++) {
			if (HELD[i] == limb) {
				HELD[i] = null;
				FOLDS[i] = bend;
			}
		}
	}

	/** Whether a half of the suit bent by {@code angle} turns about the middle of the limb, as ours do; that mod's turn about its front or back. */
	public static boolean middle(float angle) {
		for (int i = 0; wearing && i < 4; i++) {
			if (LIMBS[i] != null && FOLDS[i] == angle) {
				return true;
			}
		}
		return false;
	}

	/** Once the piece is drawn: the body's limbs as they were. */
	public static void worn(HumanoidModel<?> body) {
		if (!wearing) {
			return;
		}
		wearing = false;
		for (int i = 0; i < 4; i++) {
			if (LIMBS[i] != null) {
				set(LIMBS[i], HAD[i], HAD[i] == 0.0F ? 0.0F : joint(i));
			}
			LIMBS[i] = null;
		}
		if (posed) {
			LimbSplitter.rest(body.root());
			keep(body, true);
		}
	}

	static void keep(HumanoidModel<?> body, boolean back) {
		for (int i = 0; i < 6; i++) {
			ModelPart part = i == 4 ? body.head : i == 5 ? body.body : limb(body, i);
			int at = i * 9;
			if (back) {
				part.x = WAS[at];
				part.y = WAS[at + 1];
				part.z = WAS[at + 2];
				part.xRot = WAS[at + 3];
				part.yRot = WAS[at + 4];
				part.zRot = WAS[at + 5];
				part.xScale = WAS[at + 6];
				part.yScale = WAS[at + 7];
				part.zScale = WAS[at + 8];
			} else {
				WAS[at] = part.x;
				WAS[at + 1] = part.y;
				WAS[at + 2] = part.z;
				WAS[at + 3] = part.xRot;
				WAS[at + 4] = part.yRot;
				WAS[at + 5] = part.zRot;
				WAS[at + 6] = part.xScale;
				WAS[at + 7] = part.yScale;
				WAS[at + 8] = part.zScale;
			}
		}
	}
}
