package com.jaymoskitchen.pw.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The combat's poses on everything living, onto the render state and the pose stack: a weapon's guard gone to the line
 * of the blow it met, a polearm at rest and levelled, humanoid NPCs' fighting stances, and a beast's wind-up, rock,
 * recoil and stun. The mob's id goes along so other mods' animations step aside for ours ({@code PoseTakeover}), and
 * Entity Model Features is paused for a player under one of them as they're drawn.
 */
@Mixin(LivingEntityRenderer.class)
abstract class CombatLivingRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$combatState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.PoseTakeover.markMob(entity, state);
		com.jaymoskitchen.pw.client.combat.ParryPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.combat.AttentionPose.extract(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.combat.ArmedPose.extractMob(entity, state, partialTicks);
		com.jaymoskitchen.pw.client.combat.BeastMomentsClient.extract(entity, state, partialTicks);
		// weapons stuck in the body (the weapon throw)
		com.jaymoskitchen.pw.client.armory.LodgedLayer.extract(entity, state);
	}

	/** Before the body is animated and drawn: Entity Model Features paused for a player under one of our poses (PoseTakeover#beginDraw). */
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
	private void jaymoskitchen$pauseEmf(LivingEntityRenderState state, PoseStack poseStack, net.minecraft.client.renderer.SubmitNodeCollector collector,
		net.minecraft.client.renderer.state.level.CameraRenderState camera, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.PoseTakeover.beginDraw(state);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$combatTurn(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		com.jaymoskitchen.pw.client.combat.BeastMomentsClient.rotate(state, poseStack);
	}
}
