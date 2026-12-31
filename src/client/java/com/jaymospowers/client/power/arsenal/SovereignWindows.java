package com.jaymospowers.client.power.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** Position-only panes for the same moving End sky as Arsenal's rifts. Coordinates are model pixels. */
final class SovereignWindows {
	private static final Pane CORE = new Pane(-1.75F, 2.6F, 1.75F, 6.4F, 2.06F);
	private static final Pane TORSO = new Pane(-2.35F, 2, 2.35F, 7, 2.06F);
	private static final Pane LEFT_PLATE = new Pane(2.8F, 1.5F, 4.2F, 7.5F, 3.66F, false);
	private static final Pane RIGHT_PLATE = new Pane(-4.2F, 1.5F, -2.8F, 7.5F, 3.66F, false);
	private static final Pane ARM = new Pane(-1.15F, 2, 1.15F, 9, 2.06F);
	private static final Pane LEG = new Pane(-1.4F, 1, 1.4F, 10.5F, 2.06F);
	private static final Panels VOID = new Panels(CORE);
	private static final Panels CHEST = new Panels(TORSO, LEFT_PLATE, RIGHT_PLATE);
	private static final Panels FOREARM = new Panels(ARM);
	private static final Panels SHIN = new Panels(LEG);

	private SovereignWindows() {}

	private record Pane(float x0, float y0, float x1, float y1, float z, boolean back) {
		Pane(float x0, float y0, float x1, float y1, float z) {
			this(x0, y0, x1, y1, z, true);
		}

		void draw(PoseStack.Pose pose, VertexConsumer out) {
			// The opposite faces have opposite winding. Leave the painted edges visible between them.
			face(pose, out, x0, x1, -z);
			if (back) face(pose, out, x1, x0, z);
		}

		private void face(PoseStack.Pose pose, VertexConsumer out, float a, float b, float depth) {
			out.addVertex(pose, a / 16, y0 / 16, depth / 16);
			out.addVertex(pose, a / 16, y1 / 16, depth / 16);
			out.addVertex(pose, b / 16, y1 / 16, depth / 16);
			out.addVertex(pose, b / 16, y0 / 16, depth / 16);
		}
	}

	static final class Panels implements SubmitNodeCollector.CustomGeometryRenderer {
		private final Pane[] panes;

		private Panels(Pane... panes) {
			this.panes = panes;
		}

		void submit(PoseStack pose, SubmitNodeCollector collector) {
			collector.submitCustomGeometry(pose, RenderTypes.endGateway(), this);
		}

		@Override
		public void render(PoseStack.Pose pose, VertexConsumer out) {
			for (Pane pane : panes) pane.draw(pose, out);
		}
	}

	/** Match the tapered edges in tools/arsenal_sovereign.py. Merge adjacent columns once at bake time. */
	static Panels wing(int width, int height, boolean hot) {
		var spans = new ArrayList<Pane>();
		for (int x = 1; x < width - 1; x++) {
			double t = x / (width - 1.0);
			int start = (int) Math.rint(hot ? 2 * (1 - t) : 2 * Math.sin(t * 3.14));
			int stop = height - (int) Math.rint((height - 1) * Math.max(0, (t - 0.55) / 0.45));
			if (hot && (x % 7 == 4 || x % 7 == 5) && t < 0.8) stop -= 2;
			if (stop - start <= 2) continue;
			float top = start + 1 - height * 0.5F;
			float bottom = stop - 1 - height * 0.5F;
			float left = x;
			if (!spans.isEmpty()) {
				Pane prev = spans.getLast();
				if (prev.x1 == x && prev.y0 == top && prev.y1 == bottom) left = spans.removeLast().x0;
			}
			spans.add(new Pane(left, top, x + 1, bottom, 0.56F));
		}
		return new Panels(spans.toArray(Pane[]::new));
	}

	static void chest(PoseStack pose, SubmitNodeCollector collector, boolean joined) {
		(joined ? CHEST : VOID).submit(pose, collector);
	}

	static void limbs(PlayerModel model, PoseStack pose, SubmitNodeCollector collector) {
		limb(model.leftArm, 1, pose, collector);
		limb(model.rightArm, -1, pose, collector);
		limb(model.leftLeg, 0, pose, collector);
		limb(model.rightLeg, 0, pose, collector);
	}

	private static void limb(ModelPart bone, int side, PoseStack pose, SubmitNodeCollector collector) {
		if (!bone.visible || bone.skipDraw) return;
		pose.pushPose();
		// Layer submission precedes the deferred model's RiftstriderLayer.shape pass.
		if (side != 0) pose.translate(-side * RiftstriderLayer.ARM_INSET / 16, 0, 0);
		bone.translateAndRotate(pose);
		pose.scale(RiftstriderLayer.WIDTH, side == 0 ? 1 : RiftstriderLayer.ARM_LENGTH, RiftstriderLayer.DEPTH);
		if (side != 0) pose.translate(side * 0.5F / 16, 0, 0);
		(side == 0 ? SHIN : FOREARM).submit(pose, collector);
		pose.popPose();
	}
}
