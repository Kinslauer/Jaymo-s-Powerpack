package com.jaymospowers.client.power.web;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** {@link com.jaymospowers.power.web.PaleHound}: a wolf, see-through and washed pale blue. Vanilla's model and coat; no skin of our own is painted. */
public final class PaleHoundRenderer extends WolfRenderer {
	/** ARGB: see-through, pale blue. */
	private static final int TINT = 0x90A8D8FF;

	public PaleHoundRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected int getModelTint(WolfRenderState state) {
		return TINT;
	}

	@Override
	protected RenderType getRenderType(WolfRenderState state, boolean bodyVisible, boolean translucent, boolean glowing) {
		return bodyVisible ? RenderTypes.entityTranslucent(this.getTextureLocation(state)) : super.getRenderType(state, bodyVisible, translucent, glowing);
	}
}
