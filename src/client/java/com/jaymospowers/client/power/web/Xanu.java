package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.web.model.SymbioteBbModel;
import com.jaymospowers.power.web.ReefKing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Black Reef film rig. The throne bearer alone wears it, including during the low-health rally. */
final class Xanu {
	private static final Identifier MODEL = JaymosPowers.id("symbiote_models/xanu.bbmodel");
	private static final Identifier SKIN = JaymosPowers.id("textures/entity/symbiote_models/xanu.png");
	private static final Identifier GLOW = JaymosPowers.id("textures/entity/symbiote_models/xanu_emissive.png");
	private static final RenderStateDataKey<Float> RALLY = RenderStateDataKey.create(() -> "jaymospowers:xanu_rally");
	// Match the film's 1.75 scale inside the already enlarged host.
	private static final float SCALE = 1.75F / 2.2F;
	private static final Vec3[] OPEN = {new Vec3(3, 3, 2.5), new Vec3(18, -12, 6), new Vec3(36, -26, 9),
		new Vec3(58, -8, 14), new Vec3(50, 14, 16), new Vec3(36, 32, 16), new Vec3(20, 40, 14), new Vec3(3, 26, 4)};

	private Xanu() {}

	/** This one is drawn as Xanu, not in a strain's own body. */
	static boolean is(LivingEntity entity) {
		return entity.getAttached(ReefKing.WINGED) != null;
	}

	static boolean extract(LivingEntity entity, AvatarRenderState body) {
		Boolean spread = entity.getAttached(ReefKing.WINGED);
		Float start = body.getData(RALLY);
		if (spread == null) {
			body.setData(RALLY, null);
			return false;
		}
		if (!spread) body.setData(RALLY, Float.POSITIVE_INFINITY);
		else if (start == null || !Float.isFinite(start)) body.setData(RALLY, body.ageInTicks);
		return true;
	}

	static boolean submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState body) {
		Float start = body.getData(RALLY);
		if (start == null) return false;
		SymbioteBbModel model = SymbioteBbModel.load(MODEL);
		if (model == null) return false;
		boolean walk = body.walkAnimationSpeed > 0.04F;
		boolean attack = body.swingAnimation > 0;
		var anim = model.findAnimation(attack ? "attack" : walk ? "walk" : "idle");
		double time = attack ? body.swingAnimation : walk ? body.walkAnimationPos * 0.127 : body.ageInTicks / 20.0;
		model.submitAnimated(pose, out.order(1), RenderTypes.entityCutout(SKIN), light, anim, time, body.yRot, body.xRot, SCALE, false);
		boolean low = LowEndMode.on();
		if (!low) model.submitAnimated(pose, out.order(2), RenderTypes.eyes(GLOW), LightCoordsUtil.FULL_BRIGHT,
			anim, time, body.yRot, body.xRot, SCALE * 1.001F, false);
		float t = Mth.clamp((body.ageInTicks - start) / 16, 0, 1);
		if (t > 0) wings(pose, out, light, t * t * (3 - 2 * t), low ? 0 : 0.14F * Mth.sin(body.ageInTicks * 0.17F));
		return true;
	}

	private static void wings(PoseStack pose, SubmitNodeCollector out, int light, float open, float angle) {
		pose.pushPose();
		pose.translate(0, 1.5F, 0);
		pose.scale(SCALE, SCALE, SCALE);
		double c = Math.cos(angle), s = Math.sin(angle);
		// The film's four ribs spread to 2.3 times their resting reach in the reveal.
		for (int side = -1; side <= 1; side += 2) {
			Vec3[] w = new Vec3[OPEN.length];
			for (int i = 0; i < w.length; i++) {
				Vec3 p = OPEN[i];
				double x = (p.x - 3) * 2.3 * open, y = (p.y - 3) * 2.3 * open;
				w[i] = new Vec3(side * (3 + x * c + y * s) * 0.92, -29.5 + (3 + y * c - x * s) * 0.92,
					2.6 + (p.z + 6 * Math.abs(x) / 58) * 0.9).scale(1.0 / 16);
			}
			out.submitCustomGeometry(pose, RenderTypes.entityCutout(WebTubes.TEXTURE), (stack, buf) -> {
				WebTubes.cord(buf, stack, w[0], w[1], .13 * open, .11 * open, WebTubes.BLACK, light);
				WebTubes.cord(buf, stack, w[1], w[2], .11 * open, .09 * open, WebTubes.BLACK, light);
				for (int i = 3; i <= 6; i++) WebTubes.cord(buf, stack, w[2], w[i], .075 * open, .018 * open, WebTubes.RED, light);
			});
			out.submitCustomGeometry(pose, RenderTypes.entityCutout(WebSymbioteWingsLayer.TEXTURE),
				(stack, buf) -> membrane(stack, buf, w));
		}
		pose.popPose();
	}

	private static void membrane(PoseStack.Pose pose, VertexConsumer buf, Vec3[] w) {
		for (int i = 3; i <= 7; i++) {
			Vec3 a = w[i], b = w[(i + 1) % 8], hub = i == 7 ? w[1] : w[2];
			Vec3 mid = a.lerp(b, .5).lerp(hub, i == 7 ? 0 : .15);
			panel(pose, buf, hub, a, mid, 0);
			panel(pose, buf, hub, mid, b, .5F);
		}
	}

	private static void panel(PoseStack.Pose pose, VertexConsumer buf, Vec3 hub, Vec3 a, Vec3 b, float u) {
		Vec3 n = a.subtract(hub).cross(b.subtract(hub)).normalize();
		int light = LightCoordsUtil.FULL_BRIGHT;
		WebTubes.vertex(buf, pose, hub, u, 0, n, light);
		WebTubes.vertex(buf, pose, a, u, 1, n, light);
		WebTubes.vertex(buf, pose, b, u + .5F, 1, n, light);
		WebTubes.vertex(buf, pose, hub, u + .5F, 0, n, light);
	}
}
