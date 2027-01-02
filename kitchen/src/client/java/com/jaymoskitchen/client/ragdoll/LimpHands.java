package com.jaymoskitchen.client.ragdoll;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * What a hand holds is placed by the arm as the layers find it, and that arm stands: a limp pose and a rise are only laid on the body
 * as it's drawn, later. So a sword hung in the air where the hand of someone standing would be. Here the body is posed for as long as
 * a hand of it is asked for ({@link #take}, {@link #give}), and what it holds lies on the ground rather than through it ({@link #lay}).
 * <p>
 * The render thread's own; drawing only. Nothing for a body that stands. The Dark Scythe has {@link ScytheHeld}.
 */
public final class LimpHands {
	private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg", "arms"};
	private static final ModelPart[] KEPT = new ModelPart[PARTS.length + 1];
	private static final float[] WAS = new float[KEPT.length * 9];
	private static final boolean[] SHOWN = new boolean[KEPT.length];
	/** How far over the ground it lies (blocks), and how near its holder it has to be drawn for there to be a ground. */
	private static final float OVER = 0.01F, NEAR = 4.0F;
	/** A thing that hangs straighter down than this (of its length, out to the side) is tipped away from the body. */
	private static final float STRAIGHT = 0.3F;
	private static final int TRIES = 4;

	/** The corners of what is held, from the grip (blocks). */
	private static float[] corners = new float[3 * 64];
	private static int count;
	private static final Matrix4f AT = new Matrix4f();
	private static final Vector3f CORNER = new Vector3f();
	private static final Consumer<Vector3fc> ADD = LimpHands::add;

	private LimpHands() {
	}

	/** Before a hand is asked for: whether {@code model} is posed as it will be drawn until {@link #give}. */
	public static boolean take(Model<?> model, EntityRenderState state, ItemStack stack) {
		RagdollPose limp = state.getData(RagdollPose.KEY);
		if (limp == null && state.getData(RisePose.KEY) == null || stack.isEmpty() || ScytheHeld.is(stack) || PackRig.of(model)) {
			return false;
		}
		ModelPart root = model.root();
		if (!root.hasChild("right_arm") || !root.hasChild("left_arm")) {
			return false;
		}
		for (int i = 0; i < KEPT.length; i++) {
			ModelPart part = i == PARTS.length ? root : root.hasChild(PARTS[i]) ? root.getChild(PARTS[i]) : null;
			KEPT[i] = part;
			if (part != null) {
				int at = i * 9;
				WAS[at] = part.x;
				WAS[at + 1] = part.y;
				WAS[at + 2] = part.z;
				WAS[at + 3] = part.xRot;
				WAS[at + 4] = part.yRot;
				WAS[at + 5] = part.zRot;
				WAS[at + 6] = part.xScale;
				WAS[at + 7] = part.yScale;
				WAS[at + 8] = part.zScale;
				SHOWN[i] = part.visible;
			}
		}
		if (limp != null) {
			RagdollPose.apply(model, state);
		}
		RisePose.apply(model, state);
		return true;
	}

	/** The body as it was before {@link #take}. */
	public static void give(Model<?> model) {
		LimbSplitter.rest(model.root());
		for (int i = 0; i < KEPT.length; i++) {
			ModelPart part = KEPT[i];
			KEPT[i] = null;
			if (part != null) {
				int at = i * 9;
				part.x = WAS[at];
				part.y = WAS[at + 1];
				part.z = WAS[at + 2];
				part.xRot = WAS[at + 3];
				part.yRot = WAS[at + 4];
				part.zRot = WAS[at + 5];
				part.xScale = WAS[at + 6];
				part.yScale = WAS[at + 7];
				part.zScale = WAS[at + 8];
				part.visible = SHOWN[i];
			}
		}
	}

	/** Right before {@code item} is drawn, its grip at the middle of {@code pose}: turned about the grip as little as keeps it out of the ground. */
	public static void lay(EntityRenderState state, ItemStackRenderState item, ItemStack stack, PoseStack pose) {
		if (state.getData(RagdollPose.KEY) == null && state.getData(RisePose.KEY) == null || ScytheHeld.is(stack)) {
			return;
		}
		Matrix4f at = pose.last().pose();
		Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		float x = at.m30(), y = at.m31(), z = at.m32(), outX = x - (float) (state.x - eye.x), outZ = z - (float) (state.z - eye.z), floor = (float) (state.y - eye.y) + OVER;
		// (drawn elsewhere than in the world, a picture of a body has no ground)
		if (Math.abs(outX) > NEAR || Math.abs(outZ) > NEAR || Math.abs(y - floor) > NEAR) {
			return;
		}
		// (a hand that lies lower than the body stands, over an edge or down a slope, has its own ground)
		float least = Math.min(0.0F, floor - y);
		count = 0;
		AT.set(at).setTranslation(0.0F, 0.0F, 0.0F);
		item.visitExtents(ADD);
		int used = Scratch.open();
		try {
			Quaternionf turn = Scratch.turn(), by = Scratch.turn();
			float out = (float) Math.sqrt(outX * outX + outZ * outZ), low = 0.0F;
			outX = out > 1.0E-3F ? outX / out : 1.0F;
			outZ = out > 1.0E-3F ? outZ / out : 0.0F;
			for (int i = 0; i <= TRIES; i++) {
				int lowest = lowest();
				low = lowest < 0 ? 0.0F : corners[lowest + 1] - least;
				if (low >= -1.0E-4F || i == TRIES) {
					break;
				}
				float cx = corners[lowest], cy = corners[lowest + 1], cz = corners[lowest + 2], flat = (float) Math.sqrt(cx * cx + cz * cz);
				float length = (float) Math.sqrt(flat * flat + cy * cy), away = Math.max(0.0F, STRAIGHT * length - flat);
				float fx = cx + outX * away, fz = cz + outZ * away, f = (float) Math.sqrt(fx * fx + fz * fz);
				if (f < 1.0E-5F) {
					break;
				}
				double raised = Math.asin(Mth.clamp(least / length, -1.0F, 1.0F)) - Math.asin(Mth.clamp(cy / length, -1.0F, 1.0F));
				by.rotationAxis((float) raised, -fz / f, 0.0F, fx / f);
				turn.premul(by);
				for (int c = 0; c < count; c += 3) {
					by.transform(CORNER.set(corners[c], corners[c + 1], corners[c + 2]));
					corners[c] = CORNER.x;
					corners[c + 1] = CORNER.y;
					corners[c + 2] = CORNER.z;
				}
			}
			if (turn.w < 1.0F || low < 0.0F) {
				AT.translationRotate(x, y - Math.min(0.0F, low), z, turn).translate(-x, -y, -z).mul(at, at);
				pose.last().normal().rotateLocal(turn);
			}
		} finally {
			Scratch.close(used);
		}
	}

	private static void add(Vector3fc corner) {
		if (count + 3 > corners.length) {
			corners = Arrays.copyOf(corners, corners.length * 2);
		}
		AT.transformPosition(corner, CORNER);
		corners[count++] = CORNER.x;
		corners[count++] = CORNER.y;
		corners[count++] = CORNER.z;
	}

	private static int lowest() {
		int at = -1;
		for (int c = 0; c < count; c += 3) {
			if (at < 0 || corners[c + 1] < corners[at + 1]) {
				at = c;
			}
		}
		return at;
	}
}
