package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.WornFolds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Watches each piece of armour as it's first drawn, round every mod that draws it instead (so after them all): see {@link WornFolds}. */
@Mixin(value = HumanoidArmorLayer.class, priority = 2000)
abstract class WornFoldsHumanoidArmorLayerMixin {
	@WrapOperation(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/HumanoidArmorLayer;renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V"),
		require = 0)
	private void jaymoskitchen$watched(HumanoidArmorLayer<?, ?, ?> layer, PoseStack poses, SubmitNodeCollector out, ItemStack stack, EquipmentSlot slot, int light,
		HumanoidRenderState state, Operation<Void> original) {
		if (!WornFolds.start(stack, slot, state)) {
			original.call(layer, poses, out, stack, slot, light, state);
			return;
		}
		try {
			original.call(layer, poses, out, stack, slot, light, state);
		} finally {
			WornFolds.end();
		}
	}
}
