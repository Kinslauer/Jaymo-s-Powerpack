package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WrothSoul;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * What the Wroth has made of somebody born there ({@link WrothSoul}), over their own skin: soot round the eyes and up the hands,
 * red cracks down the face and arms, and eyes like coals, the cracks and eyes glowing ({@code tools/gen_wroth_look.py}; the eyes
 * are found on each skin as a vampire's are). The life story shows your own character so while its page points at the Wroth
 * ({@link #preview}): the evil one of you.
 */
public final class WrothLook extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Set while the life story draws you as the Wroth's. */
	static boolean preview;

	public static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:wroth_soul");
	private static final Identifier SOOT = JaymosKingdoms.id("textures/entity/wroth/soot.png"), CRACKS = JaymosKingdoms.id("textures/entity/wroth/cracks.png");
	/** The coals of the eyes (opaque ARGB). */
	private static final int EYE_GLOW = 0xFFFF3A1E;
	private static final Map<Identifier, Identifier> EYES_BY_SKIN = new HashMap<>();

	private WrothLook(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new WrothLook(avatar));
			}
		});
	}

	/** From the living renderer's extractRenderState: marks one of the Wroth's. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, entity instanceof Player player && (WrothSoul.is(player) || preview && StoryFigure.drawingYou(entity)) ? Boolean.TRUE : null);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		if (state.getData(KEY) == null || state.isInvisible || PowersCover.face(state)) {
			return;
		}
		PlayerModel model = VampireLooks.glowBody(this.getParentModel());
		collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(SOOT), lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		collector.order(2).submitModel(model, state, poseStack, RenderTypes.eyes(CRACKS), lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		Identifier eyes = VampireLooks.faceEyes(state, this.getParentModel(), EYE_GLOW,
			() -> VampireLooks.glowingEyes(state.skin.body().texturePath(), EYE_GLOW, EmberLook.EYES, "wroth_eyes/", EYES_BY_SKIN));
		collector.order(2).submitModel(model, state, poseStack, RenderTypes.eyes(eyes), lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
	}
}
