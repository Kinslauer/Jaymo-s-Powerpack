package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.ScytheHeld;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Dark Scythe in the hand of a limp body, or one getting up ({@link ScytheHeld}): ahead of that mod, which draws it here itself. */
@Mixin(value = ItemInHandLayer.class, priority = 900)
abstract class ScytheHandMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void jaymoskitchen$limpHand(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose,
		SubmitNodeCollector collector, int light, CallbackInfo ci) {
		ScytheHeld.holds(((ItemInHandLayer<?, ?>) (Object) this).getParentModel(), state, stack, arm, pose);
	}
}
