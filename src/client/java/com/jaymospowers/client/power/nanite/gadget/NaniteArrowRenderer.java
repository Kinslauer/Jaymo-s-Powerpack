package com.jaymospowers.client.power.nanite.gadget;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.gadget.NaniteArrow;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.resources.Identifier;

/** A Nanite Arrow in flight (or stuck in something): an arrow with a tip of grey nanites. */
public class NaniteArrowRenderer extends ArrowRenderer<NaniteArrow, ArrowRenderState> {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "textures/entity/projectiles/nanite_arrow.png");

	public NaniteArrowRenderer(final EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected Identifier getTextureLocation(final ArrowRenderState state) {
		return TEXTURE;
	}

	@Override
	public ArrowRenderState createRenderState() {
		return new ArrowRenderState();
	}
}
