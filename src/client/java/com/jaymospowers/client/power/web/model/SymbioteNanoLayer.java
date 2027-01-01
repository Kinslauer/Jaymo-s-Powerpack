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
	/** How far each module has poured on (by its bit's place, 0-4; see NanoPour). */
	public static final RenderStateDataKey<float[]> POUR = RenderStateDataKey.create(() -> "jaymospowers:web_nano_pour");
	private static final int[] BITS = {WebNanoGear.BIT_SUIT, WebNanoGear.BIT_JETPACK, WebNanoGear.BIT_WINGS, WebNanoGear.BIT_EYE, WebNanoGear.BIT_BLADE};
	/** Where the back modules grow from: the middle of the back (blocks, on the body). */
	private static final float BACK_Y = 0.375F, BACK_Z = 0.125F;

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
		float partialTick = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int worn = entity instanceof Player p ? WebNanoGear.mask(p) : 0;
		// each module flows on and off as nanites instead of popping in (Andy's nanite pick D8)
		int mask = 0;
		float[] pour = null;
		for (int i = 0; i < BITS.length; i++) {
			float p = com.jaymospowers.client.power.nanite.look.NanoPour.step(entity, 16 + i, (worn & BITS[i]) != 0, partialTick);
			if (p > 0.0F) {
				mask |= BITS[i];
				if (pour == null) {
					pour = new float[BITS.length];
				}
				pour[i] = com.jaymospowers.client.power.nanite.look.NanoPour.size(p);
			}
		}
		state.setData(MASK, mask == 0 ? null : mask);
		state.setData(POUR, pour);
	}

	private static float poured(AvatarRenderState state, int place) {
		float[] pour = state.getData(POUR);
		return pour == null ? 1.0F : pour[place];
	}

	/** Grows a back module out of the middle of the back as it pours. */
	private static void fromBack(PoseStack poseStack, float s) {
		poseStack.translate(0.0F, BACK_Y, BACK_Z);
		poseStack.scale(s, s, s);
		poseStack.translate(0.0F, -BACK_Y, -BACK_Z);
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
				m.submitAttached(poseStack, collector, RenderTypes.entityCutout(TEX_SUIT), lightCoords, parent, 1.02F * poured(state, 0), false);
			}
		}
		if ((mask & WebNanoGear.BIT_EYE) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_EYE);
			if (m != null) {
				m.submitAttached(poseStack, collector.order(1), RenderTypes.entityCutout(TEX_EYE), lightCoords, parent, 1.03F * poured(state, 3), false);
			}
		}
		if ((mask & WebNanoGear.BIT_BLADE) != 0) {
			// (on the model's left arm, which is the wearer's right: see SymbioteBbModel.matchPlayerPart)
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_BLADE);
			if (m != null) {
				m.submitAttached(poseStack, collector.order(1), RenderTypes.entityCutout(TEX_BLADE), lightCoords, parent, 1.02F * poured(state, 4), false);
			}
		}
		if ((mask & WebNanoGear.BIT_JETPACK) != 0) {
			SymbioteBbModel m = SymbioteBbModel.load(MODEL_JETPACK);
			if (m != null) {
				poseStack.pushPose();
				parent.body.translateAndRotate(poseStack);
				fromBack(poseStack, poured(state, 1));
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
				fromBack(poseStack, poured(state, 2));
				m.submitAnimated(poseStack, collector.order(2), RenderTypes.entityTranslucent(TEX_WINGS), lightCoords,
					m.findAnimation("animation"), animTime, 0.0F, 0.0F, 1.0F, false);
				poseStack.popPose();
			}
		}
	}
}
