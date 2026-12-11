package com.jaymoskingdoms.client.mixin.ihg;

import com.jaymoskingdoms.client.HairCover;
import com.jaymoskingdoms.client.hair.IhgHair;
import com.mojang.blaze3d.vertex.PoseStack;
import de.immersivehairgrowth.data.HairAppearance;
import net.conczin.mca.client.render.VillagerVisuals;
import net.conczin.mca.client.render.layer.HairLayer;
import net.conczin.mca.client.render.layer.VillagerLayer;
import net.conczin.mca.resources.data.skin.LayeredHair;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-04): Immersive Hair Growth's hair on everyone, villagers too. MCA's hair layer draws the mod's 3D hair
 * ({@link IhgHair}) for anyone the server has sent it for, in the hair's MCA colour, and of MCA's own hair textures only a
 * beard, a wig, and the base under the 3D hair (painted hair on the scalp, so the gaps between its locks aren't bald).
 * Whatever hides MCA's hair layer (a bio form, a disguise, an echo) hides this hair with it. Under a helmet, a hood or a
 * mask ({@link HairCover}) the 3D hair is tucked away (it would poke through) and MCA's layer draws as it is, which with
 * this mod in is only the base, the beard and a wig ({@code HairGrowth.shown}).
 */
@Mixin(HairLayer.class)
abstract class IhgMcaHairMixin<S extends HumanoidRenderState, M extends HumanoidModel<S>> extends VillagerLayer<S, M> {
	IhgMcaHairMixin(RenderLayerParent<S, M> renderer, M model) {
		super(renderer, model);
	}

	@Inject(method = "renderFinal", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$ihg(PoseStack pose, SubmitNodeCollector collector, int light, S state, float tickDelta, boolean visible, boolean glowing,
		CallbackInfo ci) {
		if (com.jaymoskingdoms.client.StoneLook.hidesHair(state)) {
			// (heritage faces, 2026-12-11) a Stoneborn's head is stone: no hair (McaStoneHairMixin)
			ci.cancel();
			return;
		}
		HairAppearance a = IhgHair.of(state);
		if (a == null || HairCover.covered(state)) {
			return;
		}
		ci.cancel();
		VillagerVisuals visuals = VillagerVisuals.require(state);
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
		int color = this.getColor(state, tickDelta);
		// (in the 3D editor: the base as Done leaves it, in the colour being picked, IhgHair.keptLayer)
		int layerColor = IhgHair.layerColor(state, a, color);
		for (LayeredHair.Category category : LayeredHair.Category.RENDER_ORDER) {
			String layer = IhgHair.keptLayer(state, a, category, visuals.layeredHair(category));
			if (layer != null) {
				Identifier texture = this.cached(layer, Identifier::parse);
				if (this.canUse(texture)) {
					this.renderModel(pose, collector, light, this.model, layerColor, texture, overlay, visible, glowing, state);
				}
			}
		}
		IhgHair.draw(a, state, this.model, pose, collector, light, color, visible);
	}
}
