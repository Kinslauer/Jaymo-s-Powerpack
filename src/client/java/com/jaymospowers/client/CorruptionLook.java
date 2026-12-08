package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Powers;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Andy's pick D3 (q58, 2026-12-03, after inFAMOUS): corruption shows on the body. A power's corruption meter
 * ({@link Fate#corruption}) is drawn over any skin in the same stages as the meter, as skin-shaped overlays clear but for
 * the veins ({@code textures/entity/corruption/}, drawn by {@code tools/gen_corruption_veins.py}):
 * <ul>
 * <li>a quarter: shadows under the eyes;</li>
 * <li>a half: veins up the hands and forearms;</li>
 * <li>three quarters: up the whole arms, over the shoulders and up the neck;</li>
 * <li>corrupted: across the face and down the chest, and the eyes go dark.</li>
 * </ul>
 * A purified power goes bright for good: the eyes and a few fine lines up the forearms, lit, in the power's colour, a
 * slow breath of light. A suit or costume over the body hides it ({@link BodyCover}). Everyone's client draws everyone's.
 */
public final class CorruptionLook extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final Identifier[] VEINS = {
		JaymosPowers.id("textures/entity/corruption/veins_1.png"), JaymosPowers.id("textures/entity/corruption/veins_2.png"),
		JaymosPowers.id("textures/entity/corruption/veins_3.png"), JaymosPowers.id("textures/entity/corruption/veins_4.png")};
	private static final Identifier BRIGHT = JaymosPowers.id("textures/entity/corruption/bright.png");
	/** How strongly each stage's veins show (0-255): faint at first, near solid once corrupted. */
	static final int[] ALPHA = {0x70, 0xB0, 0xD0, 0xF0};

	CorruptionLook(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new CorruptionLook(avatar));
			}
		});
	}

	/** The stage shown for {@code player}: 0 none, 1 to 4 (4 corrupted); -1 purified (bright). */
	public static int stage(Player player) {
		if (Powers.of(player) == null) {
			return 0;
		}
		Fate.State fate = Fate.state(player);
		if (fate.purified()) {
			return -1;
		}
		if (fate.corrupted()) {
			return 4;
		}
		return Mth.clamp(fate.corruption() * 4 / Fate.MAX_CORRUPTION, 0, 3);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Minecraft minecraft = Minecraft.getInstance();
		if (state.isInvisible || minecraft.level == null || !(minecraft.level.getEntity(state.id) instanceof Player player)
			|| BodyCover.body(state) && BodyCover.face(state)) {
			return;
		}
		int stage = stage(player);
		if (stage > 0) {
			collector.order(1).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(VEINS[stage - 1]), lightCoords,
				OverlayTexture.NO_OVERLAY, ALPHA[stage - 1] << 24 | 0xFFFFFF, null, EntityRenderState.NO_OUTLINE);
		} else if (stage < 0) {
			Power power = Powers.of(player);
			int colour = power == null ? 0xFFFFFF : power.color() & 0xFFFFFF;
			float breath = 0.75F + 0.25F * Mth.sin(state.ageInTicks * 0.06F);
			int alpha = Math.round(0xC0 * breath);
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.eyes(BRIGHT), lightCoords,
				OverlayTexture.NO_OVERLAY, alpha << 24 | colour, null, EntityRenderState.NO_OUTLINE);
		}
	}
}
