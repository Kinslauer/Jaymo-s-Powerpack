package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.MotionPrefs;
import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.ragdoll.balance.BalancePose;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws a body catching its balance ({@link BalanceClient}).
 * <p>
 * {@link BalancePose} gives every part in the standing model's space, the trunk tipped about the hips and the head and arms
 * already moved with it. A weapon, a shield, a pack or a cape is placed from the renderer's stack, though, some of them from
 * a pose of their own that never looks at the arms. So the trunk's move goes on the stack ({@link #rotate}): whatever the
 * body wears or holds comes along, and a raised guard or a swing stays just as it is on a trunk that leans. The legs, and
 * arms with nothing to do, are then set against that trunk ({@link #apply}) so that they come out where the pose has them.
 * <p>
 * It's only the drawing: gameplay's limbs ({@code LimbBoxes}, {@code BodyRig}) are worked out from the entity and never
 * from here.
 */
public final class BalanceDraw {
	/** One frame of a body catching its balance. */
	public static final class Frame {
		final BalancePose pose = new BalancePose();
		final BalanceClient.Track track;
		final float partial;
		/** A model pixel on the renderer's stack (blocks, before the entity's own scale). */
		final float pixel;
		/** How much of the pose shows, and how far the arms are left alone (0 to 1). None until the stack is turned. */
		float share, arms;
		/** The trunk's turn as the stack has it, and the whole one; and where each moves the model's origin (pixels). */
		final Quaternionf turned = new Quaternionf(), whole = new Quaternionf();
		final Vector3f turnedBy = new Vector3f(), wholeBy = new Vector3f();

		Frame(BalanceClient.Track track, float partial, float pixel) {
			this.track = track;
			this.partial = partial;
			this.pixel = pixel;
		}
	}

	public static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:balance");

	/** With Reduced motion, this much of it. */
	private static final float REDUCED = 0.5F;
	/** The model's origin above the soles: {@code LivingEntityRenderer} lifts it 1.501 blocks of 16 pixels. */
	private static final float ORIGIN = 1.501F * 16.0F;

	private static final boolean POWERS = FabricLoader.getInstance().isModLoaded("jaymospowers");
	/** With Jaymo's Powers, its own say on which poses have a body to themselves (scenes, downed, climbing...), and its swing's key. */
	private static final @Nullable MethodHandle PLAYER_POSED = powers("posedOtherwise", AvatarRenderState.class),
		MOB_POSED = powers("mobPosedOtherwise", LivingEntityRenderState.class);
	private static final @Nullable RenderStateDataKey<?> SWING = swingKey();

	private BalanceDraw() {
	}

	private static @Nullable MethodHandle powers(String name, Class<?> state) {
		if (!POWERS) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.PoseTakeover"), name,
				MethodType.methodType(boolean.class, state));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable RenderStateDataKey<?> swingKey() {
		if (!POWERS) {
			return null;
		}
		try {
			return (RenderStateDataKey<?>) Class.forName("com.jaymospowers.client.fight.SwingPose").getField("KEY").get(null);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return null;
		}
	}

	/** Once a body's render state is filled in: its balance this frame, if it's catching it. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		BalanceClient.Track track = BalanceClient.get(entity);
		Minecraft minecraft = Minecraft.getInstance();
		if (track == null || entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson()) {
			// (your own body in first person keeps still: the view doesn't sway with it)
			state.setData(KEY, null);
			return;
		}
		Frame frame = new Frame(track, partialTicks, (float) (track.build.pixel() / Math.max(0.01F, entity.getScale())));
		track.body.sample(partialTicks, frame.pose);
		state.setData(KEY, frame);
	}

	/** Whether {@code state}'s body is catching its balance: Entity Model Features is paused for it, as for our other poses. */
	public static boolean on(EntityRenderState state) {
		return state.getData(KEY) != null;
	}

	/** After a renderer has turned the body to face its way (the stack at its feet, facing -z, y up): the trunk's lean. */
	public static void rotate(Model<?> model, LivingEntityRenderState state, PoseStack poseStack) {
		Frame frame = state.getData(KEY);
		if (frame == null) {
			return;
		}
		ModelPart root = model.root();
		if (state.deathTime > 0.0F || PackRig.of(model) || !root.hasChild("body") || !root.hasChild("head") || !root.hasChild("right_leg")
			|| !root.hasChild("left_leg")) {
			frame.share = 0.0F;
			return;
		}
		if (!frame.track.overScene && posedOtherwise(state)) {
			frame.share = 0.0F;
			frame.track.hide();
			return;
		}
		frame.share = frame.track.share(frame.partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F);
		frame.arms = frame.track.arms(armsBusy(state), frame.partial);
		if (frame.share <= 0.0F) {
			return;
		}
		BalancePose pose = frame.pose;
		int b = BalancePose.BODY;
		PartPose rest = root.getChild("body").getInitialPose();
		Vector3f neck = new Vector3f(rest.x(), rest.y(), rest.z());
		frame.whole.rotationZYX(pose.zRot[b], pose.yRot[b], pose.xRot[b]);
		frame.turned.identity().slerp(frame.whole, frame.share);
		// v is drawn at turn(v - neck) + neck + the neck's move
		frame.whole.transform(neck, frame.wholeBy).negate().add(neck).add(pose.x[b], pose.y[b], pose.z[b]);
		frame.turned.transform(neck, frame.turnedBy).negate().add(neck)
			.add(pose.x[b] * frame.share, pose.y[b] * frame.share, pose.z[b] * frame.share);
		// the model hangs upside down off the stack: its x and y the other way, its origin over the feet
		float p = frame.pixel, up = ORIGIN * p;
		poseStack.translate(-frame.turnedBy.x * p, up - frame.turnedBy.y * p, frame.turnedBy.z * p);
		poseStack.rotate(new Quaternionf(-frame.turned.x, -frame.turned.y, frame.turned.z, frame.turned.w));
		poseStack.translate(0.0F, -up, 0.0F);
	}

	/**
	 * After the model has animated and every other pose has been set: the head, arms and legs against the trunk the stack
	 * leans. A model that took its pose over from another already posed (MCA's clothes and armour) is left as it is.
	 */
	public static void apply(Model<?> model, Object renderState) {
		Frame frame = frame(renderState);
		if (frame == null || model instanceof HumanoidModel<?> copy && com.jaymoskitchen.pw.client.PosedCopy.of(copy)) {
			return;
		}
		ModelPart root = model.root();
		float free = frame.share * (1.0F - frame.arms);
		BalancePose pose = frame.pose;
		if (root.hasChild("body")) {
			// its own bend is the stack's now, but for the part of it a guard or a swing turns with
			ModelPart body = root.getChild("body");
			PartPose rest = body.getInitialPose();
			set(body, new Vector3f(rest.x(), rest.y(), rest.z()), new Quaternionf().rotationZYX(rest.zRot(), rest.yRot(), rest.xRot()), free);
		}
		if (root.hasChild("head")) {
			// laid under the way it looks, so it goes on looking there
			ModelPart head = root.getChild("head");
			Vector3f at = at(head, pose, BalancePose.HEAD);
			Quaternionf turn = turn(pose, BalancePose.HEAD);
			against(frame.whole, frame.wholeBy, at, turn);
			PartPose rest = head.getInitialPose();
			at.sub(rest.x(), rest.y(), rest.z()).mul(frame.share);
			turn(head, new Quaternionf().slerp(turn, frame.share).mul(turn(head)));
			head.x += at.x;
			head.y += at.y;
			head.z += at.z;
		}
		arm(root, "right_arm", frame, BalancePose.R_ARM, free);
		arm(root, "left_arm", frame, BalancePose.L_ARM, free);
		leg(root, "right_leg", frame, BalancePose.R_LEG);
		leg(root, "left_leg", frame, BalancePose.L_LEG);
	}

	/** Right before the model is drawn, ahead of every other pose's bends (the first to fold a limb has it): the knees and elbows. */
	public static void fold(Model<?> model, Object renderState) {
		Frame frame = frame(renderState);
		if (frame == null) {
			return;
		}
		ModelPart root = model.root();
		float[] bend = frame.pose.bend;
		if (root.hasChild("right_leg") && root.hasChild("left_leg")) {
			LimbFolds.knee(root.getChild("right_leg"), bend[BalancePose.R_KNEE] * frame.share);
			LimbFolds.knee(root.getChild("left_leg"), bend[BalancePose.L_KNEE] * frame.share);
		}
		float free = frame.share * (1.0F - frame.arms);
		if (free <= 0.0F || frame.arms > 0.5F) {
			return;
		}
		// (what a hand holds is placed from the whole arm, so an arm that holds something stays straight)
		boolean right = true, left = true;
		if (renderState instanceof ArmedEntityRenderState armed) {
			right = armed.rightHandItemState.isEmpty();
			left = armed.leftHandItemState.isEmpty();
		}
		if (right && root.hasChild("right_arm")) {
			LimbFolds.elbow(root.getChild("right_arm"), bend[BalancePose.R_ELBOW] * free);
		}
		if (left && root.hasChild("left_arm")) {
			LimbFolds.elbow(root.getChild("left_arm"), bend[BalancePose.L_ELBOW] * free);
		}
	}

	private static @Nullable Frame frame(Object renderState) {
		Frame frame = renderState instanceof EntityRenderState state ? state.getData(KEY) : null;
		return frame == null || frame.share <= 0.0F ? null : frame;
	}

	private static void arm(ModelPart root, String name, Frame frame, int part, float free) {
		if (free <= 0.0F || !root.hasChild(name)) {
			return;
		}
		ModelPart arm = root.getChild(name);
		Vector3f at = at(arm, frame.pose, part);
		Quaternionf turn = turn(frame.pose, part);
		against(frame.whole, frame.wholeBy, at, turn);
		set(arm, at, turn, free);
	}

	/** A leg goes where the pose has it in the world, whatever the trunk over it does: the sole stays on its spot. */
	private static void leg(ModelPart root, String name, Frame frame, int part) {
		if (!root.hasChild(name)) {
			return;
		}
		ModelPart leg = root.getChild(name);
		set(leg, at(leg, frame.pose, part), turn(frame.pose, part), frame.share);
		Vector3f at = new Vector3f(leg.x, leg.y, leg.z);
		Quaternionf turn = turn(leg);
		against(frame.turned, frame.turnedBy, at, turn);
		turn(leg, turn);
		leg.x = at.x;
		leg.y = at.y;
		leg.z = at.z;
	}

	private static Vector3f at(ModelPart part, BalancePose pose, int i) {
		PartPose rest = part.getInitialPose();
		return new Vector3f(rest.x() + pose.x[i], rest.y() + pose.y[i], rest.z() + pose.z[i]);
	}

	private static Quaternionf turn(BalancePose pose, int i) {
		return new Quaternionf().rotationZYX(pose.zRot[i], pose.yRot[i], pose.xRot[i]);
	}

	private static Quaternionf turn(ModelPart part) {
		return new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	private static void turn(ModelPart part, Quaternionf turn) {
		Vector3f angles = turn.getEulerAnglesZYX(new Vector3f());
		part.xRot = angles.x;
		part.yRot = angles.y;
		part.zRot = angles.z;
	}

	/** A place and turn in the standing model's space, as they are seen from a trunk turned {@code trunk} and moved {@code by}. */
	static void against(Quaternionf trunk, Vector3f by, Vector3f at, Quaternionf turn) {
		Quaternionf back = trunk.conjugate(new Quaternionf());
		back.transform(at.sub(by));
		turn.premul(back);
	}

	/** {@code part} brought {@code share} of the way to a place and turn, the short way round. */
	private static void set(ModelPart part, Vector3f at, Quaternionf turn, float share) {
		if (share <= 0.0F) {
			return;
		}
		part.x = Mth.lerp(share, part.x, at.x);
		part.y = Mth.lerp(share, part.y, at.y);
		part.z = Mth.lerp(share, part.z, at.z);
		turn(part, turn(part).slerp(turn, share));
	}

	/** Whether a scene, or another pose that wants the whole body, is on it. */
	private static boolean posedOtherwise(LivingEntityRenderState state) {
		if (POWERS) {
			MethodHandle posed = state instanceof AvatarRenderState ? PLAYER_POSED : MOB_POSED;
			if (posed == null) {
				return false;
			}
			try {
				return state instanceof AvatarRenderState avatar ? (boolean) PLAYER_POSED.invokeExact(avatar) : (boolean) MOB_POSED.invokeExact(state);
			} catch (Throwable e) {
				return false;
			}
		}
		return state instanceof AvatarRenderState avatar ? com.jaymoskitchen.pw.client.PoseTakeover.posedOtherwise(avatar)
			: com.jaymoskitchen.pw.client.PoseTakeover.mobPosedOtherwise(state);
	}

	/** Whether the arms are at something (a guard, a swing, a bow, an item in use), and not free to be thrown out. */
	private static boolean armsBusy(LivingEntityRenderState state) {
		if (state instanceof ArmedEntityRenderState armed && (armed.swingAnimation > 0.0F || busy(armed.rightArmPose) || busy(armed.leftArmPose))
			|| state instanceof HumanoidRenderState humanoid && humanoid.isUsingItem) {
			return true;
		}
		if (state instanceof IllagerRenderState illager && illager.armPose != AbstractIllager.IllagerArmPose.CROSSED
			&& illager.armPose != AbstractIllager.IllagerArmPose.NEUTRAL) {
			return true;
		}
		if (SWING != null && state.getData(SWING) != null) {
			return true;
		}
		return KitchenFreerun.enabled() && (state.getData(com.jaymoskitchen.pw.client.combat.ParryPose.KEY) != null
			|| com.jaymoskitchen.pw.client.combat.ArmedPose.on(state)
			|| Boolean.TRUE.equals(state.getData(com.jaymoskitchen.pw.client.combat.FieryCombatClient.SHOWN)));
	}

	private static boolean busy(HumanoidModel.ArmPose pose) {
		return pose != HumanoidModel.ArmPose.EMPTY && pose != HumanoidModel.ArmPose.ITEM;
	}
}
