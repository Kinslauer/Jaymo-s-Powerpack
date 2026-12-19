package com.jaymospowers.client.baubles;

import com.jaymospowers.baubles.HandPlace;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;

/** What is worn on the hands ({@link HandPlace}) drawn clear of a sleeve of armour: a little wider round the arm over one. */
public final class HandFit {
	/** How much wider over a chest piece's sleeve (a pixel proud of the arm) or the harness's arm pieces. */
	static final float OVER_SLEEVE = 1.3F;
	private static final RenderStateDataKey<Boolean> SLEEVED = RenderStateDataKey.create(() -> "jaymospowers:hands_sleeved");

	private HandFit() {
	}

	public static void extract(Avatar entity, AvatarRenderState state) {
		state.setData(SLEEVED, entity instanceof Player player && HandPlace.theirsSleeved.test(player) ? Boolean.TRUE : null);
	}

	/** Whether armour or the harness covers the arms: what's worn on the hands must sit past it. */
	public static boolean sleeved(HumanoidRenderState state) {
		return !state.chestEquipment.isEmpty() || state.getData(SLEEVED) != null;
	}

	/** At the middle of an arm: widened about it if armour covers the arm. */
	public static void apply(PoseStack poseStack, AvatarRenderState state) {
		if (sleeved(state)) {
			poseStack.scale(OVER_SLEEVE, 1.0F, OVER_SLEEVE);
		}
	}

	/** A glove's model as it is posed (its parts were just reset): widened about the middle of each arm. */
	public static void apply(HumanoidModel<?> gloves, HumanoidRenderState state) {
		if (!sleeved(state)) {
			return;
		}
		for (ModelPart arm : new ModelPart[] {gloves.rightArm, gloves.leftArm}) {
			if (arm.hasChild("artifact")) {
				ModelPart glove = arm.getChild("artifact");
				glove.xScale *= OVER_SLEEVE;
				glove.zScale *= OVER_SLEEVE;
			}
		}
	}
}
