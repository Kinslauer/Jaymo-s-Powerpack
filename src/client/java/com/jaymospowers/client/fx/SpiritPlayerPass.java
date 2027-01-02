package com.jaymospowers.client.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The player's own articulated model drawn as dark crystal ({@link Crystal}) for the Darktide Mirror Shade
 * ({@code av-model-spirit}; a user walking as their own shade wears {@code DarktideEyes}' shell). Wind's Spirit Projection is the ghost of {@code PlayerGhostRenderer}, in ice-blue crystal.
 */
public final class SpiritPlayerPass {
	/** The shades' crystal: how far its edges go to white (dark plates, edges of the same blue lit), and how solid its plates are. */
	static final float SHADE_EDGE_PALE = 0.4F, SHADE_FILL = 0.8F;
	public static final int SPIRIT_LIGHT = 0xF000F0, SHADE_LIGHT = 0x500050;

	private SpiritPlayerPass() {
	}

	/**
	 * Submits a copy of {@code owner}'s own player model at world position {@code at}, turned to {@code yaw}, cut in crystal
	 * ({@link Crystal}; Andy, 2026-12-17: the Darktide shades take the spirits' crystal in their own dark colours): plates of
	 * {@code rgb}, edges a paler {@code rgb}, {@code alpha} (0..1) how solid and bright, and an optional extra {@code scaleMul}.
	 * {@code light} is no longer used: the crystal is its own light.
	 */
	public static void render(SubmitNodeCollector collector, PoseStack poseStack, Vec3 camera,
		AvatarRenderState state, AvatarRenderer<?> renderer, Vec3 at, float yaw, float scaleMul, int rgb, float alpha, int light) {
		float a = Mth.clamp(alpha, 0.0F, 1.0F);
		if (a <= 0.01F) {
			return;
		}
		float s = state.scale * scaleMul;
		poseStack.pushPose();
		poseStack.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
		poseStack.scale(s, s, s);
		poseStack.rotateDegrees(Axis.YP, 180.0F - yaw);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.scale(0.9375F, 0.9375F, 0.9375F);
		poseStack.translate(0.0F, -1.501F, 0.0F);
		PlayerModel model = renderer.getModel();
		model.setupAnim(state);
		// the body alone: the skin's outer layer would double every plate
		ModelPart[] outer = outer(model);
		boolean[] shown = new boolean[outer.length];
		for (int i = 0; i < outer.length; i++) {
			shown[i] = outer[i].visible;
			outer[i].visible = false;
		}
		int body = 0xFF000000 | rgb;
		Crystal.submit(collector, poseStack, model.root(), 0, Crystal.Cut.of(state.id * 31L), body, Crystal.edgeOf(body, SHADE_EDGE_PALE),
			a * SHADE_FILL, a, null, null);
		for (int i = 0; i < outer.length; i++) {
			outer[i].visible = shown[i];
		}
		poseStack.popPose();
	}

	/** A player model's outer layer: hat, jacket, sleeves and trousers. */
	private static ModelPart[] outer(PlayerModel m) {
		return new ModelPart[] {m.hat, m.jacket, m.leftSleeve, m.rightSleeve, m.leftPants, m.rightPants};
	}
}
