package com.jaymospowers.client.power.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** The same moving End sky as Arsenal's rifts, in a window on Void's chest and over the whole of Convergence's body. Coordinates are model pixels. */
final class SovereignWindows {
	/** How far the sky stands off the skin. */
	private static final float OFF = 0.08F;
	private static final SubmitNodeCollector.CustomGeometryRenderer CORE = (pose, out) -> {
		sheet(pose, out, 2, -2.06F, -1.75F, 2.6F, 1.75F, 6.4F, false);
		sheet(pose, out, 2, 2.06F, -1.75F, 2.6F, 1.75F, 6.4F, true);
	};
	// The row of the eyes is left to the skin.
	private static final SubmitNodeCollector.CustomGeometryRenderer HEAD = (pose, out) -> {
		float far = 4 + OFF;
		sheet(pose, out, 2, -far, -far, -8 - OFF, far, -4, false);
		sheet(pose, out, 2, -far, -far, -3, far, OFF, false);
		sheet(pose, out, 2, far, -far, -8 - OFF, far, OFF, true);
		sides(pose, out, -4, -8, -4, 4, 0, 4, OFF, OFF, OFF);
	};
	private static final SubmitNodeCollector.CustomGeometryRenderer TORSO = box(-4, 0, -2, 4, 12, 2, OFF, OFF, OFF);
	private static final SubmitNodeCollector.CustomGeometryRenderer LEFT_ARM = limb(-1, -2, 3, 10, RiftstriderLayer.ARM_LENGTH);
	private static final SubmitNodeCollector.CustomGeometryRenderer RIGHT_ARM = limb(-3, -2, 1, 10, RiftstriderLayer.ARM_LENGTH);
	private static final SubmitNodeCollector.CustomGeometryRenderer LEG = limb(-2, 0, 2, 12, 1);

	private SovereignWindows() {}

	static void chest(PoseStack pose, SubmitNodeCollector collector) {
		collector.submitCustomGeometry(pose, RenderTypes.endGateway(), CORE);
	}

	static void body(PlayerModel model, PoseStack pose, SubmitNodeCollector collector) {
		part(model.head, HEAD, 0, 0, pose, collector);
		part(model.body, TORSO, 0, 0, pose, collector);
		part(model.leftArm, LEFT_ARM, 1, RiftstriderLayer.ARM_LENGTH, pose, collector);
		part(model.rightArm, RIGHT_ARM, -1, RiftstriderLayer.ARM_LENGTH, pose, collector);
		part(model.leftLeg, LEG, 0, 1, pose, collector);
		part(model.rightLeg, LEG, 0, 1, pose, collector);
	}

	/** Length is how long a limb is drawn, 0 for what isn't one. */
	private static void part(ModelPart bone, SubmitNodeCollector.CustomGeometryRenderer sky, int side, float length, PoseStack pose, SubmitNodeCollector collector) {
		if (!bone.visible || bone.skipDraw) return;
		pose.pushPose();
		// Layer submission precedes the deferred model's RiftstriderLayer.shape pass.
		pose.translate(-side * RiftstriderLayer.ARM_INSET / 16, 0, 0);
		bone.translateAndRotate(pose);
		if (length > 0) pose.scale(RiftstriderLayer.WIDTH, length, RiftstriderLayer.DEPTH);
		collector.submitCustomGeometry(pose, RenderTypes.endGateway(), sky);
		pose.popPose();
	}

	private static SubmitNodeCollector.CustomGeometryRenderer limb(float x0, float y0, float x1, float y1, float length) {
		return box(x0, y0, -2, x1, y1, 2, OFF / RiftstriderLayer.WIDTH, OFF / length, OFF / RiftstriderLayer.DEPTH);
	}

	private static SubmitNodeCollector.CustomGeometryRenderer box(float x0, float y0, float z0, float x1, float y1, float z1, float ox, float oy, float oz) {
		return (pose, out) -> {
			sheet(pose, out, 2, z0 - oz, x0 - ox, y0 - oy, x1 + ox, y1 + oy, false);
			sheet(pose, out, 2, z1 + oz, x0 - ox, y0 - oy, x1 + ox, y1 + oy, true);
			sides(pose, out, x0, y0, z0, x1, y1, z1, ox, oy, oz);
		};
	}

	private static void sides(PoseStack.Pose pose, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1, float ox, float oy, float oz) {
		sheet(pose, out, 0, x0 - ox, y0 - oy, z0 - oz, y1 + oy, z1 + oz, false);
		sheet(pose, out, 0, x1 + ox, y0 - oy, z0 - oz, y1 + oy, z1 + oz, true);
		sheet(pose, out, 1, y0 - oy, z0 - oz, x0 - ox, z1 + oz, x1 + ox, false);
		sheet(pose, out, 1, y1 + oy, z0 - oz, x0 - ox, z1 + oz, x1 + ox, true);
	}

	/** One face square to an axis (0 x, 1 y, 2 z) at a depth along it, spanning the next two axes in turn from (a0, b0) to (a1, b1), seen from its far side or its near one. */
	private static void sheet(PoseStack.Pose pose, VertexConsumer out, int axis, float at, float a0, float b0, float a1, float b1, boolean far) {
		corner(pose, out, axis, at, a0, b0);
		corner(pose, out, axis, at, far ? a1 : a0, far ? b0 : b1);
		corner(pose, out, axis, at, a1, b1);
		corner(pose, out, axis, at, far ? a0 : a1, far ? b1 : b0);
	}

	private static void corner(PoseStack.Pose pose, VertexConsumer out, int axis, float at, float a, float b) {
		float x = axis == 0 ? at : axis == 1 ? b : a, y = axis == 1 ? at : axis == 2 ? b : a, z = axis == 2 ? at : axis == 0 ? b : a;
		out.addVertex(pose, x / 16, y / 16, z / 16);
	}
}
