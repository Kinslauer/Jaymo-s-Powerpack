package com.jaymoskitchen.client.compat.mixin;

import com.jaymoskitchen.client.corpse.McaRot;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * MCA draws a person as layers (skin, clothes, hair, face) and never the body's own model, which is all a corpse's rot was
 * painted on: a dead villager lay as fresh as the day they died till they were a skeleton. Each layer of a corpse is drawn
 * with its rotted copy here ({@link McaRot}).
 */
@Pseudo
@Mixin(targets = "net.conczin.mca.client.render.layer.VillagerLayer", remap = false)
abstract class McaLayerRotMixin {
	private static final String RENDER = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
		+ "ILnet/minecraft/client/model/HumanoidModel;ILnet/minecraft/resources/Identifier;IZZLnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V";

	@ModifyVariable(method = RENDER, at = @At("HEAD"), argsOnly = true)
	private Identifier jaymoskitchen$rot(Identifier texture, PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidModel<?> model,
		int colour, Identifier same, int overlay, boolean a, boolean b, HumanoidRenderState state) {
		return McaRot.texture(this, model, state, texture);
	}

	/** The second int is the tint: the skin's or hair's colour. */
	@ModifyVariable(method = RENDER, at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private int jaymoskitchen$rotTint(int colour, PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidModel<?> model,
		int same, Identifier texture, int overlay, boolean a, boolean b, HumanoidRenderState state) {
		return McaRot.tint(this, state, colour);
	}
}
