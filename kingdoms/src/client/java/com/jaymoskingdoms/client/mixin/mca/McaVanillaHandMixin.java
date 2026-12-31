package com.jaymoskingdoms.client.mixin.mca;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.UUID;
import net.conczin.mca.MCAClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The plain first-person arm, the one MCA falls back on when it doesn't draw its own arm and sleeve. While your look is
 * MCA's, or hasn't come from the server yet, that arm would flash the downloaded skin, so it's left out. With no MCA look
 * at all (the plain player model, or no character made) it is your arm, and is drawn.
 * <p>
 * The priority has to stay under MCA's 1000: the first wrap put on is the innermost, so only MCA's fallback reaches this
 * one. Above it, this wrap would be the outermost and drop MCA's arm too, leaving guns and tools held by no hand.
 */
@Mixin(value = AvatarRenderer.class, priority = 500)
abstract class McaVanillaHandMixin {
	/** Ticks after joining that a look may still be on its way. */
	@Unique
	private static final int JAYMOSKINGDOMS$LOOK_DUE = 100;

	@WrapOperation(method = "renderHand", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"))
	private void jaymoskingdoms$plainArm(SubmitNodeCollector collector, ModelPart arm, PoseStack pose, RenderType type,
		int light, int overlay, UvMapping uv, Operation<Void> vanilla) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			UUID id = player.getUUID();
			if (MCAClient.useVillagerRenderer(id) || MCAClient.isPlayerRendererAllowed() && MCAClient.getPlayerData(id).isEmpty()
				&& player.tickCount < JAYMOSKINGDOMS$LOOK_DUE) {
				return;
			}
		}
		vanilla.call(collector, arm, pose, type, light, overlay, uv);
	}
}
