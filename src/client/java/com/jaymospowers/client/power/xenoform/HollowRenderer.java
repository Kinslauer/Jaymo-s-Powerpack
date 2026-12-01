package com.jaymospowers.client.power.xenoform;

import com.jaymospowers.power.xenoform.Hollow;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EnderEyesLayer;
import net.minecraft.client.renderer.entity.state.EndermanRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * The hollow ({@link Hollow}): the enderman's tall frame, but filled with the void itself (the end gateway's starfield,
 * the same sky seen through a tear), with the enderman's eyes glowing out of it. Its jaw drops when it hunts. No skin of
 * our own is painted: the frame and eyes are vanilla's, the body is the void.
 */
public final class HollowRenderer extends MobRenderer<Hollow, EndermanRenderState, EndermanModel<EndermanRenderState>> {
	private static final Identifier FRAME = Identifier.withDefaultNamespace("textures/entity/enderman/enderman.png");

	public HollowRenderer(EntityRendererProvider.Context context) {
		super(context, new EndermanModel<>(context.bakeLayer(ModelLayers.ENDERMAN)), 0.5F);
		addLayer(new EnderEyesLayer(this));
	}

	@Override
	public EndermanRenderState createRenderState() {
		return new EndermanRenderState();
	}

	@Override
	public void extractRenderState(Hollow entity, EndermanRenderState state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTicks, this.itemModelResolver);
		state.isCreepy = entity.isAggressive();
	}

	@Override
	public Identifier getTextureLocation(EndermanRenderState state) {
		return FRAME;
	}

	@Override
	protected RenderType getRenderType(EndermanRenderState state, boolean bodyVisible, boolean translucent, boolean glowing) {
		return bodyVisible ? RenderTypes.endGateway() : super.getRenderType(state, bodyVisible, translucent, glowing);
	}
}
