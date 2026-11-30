package com.jaymoskitchen.client.compat.alexsmobs;

import com.jaymoskitchen.client.corpse.AlexBodies;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Alex's Mobs picks its texture in a method of its own, from the entity alone: a body's is swapped there for the one with
 * its eyes shut (see AlexBodies). Skipped without Alex's Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.compat.LivingEntityRenderer", remap = false)
abstract class AlexRendererMixin {
	@Inject(method = "dispatch", at = @At("HEAD"), require = 0)
	private void jaymoskitchen$drawing(@Coerce EntityRenderState state, PoseStack poseStack, @Coerce Object buffers, int light,
		CallbackInfo ci) {
		AlexBodies.drawing = state;
	}

	@Inject(method = "dispatch", at = @At("RETURN"), require = 0)
	private void jaymoskitchen$drawn(@Coerce EntityRenderState state, PoseStack poseStack, @Coerce Object buffers, int light,
		CallbackInfo ci) {
		AlexBodies.drawing = null;
	}

	@ModifyVariable(
		method = "getRenderType(Lnet/minecraft/world/entity/LivingEntity;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;",
		at = @At("STORE"), ordinal = 0, require = 0)
	private Identifier jaymoskitchen$closedEyes(Identifier texture) {
		return AlexBodies.texture(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), texture);
	}
}
