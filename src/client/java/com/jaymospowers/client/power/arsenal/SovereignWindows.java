package com.jaymospowers.client.power.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Position-only panes for the same moving End sky as Arsenal's rifts. Coordinates are model pixels. */
final class SovereignWindows {
	private static final Pane CORE = new Pane(-1.75F, 2.6F, 1.75F, 6.4F, 2.06F);
	private static final Pane TORSO = new Pane(-2.35F, 1, 2.35F, 3.25F, 4.06F);
	private static final Pane STERNUM = new Pane(-1.65F, 3.5F, 1.65F, 7, 3.56F);
	private static final Pane KNEE = new Pane(-1.6F, 5.25F, 1.6F, 6.75F, 3.56F, false);
	private static final Pane ARM = new Pane(-1.15F, 4.5F, 1.15F, 8.5F, 3.06F);
	private static final Pane LEG = new Pane(-1.4F, 7.2F, 1.4F, 9.8F, 3.06F);
	private static final Panels VOID = new Panels(CORE);
	private static final Panels CHEST = new Panels(TORSO, STERNUM);
	private static final Panels FOREARM = new Panels(ARM);
	private static final Panels SHIN = new Panels(LEG, KNEE);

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

	static void limbs(PlayerModel model, PoseStack pose, SubmitNodeCollector collector,
			Identifier texture, boolean endSky) {
		limb(model.leftArm, 1, pose, collector, texture, endSky);
		limb(model.rightArm, -1, pose, collector, texture, endSky);
		limb(model.leftLeg, 0, pose, collector, texture, endSky);
		limb(model.rightLeg, 0, pose, collector, texture, endSky);
	}

	private static void limb(ModelPart bone, int side, PoseStack pose, SubmitNodeCollector collector,
			Identifier texture, boolean endSky) {
		if (!bone.visible || bone.skipDraw) return;
		pose.pushPose();
		// Layer submission precedes the deferred model's RiftstriderLayer.shape pass.
		if (side != 0) pose.translate(-side * RiftstriderLayer.ARM_INSET / 16, 0, 0);
		bone.translateAndRotate(pose);
		pose.scale(RiftstriderLayer.WIDTH, side == 0 ? 1 : RiftstriderLayer.ARM_LENGTH, RiftstriderLayer.DEPTH);
		if (side < 0) pose.scale(-1, 1, 1);
		if (side != 0) pose.translate(1F / 16, 0, 0);
		SovereignModel.plate(side != 0, pose, collector, texture);
		if (side < 0) pose.scale(-1, 1, 1);
		if (endSky) (side == 0 ? SHIN : FOREARM).submit(pose, collector);
		pose.popPose();
	}
}
