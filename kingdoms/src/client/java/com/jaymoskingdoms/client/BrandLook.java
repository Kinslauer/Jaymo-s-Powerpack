package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Brands;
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
 * A convict's brand (Andy's Kingdom Come pick w5): a seared mark on the right cheek of one a realm's court branded
 * ({@link Brands#BRANDED}, synced to everyone), for good. A skin-shaped overlay ({@code textures/entity/crime_brand.png},
 * from {@code kingdoms/tools/gen_crime_brand.py}); on an MCA body it goes on MCA's skin body as the welts do
 * ({@link McaLookModels}). A helmet or a mask over the face hides it, as it hides the skin.
 */
public final class BrandLook {
	/** On a render state: branded, or null. */
	static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:crime_brand");
	static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/crime_brand.png");

	private BrandLook() {
	}

	/** From the living renderer's extractRenderState: whether they wear a brand. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, Brands.branded(entity) ? Boolean.TRUE : null);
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
			if (state.getData(KEY) == null || state.isInvisible) {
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
				0xFFFFFFFF, null, state.outlineColor);
		}
	}
}
