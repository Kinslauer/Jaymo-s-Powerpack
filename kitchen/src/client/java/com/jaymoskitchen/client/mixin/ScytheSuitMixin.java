package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.ScytheLimbs;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Dark Scythe's Suit of Death goes limp, gets up and folds at the elbows and knees with the body in it ({@link ScytheLimbs}). Nothing without that mod. */
@Pseudo
@Mixin(targets = "com.wope.armorrebalance.core.client.ArmorModel", remap = false)
abstract class ScytheSuitMixin {
	@Inject(method = "render", at = @At("HEAD"), require = 0)
	private static void jaymoskitchen$wear(PoseStack pose, SubmitNodeCollector out, ItemStack stack, HumanoidRenderState state, EquipmentSlot slot, int light,
		HumanoidModel<HumanoidRenderState> body, CallbackInfo ci) {
		ScytheLimbs.wear(body, state);
		ScytheLimbs.bulk(stack, state);
	}

	@Inject(method = "render", at = @At("RETURN"), require = 0)
	private static void jaymoskitchen$worn(PoseStack pose, SubmitNodeCollector out, ItemStack stack, HumanoidRenderState state, EquipmentSlot slot, int light,
		HumanoidModel<HumanoidRenderState> body, CallbackInfo ci) {
		ScytheLimbs.worn(body);
	}
}
