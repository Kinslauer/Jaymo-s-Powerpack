package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.primal.Cassowary;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** The cassowary, midnight or sunset, and its chick. */
final class CassowaryRenderer extends CreatureRenderer<Cassowary, CassowaryModel> {
	static final ModelLayerLocation GROWN = new ModelLayerLocation(JaymosKingdoms.id("cassowary"), "main"),
		YOUNG = new ModelLayerLocation(JaymosKingdoms.id("cassowary_young"), "main");
	private static final float SHADOW = 0.6F, YOUNG_SHADOW = 0.3F;
	private static final Identifier CHICK = JaymosKingdoms.id("textures/entity/primal/cassowary/chick.png"),
		MIDNIGHT = JaymosKingdoms.id("textures/entity/primal/cassowary/midnight.png"), SUNSET = JaymosKingdoms.id("textures/entity/primal/cassowary/sunset.png");

	private final CassowaryModel grown, young;

	CassowaryRenderer(EntityRendererProvider.Context context) {
		super(context, new CassowaryModel(context.bakeLayer(GROWN), false), SHADOW);
		this.grown = this.model;
		this.young = new CassowaryModel(context.bakeLayer(YOUNG), true);
	}

	@Override
	public void submit(CreatureRenderState<Cassowary> state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = state.isBaby ? this.young : this.grown;
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	protected Identifier texture(Cassowary bird) {
		return bird.isBaby() ? CHICK : bird.sunset() ? SUNSET : MIDNIGHT;
	}

	@Override
	protected float getShadowRadius(CreatureRenderState<Cassowary> state) {
		return super.getShadowRadius(state) * (state.isBaby ? YOUNG_SHADOW : 1.0F);
	}
}
