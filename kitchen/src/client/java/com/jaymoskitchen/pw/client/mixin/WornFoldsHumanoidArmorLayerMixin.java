package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.WornFolds;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Watches each piece of armour as it's first drawn ({@link WornFolds}), from where the layer takes it up to where it takes up the next. Not round
 * the call that draws it: a mod that draws it instead (GeckoLib) has its own check round that, and the call never comes.
 */
@Mixin(HumanoidArmorLayer.class)
abstract class WornFoldsHumanoidArmorLayerMixin {
	@Unique
	private static final String SUBMIT = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V";

	@ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;chestEquipment:Lnet/minecraft/world/item/ItemStack;"), require = 0)
	private ItemStack jaymoskitchen$chest(ItemStack stack, @Local(argsOnly = true) HumanoidRenderState state) {
		WornFolds.end();
		WornFolds.start(stack, EquipmentSlot.CHEST, state);
		return stack;
	}

	@ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;legsEquipment:Lnet/minecraft/world/item/ItemStack;"), require = 0)
	private ItemStack jaymoskitchen$legs(ItemStack stack, @Local(argsOnly = true) HumanoidRenderState state) {
		WornFolds.end();
		WornFolds.start(stack, EquipmentSlot.LEGS, state);
		return stack;
	}

	@ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;feetEquipment:Lnet/minecraft/world/item/ItemStack;"), require = 0)
	private ItemStack jaymoskitchen$feet(ItemStack stack, @Local(argsOnly = true) HumanoidRenderState state) {
		WornFolds.end();
		WornFolds.start(stack, EquipmentSlot.FEET, state);
		return stack;
	}

	@ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;headEquipment:Lnet/minecraft/world/item/ItemStack;"), require = 0)
	private ItemStack jaymoskitchen$head(ItemStack stack, @Local(argsOnly = true) HumanoidRenderState state) {
		WornFolds.end();
		return stack;
	}

	@Inject(method = SUBMIT, at = @At("RETURN"), require = 0)
	private void jaymoskitchen$done(CallbackInfo ci) {
		WornFolds.end();
	}
}
