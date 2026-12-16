package com.jaymoskingdoms.client;

import com.jaymoskingdoms.GolemLivery;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.animal.golem.IronGolemModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.IronGolemRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.IronGolemRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

public final class GolemLiveryLayer extends RenderLayer<IronGolemRenderState, IronGolemModel> {
	private static final RenderStateDataKey<Identifier> CLOTH = RenderStateDataKey.create(() -> "jaymoskingdoms:golem_livery");

	private GolemLiveryLayer(IronGolemRenderer renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof IronGolemRenderer iron) {
				helper.register(new GolemLiveryLayer(iron));
			}
		});
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (state instanceof IronGolemRenderState) {
			state.setData(CLOTH, entity.getAttached(GolemLivery.CLOTH));
		}
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, IronGolemRenderState state, float yaw, float pitch) {
		Identifier cloth = state.getData(CLOTH);
		if (cloth != null && !state.isInvisible) {
			renderColoredCutoutModel(getParentModel(), cloth, pose, collector, light, state, -1, 0);
		}
	}
}
