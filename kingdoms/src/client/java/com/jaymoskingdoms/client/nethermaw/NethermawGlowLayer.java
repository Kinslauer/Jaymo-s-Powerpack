// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.client.nethermaw;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/** The Nethermaw's glowing vents, eyes and mouth, at full light, brighter while it warns of a dive. */
final class NethermawGlowLayer extends RenderLayer<NethermawRenderState, NethermawModel> {
	private static final RenderType GLOW = RenderTypes.eyes(JaymosKingdoms.id("textures/entity/nethermaw/nethermaw_glow.png"));

	NethermawGlowLayer(RenderLayerParent<NethermawRenderState, NethermawModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, NethermawRenderState state, float yRot, float xRot) {
		float pulse = Mth.clamp(state.glow, 0.0F, 1.3F);
		int r = (int) (255.0F * Math.min(1.0F, pulse));
		int g = (int) (255.0F * Math.min(1.0F, pulse * 0.92F));
		int b = (int) (255.0F * Math.min(1.0F, pulse * 0.8F));
		collector.order(1).submitModel(this.getParentModel(), state, poseStack, GLOW, 15728880, OverlayTexture.NO_OVERLAY, ARGB.color(255, r, g, b), null,
			state.outlineColor);
	}
}
