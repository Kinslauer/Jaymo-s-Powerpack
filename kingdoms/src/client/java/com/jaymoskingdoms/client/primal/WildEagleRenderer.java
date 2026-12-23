package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.primal.WildEagle;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** The harpy and the Philippine eagle in Primal's coats, and their chicks. */
final class WildEagleRenderer extends CreatureRenderer<WildEagle, WildEagleModel> {
	static final ModelLayerLocation GROWN = new ModelLayerLocation(JaymosKingdoms.id("primal_eagle"), "main"),
		YOUNG = new ModelLayerLocation(JaymosKingdoms.id("primal_eagle_young"), "main");
	private static final float SHADOW = 0.5F, YOUNG_SHADOW = 0.3F;
	private static final Identifier CHICK = JaymosKingdoms.id("textures/entity/primal/eagle/chick.png");

	private final WildEagleModel grown, young;

	WildEagleRenderer(EntityRendererProvider.Context context) {
		super(context, new WildEagleModel(context.bakeLayer(GROWN), false), SHADOW);
		this.grown = this.model;
		this.young = new WildEagleModel(context.bakeLayer(YOUNG), true);
	}

	@Override
	public void submit(CreatureRenderState<WildEagle> state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = state.isBaby ? this.young : this.grown;
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	protected Identifier texture(WildEagle eagle) {
		return eagle.isBaby() ? CHICK : JaymosKingdoms.id("textures/entity/primal/eagle/" + eagle.breed.coat + ".png");
	}

	@Override
	protected float getShadowRadius(CreatureRenderState<WildEagle> state) {
		return super.getShadowRadius(state) * (state.isBaby ? YOUNG_SHADOW : 1.0F);
	}
}
