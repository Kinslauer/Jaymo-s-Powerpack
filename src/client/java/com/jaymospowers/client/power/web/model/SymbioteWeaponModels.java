package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.web.WebStrainLook;
import com.jaymospowers.power.web.WebMorph;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Renders ported Blockbench symbiote weapon models ({@code spearblade}, {@code vaelthorn_tip_blade},
 * {@code vaelthorn_lance_tip}, {@code luxumbra_lance_shot}) at the tip of {@code WebMorphLayer}'s weapon arm.
 */
public final class SymbioteWeaponModels {
	private static final Identifier MODEL_SPEARBLADE = id("symbiote_models/weapons/spearblade.bbmodel");
	private static final Identifier MODEL_VAELTHORN_BLADE = id("symbiote_models/weapons/vaelthorn_tip_blade.bbmodel");
	private static final Identifier MODEL_VAELTHORN_LANCE = id("symbiote_models/weapons/vaelthorn_lance_tip.bbmodel");
	private static final Identifier MODEL_LUXUMBRA_LANCE = id("symbiote_models/weapons/luxumbra_lance_shot.bbmodel");

	private static final Identifier TEX_SPEARBLADE = id("textures/entity/symbiote_models/weapons/spearblade.png");
	private static final Identifier TEX_PREDATOR_SPEAR = id("textures/entity/symbiote_models/weapons/predator_spear.png");
	private static final Identifier TEX_PREDATOR_BLADE = id("textures/entity/symbiote_models/weapons/predator_blade.png");
	private static final Identifier TEX_WHITE_SPEAR = id("textures/entity/symbiote_models/weapons/white_spear.png");
	private static final Identifier TEX_VAELTHORN_BLADE = id("textures/entity/symbiote_models/weapons/vaelthorn_tip_blade.png");
	private static final Identifier TEX_VAELTHORN_LANCE = id("textures/entity/symbiote_models/weapons/vaelthorn_lance_tip.png");
	private static final Identifier TEX_LUXUMBRA_LANCE = id("textures/entity/symbiote_models/weapons/luxumbra_lance_shot.png");

	private SymbioteWeaponModels() {
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(JaymosPowers.MOD_ID, path);
	}

	/** Whether this weapon type has a ported Blockbench mesh active for the current player render state. */
	public static boolean handles(int weapon, AvatarRenderState state) {
		if (SymbioteSuitRenderer.resolve(state) == null) {
			return false;
		}
		return weapon == WebMorph.SPEAR || weapon == WebMorph.SCYTHE || weapon == WebMorph.AXE;
	}

	/**
	 * Submits the ported Blockbench weapon mesh in arm-local space at pixel offset {@code atPx}, pointing along
	 * {@code dir} (in arm-local coordinates, where {@code +Y} points down the arm toward the hand), scaled by {@code grow}.
	 */
	public static boolean submitArmWeapon(PoseStack poseStack, SubmitNodeCollector collector, int light,
		AvatarRenderState state, int weapon, Vec3 atPx, Vec3 dir, float grow) {
		if (grow < 0.08F || !handles(weapon, state)) {
			return false;
		}
		SymbioteModelSpec spec = SymbioteSuitRenderer.resolve(state);
		WebSymbioteStrain strain = WebStrainLook.of(state);

		Identifier modelId;
		Identifier texId;
		int axisMode; // 0 = -X axis (spearblade), 1 = -Z axis (vaelthorn_tip_blade), 2 = +Z axis (lance tips)
		if (spec == SymbioteModelSpec.LUXUMBRA && weapon == WebMorph.SPEAR) {
			modelId = MODEL_LUXUMBRA_LANCE;
			texId = TEX_LUXUMBRA_LANCE;
			axisMode = 2;
		} else if (spec == SymbioteModelSpec.VAELTHORN) {
			if (weapon == WebMorph.SPEAR) {
				modelId = MODEL_VAELTHORN_LANCE;
				texId = TEX_VAELTHORN_LANCE;
				axisMode = 2;
			} else {
				modelId = MODEL_VAELTHORN_BLADE;
				texId = TEX_VAELTHORN_BLADE;
				axisMode = 1;
			}
		} else if (weapon == WebMorph.SPEAR) {
			modelId = MODEL_SPEARBLADE;
			texId = switch (strain) {
				case RED -> TEX_PREDATOR_SPEAR;
				case WHITE -> TEX_WHITE_SPEAR;
				default -> TEX_SPEARBLADE;
			};
			axisMode = 0;
		} else {
			modelId = MODEL_VAELTHORN_BLADE;
			texId = switch (strain) {
				case RED -> TEX_PREDATOR_BLADE;
				case WHITE -> TEX_WHITE_SPEAR;
				default -> TEX_VAELTHORN_BLADE;
			};
			axisMode = 1;
		}

		SymbioteBbModel model = SymbioteBbModel.load(modelId);
		if (model == null) {
			return false;
		}

		Vec3 n = dir.lengthSqr() > 1.0E-5 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
		float yawDeg = (float)(Math.atan2(n.x, n.z) * Mth.RAD_TO_DEG);
		float horiz = (float)Math.sqrt(n.x * n.x + n.z * n.z);
		float pitchDeg = (float)(Math.atan2(horiz, n.y) * Mth.RAD_TO_DEG);

		poseStack.pushPose();
		poseStack.translate(atPx.x / 16.0D, atPx.y / 16.0D, atPx.z / 16.0D);
		if (horiz > 1.0E-4F) {
			poseStack.rotateDegrees(Axis.YP, yawDeg);
			poseStack.rotateDegrees(Axis.XP, pitchDeg);
		}
		// Align the Blockbench weapon's forward axis onto +Y (down the arm) and center its grip at the origin
		float scale = 0.85F * grow;
		if (axisMode == 0) {
			// spearblade runs along -X from x=+8 to x=-20, centered at y=8
			poseStack.rotateDegrees(Axis.ZP, 90.0F);
			poseStack.translate(-4.0F * scale / 16.0F, 8.0F * scale / 16.0F, 0.0F);
		} else if (axisMode == 1) {
			// vaelthorn_tip_blade runs along -Z from z=-1.5 to z=-21, centered at y=11
			poseStack.rotateDegrees(Axis.XP, 90.0F);
			poseStack.translate(0.0F, 11.0F * scale / 16.0F, 2.0F * scale / 16.0F);
		} else {
			// lance tips run along Z [-7..7], y [0..7]
			poseStack.rotateDegrees(Axis.XP, 90.0F);
			poseStack.translate(0.0F, 3.5F * scale / 16.0F, 0.0F);
		}
		SymbioteBbModel.Animation anim = model.findAnimation("animation");
		model.submitLocal(poseStack, collector.order(1), RenderTypes.entityCutout(texId), light, anim,
			state.ageInTicks / 20.0D, scale);
		poseStack.popPose();
		return true;
	}
}
