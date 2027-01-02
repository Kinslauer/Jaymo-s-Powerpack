package com.jaymoskitchen.client.ragdoll;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Dark Scythe (ports/dark-scythe) is hung on the body as that mod stands it, not on the arm that is drawn: with whoever holds it
 * limp or getting up, it stood by itself in the ground next to a hand that lay elsewhere. Here it goes with the hand ({@link #holds}),
 * and is laid on the ground rather than through it: first the shaft is raised as far as it takes, then the blade turned about it.
 * It turns no faster than {@link #TURN}, as an arm may be flung about quicker than anything that long.
 * <p>
 * The render thread's own; drawing only. Nothing for a body that stands, nor without that mod.
 */
public final class ScytheHeld {
	private static final Identifier SCYTHE = Identifier.fromNamespaceAndPath("darkscythe", "dark_scythe");
	/** From the grip (pixels of its own): the shaft's foot and head. */
	private static final float FOOT = 28.0F, HEAD = 32.5F;
	/** Its outermost points, out toward the blade and up the shaft: the foot, the blade's tip, its back, and the horn behind it. */
	private static final float[] POINTS = {0.0F, -FOOT, 24.0F, 2.0F, 24.0F, 14.0F, 15.0F, HEAD, -3.0F, HEAD, -13.0F, 18.0F, -13.0F, 28.0F};
	/** How far over the ground the middle of it lies (blocks). */
	private static final float OVER = 0.12F;
	/** The most it turns in a tick (radians). */
	private static final float TURN = (float) Math.toRadians(30.0);
	/** Not drawn for this long (ticks), it starts again from where that mod has it. */
	private static final float FORGOTTEN = 5.0F;
	/** The port bends an elbow about the front or back of the arm, this far from its middle (pixels). */
	private static final float EDGE = 2.0F;

	/** How one of them was last drawn. */
	private static final class Kept {
		final Quaternionf turn = new Quaternionf();
		float at = Float.NaN;
	}

	private static final Int2ObjectOpenHashMap<Kept> KEPT = new Int2ObjectOpenHashMap<>();
	/** From the hand as that mod has it to the hand as it's drawn, in what the body is drawn in. */
	private static final Matrix4f TO = new Matrix4f();
	private static @Nullable ArmedEntityRenderState holder;

	private ScytheHeld() {
	}

	static boolean is(ItemStack stack) {
		return SCYTHE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	/** Before whatever {@code arm} holds is drawn, with {@code model} as that mod has posed it. */
	public static void holds(Model<?> model, ArmedEntityRenderState state, ItemStack stack, HumanoidArm arm, PoseStack pose) {
		holder = null;
		if (stack.isEmpty() || arm != state.mainArm || state.getData(RagdollPose.KEY) == null && state.getData(RisePose.KEY) == null
			|| !(model instanceof HumanoidModel<?> body) || !is(stack)) {
			return;
		}
		boolean right = arm == HumanoidArm.RIGHT;
		int i = right ? 0 : 1;
		ModelPart part = right ? body.rightArm : body.leftArm;
		int used = Scratch.open();
		try {
			float bent = ScytheLimbs.bent(right), edge = bent == 0.0F ? 0.0F : bent > 0.0F ? -EDGE : EDGE;
			Matrix4f theirs = placed(Scratch.mat(), part);
			elbow(theirs, bent, edge);
			RagdollPose limp = state.getData(RagdollPose.KEY);
			// (what is left of that mod's own bend goes into our fold: ScytheLimbs#with)
			float own = ScytheLimbs.own(state, i), fold = (limp != null ? limp.elbow(right) : RisePose.elbow(state, right)) + bent * own;
			Matrix4f ours;
			ScytheLimbs.keep(body, false);
			try {
				if (limp != null) {
					RagdollPose.apply(body, state);
				}
				RisePose.apply(body, state);
				ours = placed(Scratch.mat(), body.root()).mul(placed(Scratch.mat(), part));
			} finally {
				LimbSplitter.rest(body.root());
				ScytheLimbs.keep(body, true);
			}
			elbow(ours, fold, edge * own);
			Matrix4f at = pose.last().pose();
			TO.set(at).mul(ours).mul(theirs.invertAffine()).mul(Scratch.mat().set(at).invertAffine());
			holder = state;
		} finally {
			Scratch.close(used);
		}
	}

	private static Matrix4f placed(Matrix4f out, ModelPart part) {
		return out.translation(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F).rotateZYX(part.zRot, part.yRot, part.xRot);
	}

	private static void elbow(Matrix4f arm, float bend, float edge) {
		if (bend != 0.0F) {
			arm.translate(0.0F, LimbFolds.ELBOW / 16.0F, edge / 16.0F).rotateX(bend).translate(0.0F, -LimbFolds.ELBOW / 16.0F, -edge / 16.0F);
		}
	}

	/** Right before that mod draws the scythe of {@code who}, its grip at the middle of {@code pose}. */
	public static void draws(LivingEntity who, PoseStack pose) {
		ArmedEntityRenderState state = holder;
		holder = null;
		if (state == null || who == null) {
			return;
		}
		Matrix4f at = pose.last().pose();
		int used = Scratch.open();
		try {
			Vector3f grip = at.getScale(Scratch.vec());
			float size = grip.x / 16.0F;
			Quaternionf was = at.getUnnormalizedRotation(Scratch.turn()).normalize();
			Matrix4f to = Scratch.mat().set(TO).mul(at);
			Quaternionf turn = to.getUnnormalizedRotation(Scratch.turn()).normalize();
			to.getTranslation(grip);
			Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
			float floor = (float) (state.y - eye.y) + OVER;
			// (drawn elsewhere than in the world, a picture of a body has no ground)
			if (Math.abs(grip.x - (state.x - eye.x)) < 4.0 && Math.abs(grip.z - (state.z - eye.z)) < 4.0 && Math.abs(grip.y - floor) < 4.0F) {
				Kept kept = kept(who.getId());
				float since = state.ageInTicks - kept.at;
				if (!(since >= 0.0F && since < FORGOTTEN)) {
					kept.turn.set(was);
					since = 1.0F;
				}
				clear(turn, grip.y - floor, size);
				float off = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(kept.turn.dot(turn)))), most = TURN * since;
				if (off > most) {
					turn.set(Scratch.turn().set(kept.turn).slerp(turn, most / off));
					clear(turn, grip.y - floor, size);
				}
				kept.turn.set(turn);
				kept.at = state.ageInTicks;
				float low = lowest(turn, size) + grip.y - floor;
				if (low < 0.0F) {
					grip.y -= low;
				}
			}
			at.translationRotateScale(grip, turn, size * 16.0F);
			pose.last().normal().rotation(turn);
		} finally {
			Scratch.close(used);
		}
	}

	private static Kept kept(int id) {
		Kept kept = KEPT.get(id);
		if (kept == null) {
			if (KEPT.size() >= 32) {
				KEPT.clear();
			}
			KEPT.put(id, kept = new Kept());
		}
		return kept;
	}

	/** {@code turn} changed as little as keeps the scythe out of the ground, its grip {@code high} over it. */
	private static void clear(Quaternionf turn, float high, float size) {
		float h = Math.max(high, 0.0F);
		Vector3f shaft = turn.transform(Scratch.vec(0.0F, 1.0F, 0.0F));
		float up = Mth.clamp(shaft.y, Math.max(-1.0F, -h / (HEAD * size)), Math.min(1.0F, h / (FOOT * size)));
		if (Math.abs(up - shaft.y) > 1.0E-5F) {
			// (the axis that raises it: straight up or down it has none, and falls any way)
			float flat = (float) Math.sqrt(shaft.x * shaft.x + shaft.z * shaft.z), by = (float) (Math.asin(up) - Math.asin(Mth.clamp(shaft.y, -1.0F, 1.0F)));
			Vector3f axis = flat > 1.0E-4F ? Scratch.vec(-shaft.z / flat, 0.0F, shaft.x / flat) : Scratch.vec(1.0F, 0.0F, 0.0F);
			turn.premul(Scratch.turn().rotationAxis(by, axis.x, axis.y, axis.z));
			turn.transform(shaft.set(0.0F, 1.0F, 0.0F));
		}
		float rise = (float) Math.sqrt(Math.max(0.0F, 1.0F - shaft.y * shaft.y));
		if (rise < 1.0E-3F) {
			return;
		}
		// how steeply the blade may point down, and how steeply up before the horn behind it is in the ground
		float down = -rise, most = rise;
		for (int i = 0; i < POINTS.length; i += 2) {
			float free = Math.max(0.0F, h + shaft.y * POINTS[i + 1] * size);
			if (POINTS[i] > 0.0F) {
				down = Math.max(down, -free / (POINTS[i] * size));
			} else if (POINTS[i] < 0.0F) {
				most = Math.min(most, -free / (POINTS[i] * size));
			}
		}
		Vector3f blade = turn.transform(Scratch.vec(1.0F, 0.0F, 0.0F)), side = turn.transform(Scratch.vec(0.0F, 0.0F, 1.0F));
		float now = blade.y / rise, want = Mth.clamp(now, down / rise, most / rise);
		if (Math.abs(want - now) > 1.0E-5F) {
			// (turned by a about the shaft, the blade's height goes as cos a * blade.y - sin a * side.y)
			double from = Math.atan2(blade.y, -side.y), to = Math.asin(want);
			if (side.y > 0.0F) {
				to = Math.PI - to;
			}
			turn.rotateY((float) Mth.wrapDegrees(Math.toDegrees(to - from)) * Mth.DEG_TO_RAD);
		}
	}

	/** How low its lowest point is under (or over) the grip. */
	private static float lowest(Quaternionf turn, float size) {
		float low = 0.0F;
		Vector3f point = Scratch.vec();
		for (int i = 0; i < POINTS.length; i += 2) {
			low = Math.min(low, turn.transform(point.set(POINTS[i] * size, POINTS[i + 1] * size, 0.0F)).y);
		}
		return low;
	}
}
