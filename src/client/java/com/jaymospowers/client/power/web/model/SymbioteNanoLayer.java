package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebNanoGear;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Renders the equipped future-era Anti-Symbiote Nano Suit and modular attachments (Jetpack, Dragonfly Wings, Eye
 * Module, Nano Blade) onto players via {@link SymbioteBbModel}.
 */
public final class SymbioteNanoLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public static final RenderStateDataKey<Integer> MASK = RenderStateDataKey.create(() -> "jaymospowers:web_nano_mask");

	private static final Identifier MODEL_SUIT = id("symbiote_models/nano/nano_suit.bbmodel");
	private static final Identifier MODEL_JETPACK = id("symbiote_models/nano/nano_suit_jetpack.bbmodel");
	private static final Identifier MODEL_WINGS = id("symbiote_models/nano/nano_dragonfly_wings.bbmodel");
	private static final Identifier MODEL_EYE = id("symbiote_models/nano/nano_eye_module.bbmodel");
	private static final Identifier MODEL_BLADE = id("symbiote_models/nano/nano_blade.bbmodel");

	private static final Identifier TEX_SUIT = id("textures/entity/symbiote_models/nano/nano_suit.png");
	private static final Identifier TEX_JETPACK = id("textures/entity/symbiote_models/nano/nano_suit_jetpack.png");
	private static final Identifier TEX_WINGS = id("textures/entity/symbiote_models/nano/nano_dragonfly_wings.png");
	private static final Identifier TEX_EYE = id("textures/entity/symbiote_models/nano/nano_eye_module.png");
	private static final Identifier TEX_BLADE = id("textures/entity/symbiote_models/nano/nano_blade.png");

	public SymbioteNanoLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(JaymosPowers.MOD_ID, path);
	}

	public static void extract(Entity entity, AvatarRenderState state) {
		int mask = entity instanceof Player p ? WebNanoGear.mask(p) : 0;
		state.setData(MASK, mask == 0 ? null : mask);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Integer boxed = state.getData(MASK);
		if (boxed == null || boxed == 0 || state.isInvisible) {
			return;
		}
		int mask = boxed;
		PlayerModel parent = this.getParentModel();
		double animTime = state.ageInTicks / 20.0D;

		if ((mask & WebNanoGear.BIT_SUIT) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_SUIT);
			if (m != null) {
				m.submitAttached(poseStack, collector, RenderTypes.entityCutout(TEX_SUIT), lightCoords, parent, 1.02F, false);
			}
		}
		if ((mask & WebNanoGear.BIT_EYE) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_EYE);
			if (m != null) {
				m.submitAttached(poseStack, collector.order(1), RenderTypes.entityCutout(TEX_EYE), lightCoords, parent, 1.03F, false);
			}
		}
		if ((mask & WebNanoGear.BIT_BLADE) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_BLADE);
			if (m != null) {
				m.submitAttached(poseStack, collector.order(1), RenderTypes.entityCutout(TEX_BLADE), lightCoords, parent, 1.02F, false);
			}
		}
		if ((mask & WebNanoGear.BIT_JETPACK) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_JETPACK);
			if (m != null) {
				poseStack.pushPose();
				parent.body.translateAndRotate(poseStack);
				m.submitAnimated(poseStack, collector.order(1), RenderTypes.entityCutout(TEX_JETPACK), lightCoords,
					m.findAnimation("animation"), animTime, 0.0F, 0.0F, 1.0F, false);
				poseStack.popPose();
			}
		}
		if ((mask & WebNanoGear.BIT_WINGS) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_WINGS);
			if (m != null) {
				poseStack.pushPose();
				parent.body.translateAndRotate(poseStack);
				m.submitAnimated(poseStack, collector.order(2), RenderTypes.entityTranslucent(TEX_WINGS), lightCoords,
					m.findAnimation("animation"), animTime, 0.0F, 0.0F, 1.0F, false);
				poseStack.popPose();
			}
		}
	}
}
