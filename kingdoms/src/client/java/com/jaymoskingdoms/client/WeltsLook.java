package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Hearings;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/**
 * A flogged back (Andy's pick h8, 2026-12-17): welts drawn over the skin until they heal ({@link Hearings#WELTS}, the game
 * time they heal by, synced to everyone). Raw red stripes across the back, fading to pink in the last part of the healing.
 * A skin-shaped overlay ({@code textures/entity/welts.png}, from {@code kingdoms/tools/gen_welts.py}); on an MCA body it
 * goes on MCA's skin body as heritage and mutation looks do ({@link McaLookModels}). Covered by a chestplate as any skin is.
 */
public final class WeltsLook {
	/** The last share of the healing, when they fade (ticks). */
	static final long FADE = 20L * 60 * 3;

	/** On a render state: how raw the welts are (0..255 alpha), or null for none. */
	static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:welts");
	static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/welts.png");

	private WeltsLook() {
	}

	/** From the living renderer's extractRenderState: welts, from the synced healing time. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Long heal = entity.getAttached(Hearings.WELTS);
		long left = heal == null ? 0L : heal - entity.level().getGameTime();
		state.setData(KEY, left <= 0L ? null : (int) (90 + 165 * Math.min(1.0, left / (double) FADE)));
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> create(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		@SuppressWarnings("unchecked")
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Integer alpha = state.getData(KEY);
			if (alpha == null || state.isInvisible) {
				return;
			}
			HumanoidModel<S> model = this.getParentModel();
			if (McaCompat.LOADED) {
				HumanoidModel<?> m = model instanceof PlayerModel player ? McaLookModels.playerMarks(player) : McaLookModels.marks(model);
				if (m != null) {
					model = (HumanoidModel<S>)m;
				}
			}
			collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY,
				alpha << 24 | 0xFFFFFF, null, state.outlineColor);
		}
	}
}
