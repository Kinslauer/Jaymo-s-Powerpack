package com.jaymospowers.client.fight;

import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.gear.Greatsword;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Draws a greatsword fighter with Cleave's clips (DH1120's Cleave, MIT: its GreatswordPlayerRenderer): the clip's pose read
 * onto the render state ({@link #extract}), laid over the body after it animates ({@link #applyModel}: torso, head, legs,
 * both arms on the hilt, through {@link BodyRig}), and the blade drawn where the rig puts the grip ({@link #submitItem}).
 * Your own body in first person is the same body, so you see the stroke as everyone else does.
 */
public final class SwingPose {
	/** The 32-pixel blade runs corner to corner; its grip is 11.5 pixels below and left of the middle. */
	private static final float GRIP_TO_CENTER = 11.5F * Mth.SQRT_OF_TWO;
	private static final Quaternionf ALIGN_TEXTURE = new Quaternionf().rotationX(-Mth.HALF_PI).rotateZ(Mth.PI / 4);

	/** How much higher (degrees) and further out (pixels) your own hands are drawn in first person. */
	private static final float VIEW_LIFT = 7.0F, VIEW_REACH = 1.0F;

	public static final RenderStateDataKey<Posed> KEY = RenderStateDataKey.create(() -> "jaymospowers:swing_pose");

	/** One frame's pose, and (once laid) the rig that placed the hands. */
	public static final class Posed {
		final float[] pose;
		final int hand;
		final boolean slim;
		final float headYaw, headPitch;
		final BodyRig rig = new BodyRig();
		final ItemStackRenderState blade = new ItemStackRenderState();
		boolean ready;

		Posed(float[] pose, int hand, boolean slim, float headYaw, float headPitch) {
			this.pose = pose;
			this.hand = hand;
			this.slim = slim;
			this.headYaw = headYaw;
			this.headPitch = headPitch;
		}
	}

	private SwingPose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		state.setData(KEY, null);
		if (!(entity instanceof Player player) || state.ageInTicks == 0 || state.isVisuallySwimming || state.isFallFlying || state.isAutoSpinAttack
			|| state.pose != Pose.STANDING && state.pose != Pose.CROUCHING || !SwingAnim.animates(player)) {
			return;
		}
		SwingAnim anim = SwingAnim.of(player);
		if (anim == null) {
			return;
		}
		float[] pose = anim.sample(player.tickCount + partialTicks, state.walkAnimationPos);
		if (pose == null) {
			return;
		}
		pose = pose.clone();
		if (player == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			// your own hands carried a little higher, so the blade's path crosses the view
			pose[BodyClips.REACH_LIFT] += VIEW_LIFT;
			pose[BodyClips.REACH] += VIEW_REACH;
		}
		int hand = state.mainArm == HumanoidArm.RIGHT ? 1 : -1;
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Posed posed = new Posed(pose, hand, slim, state.yRot, state.xRot);
		ItemStack stack = player.getMainHandItem();
		Minecraft.getInstance().getItemModelResolver().updateForLiving(posed.blade, stack, ItemDisplayContext.NONE, player);
		state.setData(KEY, posed);
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Posed posed = state.getData(KEY);
		if (posed == null) {
			return;
		}
		BodyRig rig = posed.rig;
		read(h.head, rig.head);
		read(h.body, rig.body);
		read(h.rightArm, rig.rightArm);
		read(h.leftArm, rig.leftArm);
		read(h.rightLeg, rig.rightLeg);
		read(h.leftLeg, rig.leftLeg);
		rig.apply(posed.pose, posed.hand, posed.headYaw, posed.headPitch, state.walkAnimationSpeed, !state.isPassenger && state.pose != Pose.FALL_FLYING,
			state.isCrouching, state.isPassenger, posed.slim);
		write(rig.head, h.head);
		write(rig.body, h.body);
		write(rig.rightArm, h.rightArm);
		write(rig.leftArm, h.leftArm);
		write(rig.rightLeg, h.rightLeg);
		write(rig.leftLeg, h.leftLeg);
		// (the hat, jacket, sleeves and trousers hang off these parts and follow them)
		posed.ready = true;
	}

	private static void read(ModelPart part, BodyRig.Part to) {
		to.set(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot);
	}

	private static void write(BodyRig.Part from, ModelPart part) {
		part.x = from.x;
		part.y = from.y;
		part.z = from.z;
		part.xRot = from.xRot;
		part.yRot = from.yRot;
		part.zRot = from.zRot;
	}

	/** The greatsword in the main hand, drawn along the rig's blade; true if drawn (the layer's own drawing skipped). */
	public static boolean submitItem(ArmedEntityRenderState renderState, ItemStack stack, HumanoidArm arm, PoseStack poses, SubmitNodeCollector collector,
		int light) {
		if (!(renderState instanceof AvatarRenderState state) || arm != state.mainArm || !Greatsword.is(stack)) {
			return false;
		}
		Posed posed = state.getData(KEY);
		if (posed == null || !posed.ready || posed.blade.isEmpty()) {
			return false;
		}
		BodyRig rig = posed.rig;
		poses.pushPose();
		poses.translate(rig.grip.x / 16.0F, rig.grip.y / 16.0F, rig.grip.z / 16.0F);
		poses.rotate(rig.blade);
		poses.translate(0.0F, 0.0F, -GRIP_TO_CENTER / 16.0F);
		poses.rotate(ALIGN_TEXTURE);
		poses.scale(2.0F, 2.0F, 1.0F);
		posed.blade.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poses.popPose();
		return true;
	}
}
