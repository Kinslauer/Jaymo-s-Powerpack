package com.jaymoskitchen.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** How much bigger a renderer draws its mob's model, asked when a body is measured from it (see RigMeasure). */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererInvoker {
	@Invoker("scale")
	void jaymoskitchen$scale(LivingEntityRenderState state, PoseStack poseStack);
}
