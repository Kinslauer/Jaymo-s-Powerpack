package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Function;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The glowing bits of a nest's creature (eyes, lens, core, lit corners), drawn again over it at full light, the way
 * a spider's or an enderman's eyes are: its texture's "_glow" picture, which may change with its state (a Sentry's lens
 * goes red when it's alarmed). Null: nothing glows now.
 */
public final class NestGlowLayer<S extends LivingEntityRenderState, M extends EntityModel<S>> extends RenderLayer<S, M> {
	private final Function<S, @Nullable Identifier> texture;

	public NestGlowLayer(final RenderLayerParent<S, M> parent, final Function<S, @Nullable Identifier> texture) {
		super(parent);
		this.texture = texture;
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final S state, final float yRot, final float xRot) {
		final Identifier texture = this.texture.apply(state);
		if (texture == null || state.isInvisible) {
			return;
		}
		collector.order(1).submitModel(this.getParentModel(), state, poseStack, RenderTypes.eyes(texture), 0xF000F0, OverlayTexture.NO_OVERLAY,
			state.outlineColor);
	}
}
