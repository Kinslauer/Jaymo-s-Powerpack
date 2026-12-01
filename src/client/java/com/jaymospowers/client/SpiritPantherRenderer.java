package com.jaymospowers.client;

import com.jaymospowers.core.SpiritPanther;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.animal.feline.AbstractFelineModel;
import net.minecraft.client.model.animal.feline.AdultOcelotModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.FelineRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * A spirit panther ({@link SpiritPanther}): the ocelot's frame drawn half again as big (twice that for the great one), in the
 * all-black cat's coat, see-through and washed pale blue, so it reads as a panther of light out of a dream. Vanilla's model
 * and coat; no skin of our own is painted.
 */
public final class SpiritPantherRenderer extends MobRenderer<SpiritPanther, FelineRenderState, AbstractFelineModel<FelineRenderState>> {
	private static final Identifier COAT = Identifier.withDefaultNamespace("textures/entity/cat/cat_all_black.png");
	private static final RenderStateDataKey<Boolean> GREAT = RenderStateDataKey.create(() -> "jaymospowers:spirit_panther_great");
	/** Drawn this much bigger than an ocelot; its tint (ARGB: see-through, pale blue). */
	static final float SIZE = 1.5F;
	static final int TINT = 0xB0A8D8FF;

	public SpiritPantherRenderer(EntityRendererProvider.Context context) {
		super(context, new AdultOcelotModel(context.bakeLayer(ModelLayers.OCELOT)), 0.5F);
	}

	@Override
	public FelineRenderState createRenderState() {
		return new FelineRenderState();
	}

	@Override
	public void extractRenderState(SpiritPanther entity, FelineRenderState state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.isSprinting = entity.isAggressive();
		state.setData(GREAT, entity.great());
	}

	@Override
	protected void scale(FelineRenderState state, PoseStack poseStack) {
		float s = SIZE * (Boolean.TRUE.equals(state.getData(GREAT)) ? SpiritPanther.GREAT_SCALE : 1.0F);
		poseStack.scale(s, s, s);
	}

	@Override
	public Identifier getTextureLocation(FelineRenderState state) {
		return COAT;
	}

	@Override
	protected int getModelTint(FelineRenderState state) {
		return TINT;
	}

	@Override
	protected RenderType getRenderType(FelineRenderState state, boolean bodyVisible, boolean translucent, boolean glowing) {
		return bodyVisible ? RenderTypes.entityTranslucent(COAT) : super.getRenderType(state, bodyVisible, translucent, glowing);
	}
}
