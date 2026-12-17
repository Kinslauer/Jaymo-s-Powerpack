package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.gritshell.ShellCrack;
import com.jaymoskingdoms.gritshell.ShellHiding;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * A player hiding in their Shell is drawn as the shell alone, lying where they crouch, on the Gritshell mod's shell
 * model (MIT, art by Rofoo) in its crack stage.
 */
public final class ShellLook {
	static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("gritshell_shell"), "main");
	private static final RenderStateDataKey<ShellCrack> HIDING = RenderStateDataKey.create(() -> "jaymoskingdoms:hiding_in_shell");
	private static @Nullable Model<Unit> model;

	private ShellLook() {
	}

	private static Identifier skin(ShellCrack crack) {
		return JaymosKingdoms.id("textures/entity/gritshell/shell_" + crack.key + ".png");
	}

	/** From the player renderer's extractRenderState: whether they are in their shell, and its crack stage. */
	public static void extract(Player player, LivingEntityRenderState state) {
		state.setData(HIDING, ShellHiding.hiding(player) && ShellHiding.wearing(player)
			? ShellCrack.of(player.getItemBySlot(EquipmentSlot.CHEST)) : null);
	}

	/** Draws the shell in place of a hiding player; whether it did (and the player should not be drawn). */
	public static boolean submit(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		ShellCrack crack = state.getData(HIDING);
		if (crack == null) {
			return false;
		}
		if (model == null) {
			model = new Model.Simple(Minecraft.getInstance().getEntityModels().bakeLayer(LAYER), RenderTypes::entityCutout);
		}
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, 180.0F - state.bodyRot);
		poseStack.rotateDegrees(Axis.XP, 180.0F);
		poseStack.translate(0.0F, -1.5F, 0.0F);
		collector.submitModel(model, Unit.INSTANCE, poseStack, model.renderType(skin(crack)), state.lightCoords, OverlayTexture.NO_OVERLAY,
			-1, null, state.outlineColor);
		poseStack.popPose();
		return true;
	}
}
