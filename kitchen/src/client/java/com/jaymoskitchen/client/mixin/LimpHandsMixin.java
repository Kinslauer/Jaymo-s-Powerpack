package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.LimpHands;
import com.jaymoskitchen.client.ragdoll.PoseGuard;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What a limp body holds, or one getting up, is in the hand that is drawn, and out of the ground ({@link LimpHands}): last of all that turn it there. */
@Mixin(value = ItemInHandLayer.class, priority = 1500)
abstract class LimpHandsMixin {
	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void jaymoskitchen$drawnHand(ArmedModel<?> armed, EntityRenderState state, HumanoidArm arm, PoseStack pose, Operation<Void> original) {
		EntityModel<?> model = ((ItemInHandLayer<?, ?>) (Object) this).getParentModel();
		ArmedEntityRenderState holder = (ArmedEntityRenderState) state;
		ItemStack stack = arm == HumanoidArm.RIGHT ? holder.rightHandItemStack : holder.leftHandItemStack;
		boolean taken = false;
		try {
			taken = LimpHands.take(model, state, stack);
		} catch (RuntimeException | LinkageError e) {
			PoseGuard.failed(e, state);
			LimpHands.give(model);
		}
		if (!taken) {
			original.call(armed, state, arm, pose);
			return;
		}
		try {
			try {
				LimpHands.body(model, pose);
			} catch (RuntimeException | LinkageError e) {
				PoseGuard.failed(e, state);
			}
			original.call(armed, state, arm, pose);
		} finally {
			LimpHands.give(model);
		}
	}

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymoskitchen$onTheGround(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose,
		SubmitNodeCollector collector, int light, CallbackInfo ci) {
		PoseGuard.before(pose);
		try {
			LimpHands.lay(state, item, stack, arm == HumanoidArm.RIGHT, pose);
		} catch (RuntimeException | LinkageError e) {
			PoseGuard.turned(e, state, pose);
		}
	}
}
