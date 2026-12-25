package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.primal.BreedDeer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** The four deer in Primal's coats: a fawn has a shape and coat of its own; they shiver through a thunderstorm. */
final class BreedDeerRenderer extends CreatureRenderer<BreedDeer, BreedDeerModel> {
	static final ModelLayerLocation GROWN = new ModelLayerLocation(JaymosKingdoms.id("primal_deer"), "main"),
		YOUNG = new ModelLayerLocation(JaymosKingdoms.id("primal_deer_young"), "main");
	private static final float SHADOW = 0.65F, YOUNG_SHADOW = 0.25F;

	private final BreedDeerModel grown, young;

	BreedDeerRenderer(EntityRendererProvider.Context context) {
		super(context, new BreedDeerModel(context.bakeLayer(GROWN), false), SHADOW);
		this.grown = this.model;
		this.young = new BreedDeerModel(context.bakeLayer(YOUNG), true);
	}

	@Override
	public void submit(CreatureRenderState<BreedDeer> state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = state.isBaby ? this.young : this.grown;
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	protected Identifier texture(BreedDeer deer) {
		return JaymosKingdoms.id("textures/entity/primal/deer/" + deer.breed.coat + (deer.isBaby() ? "_young.png" : ".png"));
	}

	@Override
	protected float getShadowRadius(CreatureRenderState<BreedDeer> state) {
		return super.getShadowRadius(state) * (state.isBaby ? YOUNG_SHADOW : 1.0F);
	}

	@Override
	protected boolean isShaking(CreatureRenderState<BreedDeer> state) {
		return super.isShaking(state) || state.entity != null && state.entity.level().isThundering();
	}
}
