package com.jaymospowers.client.power.nanite.nest;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.nest.ShardArrow;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.resources.Identifier;

/** A Shard Arrow in flight (or stuck in something): an arrow with a violet crystal head. */
public class ShardArrowRenderer extends ArrowRenderer<ShardArrow, ArrowRenderState> {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "textures/entity/projectiles/shard_arrow.png");

	public ShardArrowRenderer(final EntityRendererProvider.Context context) {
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
