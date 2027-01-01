package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.web.model.SymbioteBbModel;
import com.jaymospowers.client.wings.WingRig;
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

import java.util.Map;
import java.util.WeakHashMap;

/** Black Reef film rig. The throne bearer alone wears it, including during the low-health rally. */
final class Xanu {
	private static final Identifier MODEL = JaymosPowers.id("symbiote_models/xanu.bbmodel");
	private static final Identifier SKIN = JaymosPowers.id("textures/entity/symbiote_models/xanu.png");
	private static final Identifier GLOW = JaymosPowers.id("textures/entity/symbiote_models/xanu_emissive.png");
	private static final RenderStateDataKey<Float> OPEN = RenderStateDataKey.create(() -> "jaymospowers:xanu_wings");
	// Match the film's 1.75 scale inside the already enlarged host.
	private static final float SCALE = 1.75F / 2.2F;

	/** A sweeping dragon's wing about 26 blocks across in flight, in his own model's pixels. */
	private static final double SIZE = 1.02;
	private static final WingRig.Shape WING = new WingRig.Shape(new Vec3(0.0, -27.0, 3.6), new Vec3(3.0, -27.0, 3.8), new Vec3(2.9, -16.5, 3.1),
		31.0 * SIZE, 38.0 * SIZE, new double[] {63.0 * SIZE, 71.0 * SIZE, 76.0 * SIZE, 71.0 * SIZE, 58.0 * SIZE},
		new double[] {-12.0, -36.0, -60.0, -84.0, -108.0}, new double[] {10.0, 14.0, 16.0, 14.0, 8.0}, new double[] {38.0, 14.0, 30.0, 7.0},
		18.0, 0.1, 0.24, 1.15, 0.0);
	/** Inside his back, where they grow from. */
	private static final Vec3 ROOT = new Vec3(0.0, -23.5, 0.4);

	private Xanu() {}

	/** How far his wings are out, per Xanu in sight. */
	private static final class Spread {
		float last;
		float open;
	}

	private static final Map<LivingEntity, Spread> SPREADS = new WeakHashMap<>();

	static boolean extract(LivingEntity entity, AvatarRenderState body) {
		Boolean winged = entity.getAttached(ReefKing.WINGED);
		if (winged == null) {
			body.setData(OPEN, null);
			SPREADS.remove(entity);
			return false;
		}
		Spread spread = SPREADS.computeIfAbsent(entity, ignored -> new Spread());
		float passed = Mth.clamp(body.ageInTicks - spread.last, 0.0F, 10.0F);
		spread.last = body.ageInTicks;
		spread.open = Mth.clamp(spread.open + (winged ? passed / 16.0F : -passed / 12.0F), 0.0F, 1.0F);
		body.setData(OPEN, spread.open);
		return true;
	}

	static boolean submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState body) {
		Float t = body.getData(OPEN);
		if (t == null) return false;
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
		if (t > 0.01F) {
			float open = t * t * (3.0F - 2.0F * t);
			wings(pose, out, light, open, body.ageInTicks * 0.145F, low);
		}
		return true;
	}

	/** They are made of his symbiote, so they grow out of his back and sink into it again whole. */
	private static void wings(PoseStack pose, SubmitNodeCollector out, int light, float open, float phase, boolean low) {
		pose.pushPose();
		pose.translate(0.0F, 1.5F, 0.0F);
		pose.scale(SCALE, SCALE, SCALE);
		double power = low ? 0.0 : open;
		WingRig.Joints[] pair = new WingRig.Joints[2];
		WingRig.Sheet[] skins = new WingRig.Sheet[2];
		for (int i = 0; i < 2; i++) {
			pair[i] = WingRig.fly(WING, i == 0 ? 1.0 : -1.0, power, phase, 0.0);
			if (open < 1.0F) pair[i] = pair[i].map(p -> WingRig.through(p, ROOT, open));
			skins[i] = WingRig.stretch(WING, pair[i], power, phase, open, !low);
		}
		out.submitCustomGeometry(pose, RenderTypes.entityCutout(WebTubes.TEXTURE), (stack, buf) -> {
			for (WingRig.Joints wing : pair) {
				bones(buf, stack, wing, open, light);
			}
		});
		out.submitCustomGeometry(pose, RenderTypes.entityCutout(WebSymbioteWingsLayer.TEXTURE), (stack, buf) -> {
			for (WingRig.Sheet skin : skins) {
				membrane(buf, stack, skin, LightCoordsUtil.FULL_BRIGHT);
			}
		});
		pose.popPose();
	}

	/** Black bones, red along the far half of each finger, with the claws in their sheen. */
	private static void bones(VertexConsumer buf, PoseStack.Pose pose, WingRig.Joints wing, float open, int light) {
		WingRig.bones(wing, WING.thick() * open, 1.0, (from, to, a, b, kind, finger, joint) ->
			WebTubes.cord(buf, pose, from.scale(1.0 / 16.0), to.scale(1.0 / 16.0), a / 16.0, b / 16.0,
				kind == WingRig.Bone.CLAW ? WebTubes.SHEEN : kind == WingRig.Bone.FINGER && joint >= 3 ? WebTubes.RED : WebTubes.BLACK, light));
		// A spike over each shoulder, and a second claw at the wrist.
		double side = Math.signum(wing.shoulder().x);
		spike(buf, pose, wing.shoulder(), new Vec3(0.45 * side, -0.9, 0.35), 7.0 * open, 1.6 * open, light);
		spike(buf, pose, wing.wrist(), new Vec3(0.65 * side, -0.82, 0.3), 10.5 * open, 1.5 * open, light);
	}

	private static void spike(VertexConsumer buf, PoseStack.Pose pose, Vec3 at, Vec3 dir, double length, double radius, int light) {
		if (length < 0.25 || radius < 0.05) return;
		WebTubes.cord(buf, pose, at.scale(1.0 / 16.0), at.add(dir.normalize().scale(length)).scale(1.0 / 16.0), radius / 16.0, 0.0, WebTubes.SHEEN, light);
	}

	/** Each corner keeps the spot on the painted wing that it covers when the wing is held out still, so the painting moves with the skin. */
	private static void membrane(VertexConsumer buf, PoseStack.Pose pose, WingRig.Sheet skin, int light) {
		Vec3[][][] still = skin.points()[0][0].length == STILL.points()[0][0].length ? STILL.points() : STILL_LOW.points();
		for (int i = 0; i < still.length; i++) {
			Vec3[][] at = skin.points()[i], n = skin.normals()[i], on = still[i];
			for (int a = 0; a < at.length - 1; a++) {
				for (int c = 0; c < at[a].length - 1; c++) {
					int[] rows = {a, a + 1, a + 1, a}, columns = {c, c, c + 1, c + 1};
					for (int k = 0; k < 4; k++) vert(buf, pose, at[rows[k]][columns[k]], on[rows[k]][columns[k]], n[rows[k]][columns[k]], light);
					for (int k = 3; k >= 0; k--) vert(buf, pose, at[rows[k]][columns[k]], on[rows[k]][columns[k]], n[rows[k]][columns[k]].reverse(), light);
				}
			}
		}
	}

	private static final WingRig.Sheet STILL = WingRig.stretch(WING, WingRig.fly(WING, 1.0, 0.0, 0.0, 0.0), 0.0, 0.0, 1.0, true);
	private static final WingRig.Sheet STILL_LOW = WingRig.stretch(WING, WingRig.fly(WING, 1.0, 0.0, 0.0, 0.0), 0.0, 0.0, 1.0, false);

	private static void vert(VertexConsumer buf, PoseStack.Pose pose, Vec3 p, Vec3 on, Vec3 n, int light) {
		float u = Mth.clamp((float) on.x / 122.0F, 0.02F, 0.98F);
		float v = Mth.clamp(((float) on.y + 76.0F) / 140.0F, 0.02F, 0.98F);
		WebTubes.vertex(buf, pose, p.scale(1.0 / 16.0), u, v, n, light);
	}
}
